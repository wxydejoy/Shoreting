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
 * - 说话门 = 底噪 × 10，夹 [0.022, 0.040]。上限刻意压到 0.040：2026-11-18 用
 *   设备喇叭回放并逐档衰减实测，唤醒词在 gain=0.125（rms≈0.032）还能唤醒、
 *   到 0.0625（≈0.016）才失效；而门若停在 0.05 就会「能喊醒、接着说接不住」——
 *   同一个人同一句话，进窗反而被挡。让门与唤醒能力对齐，才是「灵敏」；
 * - 插话门 = 底噪 × 30，夹 [0.110, 0.200]——**不跟着降**。网关的 chat 走
 *   `play_only`（她的话由 Mac 的 keeper-tts 出声，k20 只出字幕），实测绕回麦克风
 *   只有 0.008；可一旦改成本机播放，设备喇叭自播自收实测会到 0.25–0.50，
 *   门压下去就是她一边说自己一边把自己打断。所以这一路保守留在高位；
 * - 说话门保留 300ms 持续、插话门保留 800ms 持续作为防误触的兜底（在调用方）。
 */
internal class MicGate(
    private val speechMin: Float = 0.022f,
    private val speechMax: Float = 0.040f,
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
        const val SPEECH_FACTOR = 10f
        const val BARGE_FACTOR = 30f
        /** 底噪往下跟得快（安静下来别还挂着上个房间的门），往上慢（别被一句话带跑）。 */
        const val DOWN_RATE = 0.10f
        const val UP_RATE = 0.0004f
        const val NOISE_MIN = 0.0004f
        const val NOISE_MAX = 0.050f
    }
}
