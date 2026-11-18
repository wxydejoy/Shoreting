package cn.weiekko.dock.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自适应音量门的用例。真机底噪 0.0012–0.002、正常说话 0.03–0.07
 * （2026-11-18 logcat 5202 个采样），所以这里盯三件事：
 * 安静房间门要落到下限、别高于说话电平；吵闹房间门要抬起来；
 * 底噪跟踪只能被空闲帧慢慢带，不能被一句话顶上去。
 */
class MicGateTest {
    private fun feed(gate: MicGate, rms: Float, times: Int) {
        repeat(times) { gate.observe(rms) }
    }

    @Test
    fun quietRoomFloorIsFarBelowSpeech() {
        val gate = MicGate()
        feed(gate, 0.0015f, 400)
        // 底噪 0.0015 × 14 = 0.021，仍低于正常说话（0.03–0.07）
        assertEquals(0.021f, gate.speechRms, 0.002f)
        assertTrue("说话门必须低于正常说话电平", gate.speechRms < 0.03f)
        // 插话门不跟着降：她自己的喇叭声实测 ~0.10，压下去=自打断
        assertEquals(0.110f, gate.bargeRms, 0.002f)
    }

    @Test
    fun noisyRoomRaisesTheGateButKeepsItCapped() {
        // 底噪 0.02 的吵闹房间：×14 / ×30 都远超上限，必须被夹住
        val gate = MicGate(startNoise = 0.02f)
        assertEquals(0.060f, gate.speechRms, 0.001f)
        assertEquals(0.200f, gate.bargeRms, 0.001f)
    }

    @Test
    fun gateTracksRisingNoiseSlowly() {
        val gate = MicGate()
        feed(gate, 0.0015f, 400)
        val quiet = gate.speechRms
        feed(gate, 0.010f, 800) // 风扇开起来，40 秒
        assertTrue("吵闹房间门该抬起来：$quiet → ${gate.speechRms}", gate.speechRms > quiet + 0.01f)
        assertTrue("抬起来也别超过上限", gate.speechRms <= 0.060f)
    }

    @Test
    fun oneLongUtteranceDoesNotBlowUpTheFloor() {
        val gate = MicGate()
        feed(gate, 0.0015f, 400)
        val before = gate.noiseFloor
        feed(gate, 0.050f, 100) // 5 秒的大声说话（100 帧 × 50ms）
        val after = gate.noiseFloor
        assertTrue("底噪不该被一句话顶上去：$before → $after", after < before + 0.004f)
        assertTrue("说话门仍低于正常说话电平", gate.speechRms < 0.060f)
    }

    @Test
    fun floorFollowsDownFastWhenRoomGoesQuiet() {
        val gate = MicGate(startNoise = 0.02f)
        feed(gate, 0.0015f, 200)
        assertTrue("安静下来要跟得下来：${gate.noiseFloor}", gate.noiseFloor < 0.002f)
        assertTrue("跟下来后门要落到低位：${gate.speechRms}", gate.speechRms < 0.03f)
    }

    @Test
    fun garbageFramesAreIgnored() {
        val gate = MicGate()
        feed(gate, 0.0015f, 200)
        val before = gate.noiseFloor
        gate.observe(0f)
        gate.observe(-1f)
        gate.observe(Float.NaN)
        assertEquals(before, gate.noiseFloor, 0.0001f)
    }
}
