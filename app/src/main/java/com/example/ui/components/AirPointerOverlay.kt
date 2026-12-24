package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.StatusOk
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Full-screen non-intercepting index-finger Air Pointer overlay.
 * Renders a precision studio reticle + radial dwell-click arc + click ripple,
 * and dispatches genuine MotionEvent ACTION_DOWN / ACTION_UP taps onto the
 * root DecorView so users can point at and click any button across the app.
 */
@Composable
fun AirPointerOverlay(
    visible: Boolean,
    pointerX: Float,
    pointerY: Float,
    dwellProgress: Float,
    isPointingPose: Boolean,
    isClicking: Boolean,
    clickEventId: Int,
    lastClickLabel: String,
    modifier: Modifier = Modifier
) {
    val rootView = LocalView.current.rootView
    val clickRipple = remember { Animatable(0f) }
    val latestPointerX by rememberUpdatedState(pointerX)
    val latestPointerY by rememberUpdatedState(pointerY)
    val latestVisible by rememberUpdatedState(visible)

    val badgePaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(235, 243, 243, 241)
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(4f, 0f, 1f, android.graphics.Color.argb(200, 0, 0, 0))
        }
    }

    val lastHandledClickEventId = remember { mutableIntStateOf(clickEventId) }

    LaunchedEffect(visible) {
        if (!visible) {
            clickRipple.snapTo(0f)
        }
    }

    // Dispatch a real touch tap on the window root view only for NEW clickEventId increments
    LaunchedEffect(clickEventId) {
        if (clickEventId <= lastHandledClickEventId.intValue) {
            lastHandledClickEventId.intValue = clickEventId
            return@LaunchedEffect
        }
        lastHandledClickEventId.intValue = clickEventId
        if (!latestVisible) return@LaunchedEffect
        val w = rootView.width
        val h = rootView.height
        val safeX = if (latestPointerX.isFinite()) latestPointerX else 0.5f
        val safeY = if (latestPointerY.isFinite()) latestPointerY else 0.5f
        if (w > 0 && h > 0) {
            val tapX = safeX.coerceIn(0.01f, 0.99f) * w.toFloat()
            val tapY = safeY.coerceIn(0.01f, 0.99f) * h.toFloat()
            dispatchSyntheticTap(rootView, tapX, tapY)
        }
        clickRipple.snapTo(0.02f)
        clickRipple.animateTo(1f, animationSpec = tween(durationMillis = 360))
        clickRipple.snapTo(0f)
    }

    if (!visible) return

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = "Global index finger air pointer cursor"
            }
    ) {
        val safePx = if (pointerX.isFinite()) pointerX else 0.5f
        val safePy = if (pointerY.isFinite()) pointerY else 0.5f
        val cx = safePx.coerceIn(0.01f, 0.99f) * size.width
        val cy = safePy.coerceIn(0.01f, 0.99f) * size.height
        val center = Offset(cx, cy)

        val baseRadius = if (isClicking) 13.dp.toPx() else 18.dp.toPx()
        val tickLen = 7.dp.toPx()
        val accent = when {
            isClicking -> SignalAccent
            dwellProgress > 0.05f -> SignalAccent
            isPointingPose -> StatusOk
            else -> TextPrimary
        }

        // Expanding click ripple burst
        val rippleP = clickRipple.value
        if (rippleP in 0.01f..0.99f) {
            drawCircle(
                color = SignalAccent.copy(alpha = (1f - rippleP) * 0.90f),
                radius = baseRadius + rippleP * 38.dp.toPx(),
                center = center,
                style = Stroke(width = 3.2f)
            )
        }

        // High-contrast dark halo for readability over both dark cards and white buttons
        drawCircle(
            color = Color(0xBB0D0D0F),
            radius = baseRadius + 2.dp.toPx(),
            center = center,
            style = Stroke(width = 5.5f)
        )

        // Outer reticle ring
        drawCircle(
            color = TextPrimary.copy(alpha = 0.88f),
            radius = baseRadius,
            center = center,
            style = Stroke(width = 2.0f)
        )

        // Dwell-to-click radial progress arc
        if (dwellProgress > 0.02f) {
            val arcR = baseRadius + 5.dp.toPx()
            drawArc(
                color = SignalAccent,
                startAngle = -90f,
                sweepAngle = dwellProgress.coerceIn(0f, 1f) * 360f,
                useCenter = false,
                topLeft = Offset(cx - arcR, cy - arcR),
                size = Size(arcR * 2f, arcR * 2f),
                style = Stroke(width = 4.0f, cap = StrokeCap.Round)
            )
        }

        // Precision crosshair ticks
        drawLine(accent, Offset(cx - baseRadius - tickLen, cy), Offset(cx - baseRadius + 3f, cy), strokeWidth = 2.2f)
        drawLine(accent, Offset(cx + baseRadius - 3f, cy), Offset(cx + baseRadius + tickLen, cy), strokeWidth = 2.2f)
        drawLine(accent, Offset(cx, cy - baseRadius - tickLen), Offset(cx, cy - baseRadius + 3f), strokeWidth = 2.2f)
        drawLine(accent, Offset(cx, cy + baseRadius - 3f), Offset(cx, cy + baseRadius + tickLen), strokeWidth = 2.2f)

        // Center aiming dot
        drawCircle(Color(0xCC0D0D0F), radius = 5.5.dp.toPx(), center = center)
        drawCircle(accent, radius = 3.5.dp.toPx(), center = center)

        // Crisp floating mode/click micro-label
        val labelText = when {
            rippleP > 0.01f && lastClickLabel.isNotBlank() -> lastClickLabel
            dwellProgress > 0.05f -> "HOLD ${(dwellProgress * 100).toInt()}%"
            isPointingPose -> "IDX PTR"
            else -> "PTR"
        }
        val tw = badgePaint.measureText(labelText)
        val labelX = (cx - tw * 0.5f).coerceIn(8f, (size.width - tw - 8f).coerceAtLeast(8f))
        val labelY = (cy + baseRadius + 24.dp.toPx()).coerceAtMost(size.height - 12f)
        badgePaint.color = if (rippleP > 0.01f || dwellProgress > 0.05f) {
            android.graphics.Color.rgb(240, 78, 35)
        } else {
            android.graphics.Color.argb(230, 243, 243, 241)
        }
        drawContext.canvas.nativeCanvas.drawText(labelText, labelX, labelY, badgePaint)
    }
}

