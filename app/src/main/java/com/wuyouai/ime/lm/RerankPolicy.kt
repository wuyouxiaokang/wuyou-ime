package com.wuyouai.ime.lm

/**
 * 重排门控（纯逻辑，不依赖 Android，便于在 JVM 上直接自检）。
 *
 * 两条门控来自 chinese-ime-lm 的实测结论，缺一条都会掉准确率：
 *  - 首选是「值得采信的词典命中」时不干预：词典对整个键的精确命中已携带语料词频，
 *    模型没有这个信息，覆盖它会让 top-1 从 0.719 掉到 0.690；
 *  - 只比较「覆盖整个键」的候选：前缀和预测补全回答的是另一个键，混进来比的是不同问题。
 */
internal object RerankPolicy {

    /** 参考实现里一次决策最多比较 9 个候选。 */
    const val COMPARED_CAP = 9

    /**
     * @return 要提升到首位的候选下标；-1 表示保持引擎原顺序。
     */
    fun chooseFirst(
        lm: SentenceLm?,
        contextText: String,
        texts: List<String>,
        answersKey: BooleanArray,
        trusted: BooleanArray
    ): Int {
        if (lm == null) return -1
        if (texts.size < 2) return -1
        if (trusted.isNotEmpty() && trusted[0]) return -1
        if (answersKey.isEmpty() || !answersKey[0]) return -1

        val considered = ArrayList<Int>(COMPARED_CAP)
        for (i in texts.indices) {
            if (i < answersKey.size && answersKey[i]) {
                if (considered.size == COMPARED_CAP) break
                considered.add(i)
            }
        }
        if (considered.size < 2) return -1

        val scores = FloatArray(considered.size)
        for (k in considered.indices) {
            val s = lm.meanLogProb(contextText, texts[considered[k]])
            if (s.isNaN()) return -1
            scores[k] = s
        }
        var best = 0
        for (k in scores.indices) if (scores[k] > scores[best]) best = k
        return if (best != 0) considered[best] else -1
    }

    /** 把结果落到候选顺序上。 */
    fun apply(texts: MutableList<String>, promote: Int) {
        if (promote in 1 until texts.size) {
            texts.add(0, texts.removeAt(promote))
        }
    }
}
