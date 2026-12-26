package cn.weiekko.dock.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakePhraseTest {
    @Test
    fun stripsTonesAndKeepsLetters() {
        assertEquals("shouanren", WakePhrase.normalize("shǒuānrén"))
        assertEquals("shouanren", WakePhrase.normalize("shòuànrén"))
        assertEquals("lv", WakePhrase.normalize("lǜ"))
        assertEquals("", WakePhrase.normalize("，。！"))
    }

    @Test
    fun exactPinyinMatches() {
        assertTrue(WakePhrase.matches("shǒuānrén"))
        assertTrue(WakePhrase.matches("shòuànrén"))
        assertTrue(WakePhrase.matches("shouanren"))
    }

    @Test
    fun matchesWhenSpokenTogetherWithACommand() {
        // 自由解码把整句拼成一个串，关键词在中间也要认得出
        assertTrue(WakePhrase.contains("shòuànrénbāngwǒfàngshǒugē"))
        assertTrue(WakePhrase.contains("bāngwǒshǒuānrénkāidēng"))
    }

    @Test
    fun toleratesReducerPronunciation() {
        // 平翘舌、r/l、an/ang、吞「岸」的元音、吞字：编辑距离都在 2 以内
        assertTrue(WakePhrase.matches("sǒuànrén"))
        assertTrue(WakePhrase.matches("shǒuànlén"))
        assertTrue(WakePhrase.matches("shǒuàngrén"))
        assertTrue(WakePhrase.matches("shóurén"))
        assertTrue(WakePhrase.matches("zhōuànrén"))
        assertTrue(WakePhrase.matches("shǒuānrénle"))
    }

    @Test
    fun ignoresUnrelatedSpeech() {
        assertFalse(WakePhrase.matches("nǐhǎo"))
        assertFalse(WakePhrase.matches("bǎohùānyuán"))
        assertFalse(WakePhrase.matches("shǒujīguǎnjīā"))
        assertFalse(WakePhrase.matches("ánrén")) // 只有两个字不算
        assertFalse(WakePhrase.matches(""))
    }

    @Test
    fun doesNotFireBeforePhraseCompletes() {
        // 流式输出是逐个字母长出来的：说到一半不能提前报
        assertFalse(WakePhrase.matches("shǒu"))
        assertFalse(WakePhrase.matches("shǒuān"))
        assertTrue(WakePhrase.matches("shǒuānrén"))
    }
}
