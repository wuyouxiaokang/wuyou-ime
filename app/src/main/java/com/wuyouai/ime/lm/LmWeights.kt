package com.wuyouai.ime.lm

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * chinese-ime-lm 权重的读取（纯 Kotlin，无第三方依赖）。
 *
 * 文件格式见仓库 docs/format.md：小端 u64 头长度 + JSON 头 + 张量原始数据，
 * 偏移量相对数据段起点。int8 量化矩阵按「输出行」对称量化，行缩放提出点积之外。
 *
 * 整个文件按字节数组常驻，张量以 (offset, shape) 引用，不再复制 ——
 * 25 MB 的模型就只占 25 MB，避免量化矩阵被展开成 f32 后翻四倍。
 */
internal class LmWeights private constructor(
    val config: LmConfig,
    val index: HashMap<Char, Int>,
    val attribution: String,
    val license: String,
    private val blob: ByteArray,
    private val dataStart: Int,
    private val entries: HashMap<String, TensorRef>
) {

    private class TensorRef(
        val dtype: String,
        val shape: IntArray,
        val offset: Int,
        val scaleOffset: Int,
        val scaleRows: Int
    )

    fun matrix(name: String): QuantMatrix {
        val ref = entries[name] ?: throw IllegalArgumentException("missing tensor $name")
        if (ref.shape.size != 2) throw IllegalArgumentException("$name is not a matrix")
        return QuantMatrix(
            blob, dataStart + ref.offset, ref.shape[0], ref.shape[1],
            blob, dataStart + ref.scaleOffset, ref.scaleRows
        )
    }

    fun floats(name: String): FloatArray {
        val ref = entries[name] ?: throw IllegalArgumentException("missing tensor $name")
        var count = 1
        for (d in ref.shape) count *= d
        return readFloats(blob, dataStart + ref.offset, count)
    }

    companion object {
        fun load(bytes: ByteArray): LmWeights {
            if (bytes.size < 8) throw IllegalArgumentException("model truncated")
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val headerLen = buf.getLong(0)
            if (headerLen <= 0 || headerLen > bytes.size - 8) {
                throw IllegalArgumentException("bad header length")
            }
            val headerSize = headerLen.toInt()
            val dataStart = 8 + headerSize
            val header = String(bytes, 8, headerSize, StandardCharsets.UTF_8)

            val root = MiniJson.parseObject(header)
            val meta = root["__metadata__"] as? Map<*, *>
                ?: throw IllegalArgumentException("missing __metadata__")
            val cfgText = meta["config"] as? String ?: throw IllegalArgumentException("missing config")
            val vocabText = meta["vocab"] as? String ?: throw IllegalArgumentException("missing vocab")
            val config = LmConfig.parse(cfgText)

            val vocabList = MiniJson.parseArray(vocabText)
            if (vocabList.size != config.vocab) throw IllegalArgumentException("vocab size mismatch")
            val index = HashMap<Char, Int>(config.vocab * 2)
            for (i in vocabList.indices) {
                val tok = vocabList[i] as? String ?: continue
                if (tok.length == 1) index[tok[0]] = i
            }

            val raw = HashMap<String, TensorRef>(128)
            for ((name, value) in root) {
                if (name == "__metadata__") continue
                val obj = value as? Map<*, *> ?: continue
                val dtype = obj["dtype"] as? String ?: continue
                val shapeList = obj["shape"] as? List<*> ?: continue
                val offs = obj["data_offsets"] as? List<*> ?: continue
                if (offs.size != 2) throw IllegalArgumentException("bad offsets for $name")
                val shape = IntArray(shapeList.size) { (shapeList[it] as Number).toInt() }
                val start = (offs[0] as Number).toInt()
                if (start < 0 || dataStart + start > bytes.size) {
                    throw IllegalArgumentException("offset out of range for $name")
                }
                raw[name] = TensorRef(dtype, shape, start, -1, 0)
            }

            // 把 <name>.scale 挂回它所属的矩阵
            val entries = HashMap<String, TensorRef>(raw.size)
            for ((name, ref) in raw) {
                if (name.endsWith(".scale")) continue
                val scale = raw["$name.scale"]
                entries[name] = TensorRef(
                    ref.dtype, ref.shape, ref.offset,
                    scale?.offset ?: -1,
                    scale?.shape?.getOrNull(0) ?: 0
                )
            }

            val attribution = (meta["attribution"] as? String) ?: ""
            val license = (meta["license"] as? String) ?: ""
            return LmWeights(config, index, attribution, license, bytes, dataStart, entries)
        }

        private fun readFloats(bytes: ByteArray, offset: Int, count: Int): FloatArray {
            val out = FloatArray(count)
            val buf = ByteBuffer.wrap(bytes, offset, count * 4).order(ByteOrder.LITTLE_ENDIAN)
            buf.asFloatBuffer().get(out)
            return out
        }
    }
}

/** 行主序 int8 矩阵：`真实值 = 值 * 行缩放`。 */
internal class QuantMatrix(
    private val data: ByteArray,
    private val dataOffset: Int,
    val rows: Int,
    val cols: Int,
    private val scaleData: ByteArray,
    private val scaleOffset: Int,
    private val scaleRows: Int
) {
    fun rowScale(row: Int): Float {
        if (scaleOffset < 0 || row >= scaleRows) return 1.0f
        val p = scaleOffset + row * 4
        val bits = (scaleData[p].toInt() and 0xFF) or
            ((scaleData[p + 1].toInt() and 0xFF) shl 8) or
            ((scaleData[p + 2].toInt() and 0xFF) shl 16) or
            ((scaleData[p + 3].toInt() and 0xFF) shl 24)
        return Float.fromBits(bits)
    }

    /** 底层字节数组与行起点：热循环里直接用局部变量访问，避免每次重算偏移。 */
    fun data(): ByteArray = data

    fun base(row: Int): Int = dataOffset + row * cols

    /** 词嵌入行：量化值乘行缩放后加位置向量，直接写进目标行的指定偏移。 */
    fun embedInto(row: Int, position: FloatArray, out: FloatArray, outOffset: Int) {
        val base = dataOffset + row * cols
        val scale = rowScale(row)
        for (i in 0 until cols) {
            out[outOffset + i] = data[base + i] * scale + position[i]
        }
    }
}

internal class LmConfig(
    val vocab: Int,
    val nLayer: Int,
    val nHead: Int,
    val nEmbd: Int,
    val context: Int
) {
    companion object {
        fun parse(text: String): LmConfig {
            val obj = MiniJson.parseObject(text)
            val vocab = (obj["vocab"] as? Number)?.toInt() ?: throw IllegalArgumentException("config.vocab")
            val nLayer = (obj["n_layer"] as? Number)?.toInt() ?: throw IllegalArgumentException("config.n_layer")
            val nHead = (obj["n_head"] as? Number)?.toInt() ?: throw IllegalArgumentException("config.n_head")
            val nEmbd = (obj["n_embd"] as? Number)?.toInt() ?: throw IllegalArgumentException("config.n_embd")
            val context = (obj["context"] as? Number)?.toInt() ?: throw IllegalArgumentException("config.context")
            if (vocab <= 0 || nLayer <= 0 || nHead <= 0 || nEmbd <= 0 || context <= 0) {
                throw IllegalArgumentException("config has non-positive dimension")
            }
            if (nEmbd % nHead != 0) throw IllegalArgumentException("n_embd not divisible by n_head")
            return LmConfig(vocab, nLayer, nHead, nEmbd, context)
        }
    }
}
