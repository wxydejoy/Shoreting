package cn.weiekko.dock.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class WakeKeywordsTest {
    @Test
    fun asrDisplayStripsBpeMarks() {
        assertEquals("你好 守岸人", AsrModels.display("▁你好▁守岸人"))
        assertEquals("把灯打开", AsrModels.display("  把灯打开  "))
    }
}
