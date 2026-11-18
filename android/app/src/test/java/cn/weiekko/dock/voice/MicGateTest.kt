package cn.weiekko.dock.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自适应音量门的用例。真机底噪 0.0012–0.008、正常说话 0.03–0.07，
 * 2026-11-18 又用设备喇叭回放逐档衰减实测出唤醒下限：
 * gain 0.125（rms≈0.032）还能唤醒，0.0625（≈0.016）失效。
 * 所以这里盯三件事：安静房间门要落到下限、别高于能喊醒她的电平；
 * 吵闹房间门要抬起来但夹住；底噪只能被空闲帧慢慢带，不能被一句话顶上去。
 */
class MicGateTest {
    private fun feed(gate: MicGate, rms: Float, times: Int) {
        repeat(times) { gate.observe(rms) }
    }

    @Test
    fun quietRoomFloorIsFarBelowSpeech() {
        val gate = MicGate()
        feed(gate, 0.0015f, 400)
        // 底噪 0.0015 × 10 = 0.015，被抬到下限 0.022
        assertEquals(0.022f, gate.speechRms, 0.002f)
        // 关键判据：门必须低于唤醒下限（0.032），否则「能喊醒、接不住」
        assertTrue("说话门不能高于唤醒下限：${gate.speechRms}", gate.speechRms < 0.032f)
        // 插话门不跟着降：她自己的喇叭声实测 ~0.10，压下去=自打断
        assertEquals(0.110f, gate.bargeRms, 0.002f)
    }

    @Test
    fun speechGateStaysUnderWakeThresholdInRealRooms() {
        // 实测现场底噪 0.0033：门要落在 0.033 附近，与唤醒能力对齐
        val gate = MicGate(startNoise = 0.0033f)
        assertEquals(0.033f, gate.speechRms, 0.002f)
        assertTrue("现场底噪下门仍须低于唤醒下限", gate.speechRms < 0.036f)
    }

    @Test
    fun noisyRoomRaisesTheGateButKeepsItCapped() {
        // 底噪 0.02 的吵闹房间：×10 超出上限，必须被夹在 0.040
        val gate = MicGate(startNoise = 0.02f)
        assertEquals(0.040f, gate.speechRms, 0.001f)
        assertEquals(0.200f, gate.bargeRms, 0.001f)
    }

    @Test
    fun gateTracksRisingNoiseSlowly() {
        val gate = MicGate()
        feed(gate, 0.0015f, 400)
        val quiet = gate.speechRms
        feed(gate, 0.010f, 800) // 风扇开起来，40 秒
        assertTrue("吵闹房间门该抬起来：$quiet → ${gate.speechRms}", gate.speechRms > quiet + 0.005f)
        assertTrue("抬起来也别超过上限", gate.speechRms <= 0.040f)
    }

    @Test
    fun oneLongUtteranceDoesNotBlowUpTheFloor() {
        val gate = MicGate()
        feed(gate, 0.0015f, 400)
        val before = gate.noiseFloor
        feed(gate, 0.050f, 100) // 5 秒的大声说话（100 帧 × 50ms）
        val after = gate.noiseFloor
        assertTrue("底噪不该被一句话顶上去：$before → $after", after < before + 0.004f)
        assertTrue("说话门仍低于正常说话电平", gate.speechRms < 0.040f)
    }

    @Test
    fun floorFollowsDownFastWhenRoomGoesQuiet() {
        val gate = MicGate(startNoise = 0.02f)
        feed(gate, 0.0015f, 200)
        assertTrue("安静下来要跟得下来：${gate.noiseFloor}", gate.noiseFloor < 0.002f)
        assertTrue("跟下来后门要落到低位：${gate.speechRms}", gate.speechRms < 0.030f)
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
