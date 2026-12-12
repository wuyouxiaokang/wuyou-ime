package com.wuyouai.ime.lm

import android.content.Context

/**
 * 高配版可选的 Qwen 模型目录。
 *
 * 分档规则（用户要求）：
 *  - 满足推荐配置（骁龙 888 / 8 Gen 1+ 或天玑 9000 / 8300+ 且 ≥ 8 GB）→ 默认选 1.7B，也可手动选 0.6B；
 *  - 未达推荐配置 → **只能选 0.6B**，1.7B 直接禁用（手动也选不了）。
 *
 * 权重不随包分发，也不在应用内下载（应用没有网络权限）。
 * 用户复制直链到浏览器下载后，用「导入」把文件放进应用私有目录。
 */
enum class QwenModel(
    val id: String,
    val label: String,
    val sizeText: String,
    val bytes: Long,
    val repo: String,
    val fileName: String,
    /** 是否要求达到「推荐配置」才允许选择 */
    val requiresRecommended: Boolean
) {
    SMALL(
        id = "qwen-0.6b",
        label = "Qwen3-0.6B",
        sizeText = "610 MB",
        bytes = 639_446_688L,
        repo = "Qwen/Qwen3-0.6B-GGUF",
        fileName = "Qwen3-0.6B-Q8_0.gguf",
        requiresRecommended = false
    ),
    LARGE(
        id = "qwen-1.7b",
        label = "Qwen3-1.7B",
        sizeText = "1.75 GB",
        bytes = 1_834_426_016L,
        repo = "Qwen/Qwen3-1.7B-GGUF",
        fileName = "Qwen3-1.7B-Q8_0.gguf",
        requiresRecommended = true
    );

    /** 主下载地址：ModelScope（国内直连，实测 200） */
    fun primaryUrl(): String =
        "https://modelscope.cn/models/$repo/resolve/master/$fileName"

    /** 备用地址：HF 镜像（实测 Content-Length 一致） */
    fun mirrorUrl(): String =
        "https://hf-mirror.com/$repo/resolve/main/$fileName"

    fun pageUrl(): String = "https://modelscope.cn/models/$repo"

    fun fileIn(context: Context): java.io.File =
        java.io.File(java.io.File(context.applicationContext.filesDir, "lm"), "$id.gguf")

    fun isImported(context: Context): Boolean = try {
        fileIn(context).length() > 0L
    } catch (t: Throwable) {
        false
    }

    fun importedSizeText(context: Context): String {
        val len = try { fileIn(context).length() } catch (t: Throwable) { 0L }
        return if (len <= 0L) "未导入"
        else String.format(java.util.Locale.US, "%.0f MB", len / 1048576.0)
    }

    companion object {

        /** 按设备配置自动挑一个：满足推荐配置就给大的，否则给小的。 */
        fun autoSelect(context: Context): QwenModel =
            if (DeviceProfile.meetsRecommendedForQwen(context)) LARGE else SMALL

        /** 这个机型能不能选这个模型（低配硬禁 1.7B）。 */
        fun canChoose(context: Context, model: QwenModel): Boolean {
            if (!model.requiresRecommended) return true
            return DeviceProfile.meetsRecommendedForQwen(context)
        }

        /** 已导入的模型里优先用大的；都没导入返回 null。 */
        fun imported(context: Context): QwenModel? =
            entries.filter { it.isImported(context) }.maxByOrNull { it.bytes }

        fun byId(id: String?): QwenModel? = entries.firstOrNull { it.id == id }
    }
}
