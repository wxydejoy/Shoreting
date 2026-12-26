package cn.weiekko.dock.ui

import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.weiekko.dock.data.TimerStatus
import cn.weiekko.dock.voice.ConversationBus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** 主屏最上面那层浮层：护暗、语音字幕与状态、访客角标、睡眠黑幕。 */
@Composable
internal fun BoxScope.ScreenOverlays(
    state: DockUiState,
    voice: StateFlow<VoiceState>,
    voiceListening: Boolean,
    dim: Float,
    editing: Boolean,
) {
    if (dim < 1f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 1f - dim))
                .pointerInput(Unit) {},
        )
    }

    // 正文（她说的话 / 报错）：听写与「在想」时这里没有正文，各自出状态行。
    val captionText = when {
        state.hubSleeping || voiceListening -> null
        state.companionBusy -> null
        !state.companionError.isNullOrBlank() -> state.companionError
        !state.companionReply.isNullOrBlank() -> state.companionReply
        else -> null
    }
    val thinking = state.companionBusy && !state.hubSleeping && !voiceListening
    // 免唤醒窗状态只在「她话说完了、窗口真开着、当前没在听写」时亮：
    // 在等什么（接话 / 回答 / 确认）由 hub 的 listen.kind 决定。
    val followUp = state.conversationOpen &&
        !state.hubSleeping &&
        !voiceListening &&
        !state.companionBusy &&
        state.companionError.isNullOrBlank()
    val voiceVisible = !state.hubSleeping && (voiceListening || thinking || captionText != null || followUp)

    // 语音这一路统一成左下角一块：正文在上、状态行在下，全是裸字（跟时钟/日期同一套排版），
    // 不再「字幕裸字 + 胶囊描边框」两种风格拼在一起；位置固定，状态切换不跳。
    if (voiceVisible) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 20.dp, bottom = 16.dp, end = 80.dp)
                .zIndex(30f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (voiceListening) {
                LiveListeningVoice(voice)
            } else {
                if (captionText != null) {
                    VoiceLine(captionText, modifier = Modifier.fillMaxWidth(0.46f))
                }
                if (thinking) {
                    VoiceStatus(label = "在想…", icon = null, dot = true)
                } else if (followUp) {
                    VoiceFollowUpStatus(
                        fromMs = state.conversationFrom,
                        untilMs = state.conversationUntil,
                        waitKind = state.conversationWait,
                    )
                }
            }
        }
    }

    // 访客模式（F26）：开着的时候她自己知道收着点，屏上留个角标提醒主人
    if (state.snapshot?.guest != null && !state.hubSleeping && !editing) {
        GuestBadge(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 14.dp)
                .zIndex(16f),
        )
    }

    if (state.hubSleeping && !voiceListening) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .zIndex(20f)
                .pointerInput(Unit) {},
        )
    }
}

/**
 * 语音这一路共用一套排版：跟时钟/日期一样全是裸字 + 阴影，不套描边胶囊。
 * 主屏其它信息都是「壁纸上的白字」，只有语音那块包一层框，看着像两个软件拼的。
 */

/**
 * 正文：她说的话 / 听写原文 / 报错。
 * 跟日期同一档（TypeLook.contentSize），轻重靠透明度分，别写死 14sp。
 */
@Composable
private fun VoiceLine(
    text: String,
    modifier: Modifier = Modifier,
) {
    val type = LocalTypeLook.current
    Text(
        text,
        color = Color.White.copy(alpha = 0.92f),
        fontFamily = type.font.toFamily(),
        fontSize = type.contentSize.sp,
        lineHeight = (type.contentSize * 1.35f).sp,
        fontWeight = FontWeight.Medium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(shadow = StatShadow),
        modifier = modifier,
    )
}

/** 访客模式（F26）：右上角一个小角标，记录都收着呢——主人的底气，不是访客的提示。 */
@Composable
private fun GuestBadge(
    modifier: Modifier = Modifier,
) {
    val type = LocalTypeLook.current
    Surface(
        modifier = modifier,
        color = Color.Black.copy(alpha = 0.45f),
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            "访客",
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            color = Color.White.copy(alpha = 0.6f),
            fontFamily = type.font.toFamily(),
            fontSize = type.badgeSize.sp,
            style = TextStyle(shadow = StatShadow),
        )
    }
}