private suspend fun dispatchSyntheticTap(rootView: android.view.View, x: Float, y: Float) {
    val downTime = SystemClock.uptimeMillis()
    var downDispatched = false
    var downEvent: MotionEvent? = null
    try {
        downEvent = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            x,
            y,
            0
        ).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        rootView.dispatchTouchEvent(downEvent)
        downDispatched = true
        delay(32L)
        withContext(NonCancellable) {
            dispatchReleaseEvent(rootView, downTime, MotionEvent.ACTION_UP, x, y)
            downDispatched = false
        }
    } catch (_: CancellationException) {
        if (downDispatched) {
            withContext(NonCancellable) {
                dispatchReleaseEvent(rootView, downTime, MotionEvent.ACTION_CANCEL, x, y)
                downDispatched = false
            }
        }
    } catch (_: Throwable) {
        if (downDispatched) {
            runCatching { dispatchReleaseEvent(rootView, downTime, MotionEvent.ACTION_CANCEL, x, y) }
        }
    } finally {
        downEvent?.recycle()
    }
}

private fun dispatchReleaseEvent(
    rootView: android.view.View,
    downTime: Long,
    action: Int,
    x: Float,
    y: Float
) {
    val upEvent = MotionEvent.obtain(
        downTime,
        SystemClock.uptimeMillis(),
        action,
        x,
        y,
        0
    ).apply {
        source = InputDevice.SOURCE_TOUCHSCREEN
    }
    try {
        rootView.dispatchTouchEvent(upEvent)
    } catch (_: Throwable) {
        // Ignore safely if window detached mid-tap
    } finally {
        upEvent.recycle()
    }
}
