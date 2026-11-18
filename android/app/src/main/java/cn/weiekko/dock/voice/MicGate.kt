package cn.weiekko.dock.voice

/**
 * 远场拾音的自适应音量门。
 *
 * 原来「免唤醒窗内能不能进听写」「能不能插话」都用固定 RMS 门：0.08 / 0.112
 * （按 MIC_GAIN ×4 之后的电平标定）。真机日志（2026-11-18，5202 个 5 秒采样）
 * 显示的实况是：房间底噪 0.0012–0.002，正常说话 0.03–0.07 —— 门比说话还高，
 * 于是「回完一句接着说」几乎进不去、插话基本不可能，用户体感就是「不够灵敏、
 * 得凑近喊」。
 *
 * 固定门的毛病在于它得同时适配安静书房和开着空调/风扇的房间。这里改成跟底噪
 * 按倍数走，并夹在上下限之间：
 * - 底噪用非对称 EMA 跟（往下跟得快、往上跟得慢），只在「她没在说、我也没在听」
 *   的空闲帧上喂，免得把用户说话或她自己的喇叭声当成底噪把门顶上去；
 * - 说话门 = 底噪 × 14，夹 [0.020, 0.060]——这一路是真放开了：原来固定 0.08
 *   比正常说话还高，回完一句接着说几乎进不去；
 * - 插话门 = 底噪 × 30，夹 [0.110, 0.200]——**不跟着降**。她说话时喇叭声绕回
 *   麦克风实测有 ~0.10（2026-11-18 日志 rms=0.106），门压下去就是她一边说自己
 *   一边把自己打断；
 * - 说话门保留 300ms 持续、插话门保留 800ms 持续作为防误触的兜底（在调用方）。
 */
internal class MicGate(
    private val speechMin: Float = 0.020f,
    private val speechMax: Float = 0.060f,
    private val bargeMin: Float = 0.110f,
    private val bargeMax: Float = 0.200f,
    startNoise: Float = 0.002f,
) {
    private var noise = startNoise.coerceIn(NOISE_MIN, NOISE_MAX)

    /** 当前底噪估计（RMS，MIC_GAIN 之后的电平）。 */
    val noiseFloor: Float get() = noise

    /** 免唤醒窗内「开始听」的音量门。 */
    val speechRms: Float get() = (noise * SPEECH_FACTOR).coerceIn(speechMin, speechMax)

    /** 「她正在说时插话」的音量门，比说话门高，免得喇叭声自打断。 */
    val bargeRms: Float get() = (noise * BARGE_FACTOR).coerceIn(bargeMin, bargeMax)

    /** 只在空闲帧（她没在说、也没在听写）喂这一帧的 RMS。 */
    fun observe(rms: Float) {
        if (rms <= 0f || !rms.isFinite()) return
        val rate = if (rms < noise) DOWN_RATE else UP_RATE
        noise += (rms - noise) * rate
        noise = noise.coerceIn(NOISE_MIN, NOISE_MAX)
    }

    private companion object {
        const val SPEECH_FACTOR = 14f
        const val BARGE_FACTOR = 30f
        /** 底噪往下跟得快（安静下来别还挂着上个房间的门），往上慢（别被一句话带跑）。 */
        const val DOWN_RATE = 0.10f
        const val UP_RATE = 0.0004f
        const val NOISE_MIN = 0.0004f
        const val NOISE_MAX = 0.050f
    }
}
