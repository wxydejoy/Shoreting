package cn.weiekko.dock.voice

/**
 * 唤醒词「守岸人」的宽松匹配。
 *
 * 唤醒解码器用同一个 sherpa-onnx KWS 3.3M 小模型，但不再走关键词图
 * （KeywordSpotter 要求带调声韵母逐 token 精确命中，快语速/随意口语的
 * 吞音、变调、连读直接对不上），而是自由解码成整句拼音串，例如
 * 「守岸人，帮我放首歌」→ shòuànrénbāngwǒfàngshǒugē。
 *
 * 匹配只做三件事：
 *   1. 去掉声调和非字母字符（shǒuānrén → shouanren）；
 *   2. 只看结果串的尾部窗口：唤醒词是说着说着一点点吐出来的，
 *      后面跟的话只会把尾巴往前推，所以逐帧看后缀就够；
 *   3. 后缀与 shouanren 比编辑距离，容 2 个字母的偏差——平翘舌 s/sh、
 *      r/l、n/ng、zh/sh、吞掉「岸」的元音、连读吃字都落在 1–2 个编辑内。
 */
object WakePhrase {
    const val DISPLAY = "守岸人"

    /** 无调目标串：shǒu àn rén。 */
    private const val TARGET = "shouanren"

    /** 尾部窗口：比目标串长一点，留出插入/前缀噪声的余量。 */
    private const val TAIL = 12
    private const val MIN_LEN = 7
    private const val MAX_LEN = 11
    private const val MAX_EDITS = 2

    /** 带调拼音 → 纯小写字母。声调符号丢掉，ü 记作 v，其余非字母字符丢掉。 */
    fun normalize(raw: String): String {
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            val c = when (ch) {
                'ā', 'á', 'ǎ', 'à' -> 'a'
                'ē', 'é', 'ě', 'è' -> 'e'
                'ī', 'í', 'ǐ', 'ì' -> 'i'
                'ō', 'ó', 'ǒ', 'ò' -> 'o'
                'ū', 'ú', 'ǔ', 'ù' -> 'u'
                'ǖ', 'ǘ', 'ǚ', 'ǜ', 'ü' -> 'v'
                'ń', 'ň', 'ǹ' -> 'n'
                'ḿ' -> 'm'
                else -> ch
            }
            when {
                c in 'a'..'z' -> out.append(c)
                c in 'A'..'Z' -> out.append(c.lowercaseChar())
            }
        }
        return out.toString()
    }

    /** 当前识别串的尾部是否已经出现唤醒词（或其近音变体）。 */
    fun matches(raw: String): Boolean {
        val tail = normalize(raw).takeLast(TAIL)
        if (tail.length < MIN_LEN) return false
        for (len in MIN_LEN..minOf(MAX_LEN, tail.length)) {
            if (within(tail.substring(tail.length - len), TARGET, MAX_EDITS)) return true
        }
        return false
    }

    /** 无调拼音串里是否已经出现唤醒词（从头扫，给离线/单元测试用）。 */
    fun contains(raw: String): Boolean {
        val text = normalize(raw)
        for (end in 1..text.length) {
            if (matches(text.substring(0, end))) return true
        }
        return false
    }

    /** Levenshtein 距离是否 ≤ limit；长度差先挡一道。 */
    private fun within(a: String, b: String, limit: Int): Boolean {
        if (kotlin.math.abs(a.length - b.length) > limit) return false
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            val swap = prev
            prev = cur
            cur = swap
        }
        return prev[b.length] <= limit
    }
}
