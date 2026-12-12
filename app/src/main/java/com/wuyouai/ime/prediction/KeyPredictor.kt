package com.wuyouai.ime.prediction

/**
 * 下一键预测：根据已输入的拼音前缀，判断用户下一个最可能敲的字母。
 *
 * 思路与 iOS 键盘的按键热区放大一致——不改变键位，只把「最可能按到的那个键」
 * 的命中区域和视觉做大一点，减少按错。差别在于它靠词库统计，我们靠拼音音节表：
 * 拼音的合法音节是有限的，给定已输入前缀，能接下去的字母集合也是有限的，
 * 出现次数最多的字母就是最可能的下一键。
 *
 * 例：
 *   "jin"  -> 后面接 g / t /  ...，"t" 是高概率（jintian）
 *   "tianq" -> 只能接 i（tianqi）
 *   "zh"   -> 接 a/e/i/o/u 都合法，按音节表加权
 */
object KeyPredictor {

    /** 普通话合法音节表（与 PinyinSyllables 保持一致的子集） */
    private val SYLLABLES: Set<String> = hashSetOf(
        "a","ai","an","ang","ao",
        "ba","bai","ban","bang","bao","bei","ben","beng","bi","bian","biao","bie","bin","bing","bo","bu",
        "ca","cai","can","cang","cao","ce","cen","ceng","cha","chai","chan","chang","chao","che","chen","cheng","chi","chong","chou","chu","chua","chuai","chuan","chuang","chui","chun","chuo","ci","cong","cou","cu","cuan","cui","cun","cuo",
        "da","dai","dan","dang","dao","de","deng","di","dia","dian","diao","die","ding","diu","dong","dou","du","duan","dui","dun","duo",
        "e","en","er",
        "fa","fan","fang","fei","fen","feng","fo","fou","fu",
        "ga","gai","gan","gang","gao","ge","gen","geng","gong","gou","gu","gua","guai","guan","guang","gui","gun","guo",
        "ha","hai","han","hang","hao","he","hei","hen","heng","hong","hou","hu","hua","huai","huan","huang","hui","hun","huo",
        "ji","jia","jian","jiang","jiao","jie","jin","jing","jiong","jiu","ju","juan","jue","jun",
        "ka","kai","kan","kang","kao","ke","ken","keng","kong","kou","ku","kua","kuai","kuan","kuang","kui","kun","kuo",
        "la","lai","lan","lang","lao","le","lei","leng","li","lia","lian","liang","liao","lie","lin","ling","liu","lo","long","lou","lu","luan","lun","luo","lv","lue",
        "ma","mai","man","mang","mao","me","mei","men","meng","mi","mian","miao","mie","min","ming","miu","mo","mou","mu",
        "na","nai","nan","nang","nao","ne","nei","nen","neng","ni","nian","niang","niao","nie","nin","ning","niu","nong","nou","nu","nuan","nuo","nv","nue",
        "o","ou",
        "pa","pai","pan","pang","pao","pei","pen","peng","pi","pian","piao","pie","pin","ping","po","pou","pu",
        "qi","qia","qian","qiang","qiao","qie","qin","qing","qiong","qiu","qu","quan","que","qun",
        "ran","rang","rao","re","ren","reng","ri","rong","rou","ru","rua","ruan","rui","run","ruo",
        "sa","sai","san","sang","sao","se","sen","seng","sha","shai","shan","shang","shao","she","shei","shen","sheng","shi","shou","shu","shua","shuai","shuan","shuang","shui","shun","shuo","si","song","sou","su","suan","sui","sun","suo",
        "ta","tai","tan","tang","tao","te","teng","ti","tian","tiao","tie","ting","tong","tou","tu","tuan","tui","tun","tuo",
        "wa","wai","wan","wang","wei","wen","weng","wo","wu",
        "xi","xia","xian","xiang","xiao","xie","xin","xing","xiong","xiu","xu","xuan","xue","xun",
        "ya","yan","yang","yao","ye","yi","yin","ying","yo","yong","you","yu","yuan","yue","yun",
        "za","zai","zan","zang","zao","ze","zei","zen","zeng","zha","zhai","zhan","zhang","zhao","zhe","zhen","zheng","zhi","zhong","zhou","zhu","zhua","zhuai","zhuan","zhuang","zhui","zhun","zhuo","zi","zong","zou","zu","zuan","zui","zun","zuo"
    )