/**
 * 状态行：呼吸的小图标（麦克风 / 问号 / 小圆点）+ 一句话说明现在在干嘛，
 * 有倒计时时下方带一条细线。字号用日期那一档（metaSize），与正文差一档主次分明。
 * 只有这一行按 150ms 自刷新，主屏别的部分不跟着重组。
 */
@Composable
private fun VoiceStatus(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = Icons.Outlined.Mic,
    dot: Boolean = false,
    progress: Float? = null,
) {
    val colors = MaterialTheme.colorScheme
    val type = LocalTypeLook.current
    val infinite = rememberInfiniteTransition(label = "voiceStatus")
    val pulse by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "voiceStatusPulse",
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                dot -> Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colors.primary.copy(alpha = 0.45f + 0.55f * pulse)),
                )
                icon != null -> Icon(
                    icon,
                    contentDescription = null,
                    tint = colors.primary.copy(alpha = 0.45f + 0.55f * pulse),
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                label,
                color = Color.White.copy(alpha = 0.76f),
                fontFamily = type.font.toFamily(),
                fontSize = type.metaSize.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.3.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(shadow = StatShadow),
            )
        }
        if (progress != null) {
            Box(
                modifier = Modifier
                    .width(132.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(2.dp)
                            .background(colors.primary.copy(alpha = 0.88f)),
                    )
                }
            }
        }
    }
}

/** 听写中：上面出 ASR 原句，下面的状态行呼吸；只有它跟语音流重组。 */
@Composable
private fun LiveListeningVoice(
    voice: StateFlow<VoiceState>,
    modifier: Modifier = Modifier,
) {
    val state by voice.collectAsStateWithLifecycle()
    val blank = state.text.isBlank()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!blank) {
            VoiceLine(state.text, modifier = Modifier.fillMaxWidth(0.46f))
        }
        VoiceStatus(
            label = if (state.settled && blank) "没听清" else "在听",
            icon = Icons.Outlined.Mic,
        )
    }
}

/**
 * 免唤醒窗的「轮到你了」状态行：她说完后窗口开着时贴在左下角正文下方，
 * 写清楚现在在等什么（接话 / 回答 / 确认），细线走完就关窗。
 */
@Composable
private fun VoiceFollowUpStatus(
    fromMs: Long,
    untilMs: Long,
    waitKind: String?,
) {
    val now by produceState(SystemClock.elapsedRealtime(), fromMs, untilMs) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(150)
        }
    }
    val span = untilMs - fromMs
    if (span <= 0L || now < fromMs || now >= untilMs) return
    // 她的 TTS 比她字数估的久时，抑制窗还压着（服务端 bypass 同样拦住），
    // 这时窗口还不算开，别亮「在听」骗人。
    if (ConversationBus.speaking(now)) return
    val waiting = waitKind == "confirm" || waitKind == "clarify"
    val label = when (waitKind) {
        "confirm" -> "在等你确认 · 说「确认」"
        "clarify" -> "在等你回答"
        else -> "在听 · 直接说"
    }
    VoiceStatus(
        label = label,
        icon = if (waiting) Icons.Outlined.HelpOutline else Icons.Outlined.Mic,
        progress = ((untilMs - now).toFloat() / span.toFloat()).coerceIn(0f, 1f),
    )
}

/** 番茄钟细环（F9）：倒计时走环、正计时满环，中间是时间。 */
@Composable
internal fun TimerRing(
    timer: TimerStatus,
    modifier: Modifier = Modifier,
) {
    // 两次快照之间本地每秒续走：key 换新快照时归零重数
    val tick by produceState(0, timer) {
        while (true) {
            kotlinx.coroutines.delay(1_000)
            value++
        }
    }
    val progress: Float
    val shown: Int
    if (timer.isStopwatch) {
        progress = 1f
        shown = timer.seconds + tick
    } else {
        shown = (timer.secondsLeft - tick).coerceAtLeast(0)
        progress = if (timer.totalSec > 0) shown.toFloat() / timer.totalSec else 0f
    }
    val track = Color.White.copy(alpha = 0.16f)
    val ring = Color.White.copy(alpha = 0.85f)
    Box(modifier = modifier.size(64.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = ring,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Text(
            formatTimer(shown),
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(shadow = StatShadow),
        )
    }
}

private fun formatTimer(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}
