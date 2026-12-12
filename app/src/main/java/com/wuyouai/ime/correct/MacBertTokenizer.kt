package com.wuyouai.ime.correct

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * MacBERT 用的 BertTokenizer（WordPiece）。
 *
 * 词表已内置在 assets/correct/macbert_vocab.txt，与 ONNX 模型配套。
 * 逻辑与 HuggingFace BertTokenizer 一致：
 *  - do_lower_case = true；
 *  - tokenize_chinese_chars = true：中文按字切；
 *  - 英文走 WordPiece，拆出 ## 后缀子词。
 */
class MacBertTokenizer private constructor(
    private val vocab: List<String>,
    private val idx: HashMap<String, Int>
) {

    val padId: Int get() = idx["[PAD]"] ?: 0
    val unkId: Int get() = idx["[UNK]"] ?: 100
    val clsId: Int get() = idx["[CLS]"] ?: 101
    val sepId: Int get() = idx["[SEP]"] ?: 102
    val maskId: Int get() = idx["[MASK]"] ?: 103

    fun size(): Int = vocab.size

    fun idToToken(id: Int): String =
        if (id in 0 until vocab.size) vocab[id] else "[UNK]"

    private fun isChinese(c: Char): Boolean = c in '\u4e00'..'\u9fff'

    /** 基本切分：中文按字，其余按字符。 */
    private fun basicTokens(text: String): List<String> {
        val out = mutableListOf<String>()
        for (ch in text) out.add(ch.toString())
        return out
    }

    /** 逐 token 转 WordPiece：中文单字直接入表，其它查词表。 */
    fun tokenize(text: String): List<String> {
        val pieces = mutableListOf<String>()
        for (tok in basicTokens(text)) {
            if (tok in idx) {
                pieces.add(tok)
            } else if (tok.length == 1 && isChinese(tok[0])) {
                // 中文字不在词表里时直接保留（MacBERT 词表覆盖常用字）
                pieces.add(tok)
            } else {
                pieces.addAll(wordPiece(tok))
            }
        }
        return pieces
    }

    /** WordPiece：从最长前缀贪心匹配，拆出 ## 后缀。 */
    private fun wordPiece(word: String): List<String> {
        if (word.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        var start = 0
        while (start < word.length) {
            var end = word.length
            var found = false
            while (end > start) {
                val sub = if (start == 0) {
                    word.substring(start, end)
                } else {
                    "##" + word.substring(start, end)
                }
                if (idx.containsKey(sub)) {
                    out.add(sub)
                    start = end
                    found = true
                    break
                }
                end--
            }
            if (!found) {
                out.add("[UNK]")
                start = word.length
            }
        }
        return out
    }

    /** 编码：加 [CLS]... [SEP]，padding 到固定长度。返回 (ids, attention_mask)。 */
    fun encode(text: String, maxLen: Int): Pair<IntArray, IntArray> {
        val toks = mutableListOf("[CLS]")
        for (t in tokenize(text)) {
            if (toks.size >= maxLen - 1) break
            toks.add(t)
        }
        toks.add("[SEP]")

        val ids = IntArray(maxLen)
        val mask = IntArray(maxLen)
        for (i in toks.indices) {
            ids[i] = idx[toks[i]] ?: unkId
            mask[i] = 1
        }
        return ids to mask
    }

    companion object {
        /** 从 assets 释放词表（只做一次），然后构建 tokenizer。 */
        fun bundled(context: Context): MacBertTokenizer {
            val dir = File(context.filesDir, "correct")
            val dest = File(dir, "macbert_vocab.txt")
            if (!dest.exists() || dest.length() == 0L) {
                dir.mkdirs()
                context.assets.open("correct/macbert_vocab.txt").use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
            }
            val vocab = dest.readLines().map { it.trim() }
            val idx = HashMap<String, Int>(vocab.size * 2)
            for ((i, t) in vocab.withIndex()) idx[t] = i
            return MacBertTokenizer(vocab, idx)
        }
    }
}