    /**
     * 预测下一个字母。
     *
     * @param composing 当前已输入的拼音串（例如 "jin"）
     * @return 最可能的下一字母（'a'..'z'），无法判断时返回 null
     */
    fun predictNext(composing: String): Char? {
        if (composing.isEmpty()) return null
        val s = composing.lowercase().filter { it in 'a'..'z' }
        if (s.isEmpty()) return null

        // 情况 1：当前拼音还没打完，找「以 s 为前缀」的所有音节，统计它们下一位字母
        val counts = HashMap<Char, Int>()
        for (syl in SYLLABLES) {
            if (syl.length > s.length && syl.startsWith(s)) {
                val next = syl[s.length]
                counts[next] = (counts[next] ?: 0) + 1
            }
        }

        // 情况 1b：整串不是任何音节的前缀（因为包含已完成的音节），
        // 取「末尾那一段未完成的音节」再判断。
        // 例："tianq" 整串不是音节前缀，但末段 "q" 是 -> 下一键 i（tianqi）。
        if (counts.isEmpty()) {
            val lastPartial = bestPartialSyllablePrefix(s)
            if (lastPartial != null && lastPartial.isNotEmpty()) {
                for (syl in SYLLABLES) {
                    if (syl.length > lastPartial.length && syl.startsWith(lastPartial)) {
                        val next = syl[lastPartial.length]
                        counts[next] = (counts[next] ?: 0) + 1
                    }
                }
            }
        }

        // 情况 2：s 本身已是完整音节（或末尾音节完整），预测下一个音节的首字母。
        // 首字母按声母组统计：能接的字母里，高频声母优先。
        if (counts.isEmpty()) {
            val lastSyl = trailingSyllable(s)
            if (lastSyl != null) {
                for (syl in SYLLABLES) {
                    if (syl.isEmpty()) continue
                    val first = syl[0]
                    counts[first] = (counts[first] ?: 0) + 1
                }
            }
        }
        if (counts.isEmpty()) return null

        // 加权：声母组（多字母）比孤立元音更容易被敲
        val weighted = counts.mapValues { (ch, c) ->
            if (ch in "bpmfdtnlgkhjqxzcsryw") c * 2 else c
        }
        return weighted.maxByOrNull { it.value }?.key
    }

    /**
     * 取末尾最长的「音节前缀」片段。
     *
     * 从末尾往前试，找到一段既是某个音节的合法前缀、又不等于完整音节的后缀。
     * 例："tianq" -> "q"，"nih" -> "h"（h 是 ha/hai/... 的前缀）。
     */
    private fun bestPartialSyllablePrefix(s: String): String? {
        var best: String? = null
        val maxLen = minOf(6, s.length)
        for (len in 1..maxLen) {
            val piece = s.substring(s.length - len)
            val isPrefix = SYLLABLES.any { it.length > piece.length && it.startsWith(piece) }
            if (isPrefix) {
                if (best == null || piece.length > best.length) best = piece
            }
        }
        return best
    }

    /** 取末尾的完整音节（用于判断「当前音节是否已打完」） */
    private fun trailingSyllable(s: String): String? {
        var best: String? = null
        for (len in 1..minOf(6, s.length)) {
            val piece = s.substring(s.length - len)
            if (piece in SYLLABLES) {
                if (best == null || piece.length > best.length) best = piece
            }
        }
        return best
    }
}
