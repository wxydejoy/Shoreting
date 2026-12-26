package cn.weiekko.dock.voice

/**
 * 唤醒模型的资产路径。
 *
 * 这是 sherpa-onnx 的中文 KWS 3.3M zipformer（ppinyin 词表）。现在不用
 * KeywordSpotter 的关键词图，而是当普通流式识别器自由解码成拼音串，
 * 再交给 [WakePhrase] 做去调模糊匹配——快语速/随意口语吞音变调时，
 * 关键词图会因为带调声韵母 token 对不上而漏唤醒，自由解码则稳得多。
 *
 * 行格式问题已不存在；`assets/kws/keywords.txt` 是历史遗留，不再读取。
 */
object WakeKeywords {
    const val PHRASE = WakePhrase.DISPLAY

    const val ENCODER = "kws/encoder.int8.onnx"
    const val DECODER = "kws/decoder.onnx"
    const val JOINER = "kws/joiner.int8.onnx"
    const val TOKENS = "kws/tokens.txt"
}
