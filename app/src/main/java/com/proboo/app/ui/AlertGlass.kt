package com.proboo.app.ui

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterText as TextButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

/** Both in-app and lock-screen alerts use the same contrast and glass lighting. */
@Composable
internal fun AlertGlass(content: @Composable BoxScope.() -> Unit) {
    val palette = darkColorScheme(
        primary = Color(0xFF83F2D4), onPrimary = Color(0xFF10291E),
        background = Color(0xFF02060F), surface = Color(0xFF081421),
        onSurface = Color(0xFFF9FAFF), onBackground = Color(0xFFF9FAFF),
        onSurfaceVariant = Color(0xFFD5E5EE), outline = Color(0xFF94AAB8),
        error = Color(0xFFFFBCB4)
    )
    MaterialTheme(colorScheme = palette) {
        Box(Modifier.fillMaxSize().aurora().safeDrawingPadding(), contentAlignment = Alignment.Center, content = content)
    }
}

internal fun Modifier.alertPill(): Modifier = clip(CircleShape)
    .background(Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x161A344D))))
    .border(1.dp, Brush.linearGradient(listOf(Color(0x91FFFFFF), Color(0x268EEAFF),
        Color(0x4CCBD5FF))), CircleShape)

@Composable
internal fun AlertBadge(icon: ImageVector, title: String) {
    Row(Modifier.alertPill().padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.labelLarge, letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Release must be deliberate. Cancellation, rotation and a different queued alarm reset the thumb. */
@Composable
internal fun SwipeComplete(label: String, confirmLabel: String, enabled: Boolean, onComplete: () -> Unit) {
    val action by rememberUpdatedState(onComplete)
    var buttons by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    if (buttons) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton({ buttons = false }, Modifier.alertPill().heightIn(min = 54.dp), enabled = enabled) {
                Text("Cancel", Modifier.padding(horizontal = 8.dp), color = Color.White)
            }
            Button({ buttons = false; action() }, Modifier.weight(1f).heightIn(min = 54.dp), enabled = enabled) {
                Text(confirmLabel, textAlign = TextAlign.Center)
            }
        }
        return
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val thumb = 54.dp
    val thumbPx = with(LocalDensity.current) { thumb.toPx() }
    var width by remember { mutableIntStateOf(0) }
    val travel = (width - thumbPx).coerceAtLeast(1f)
    var fraction by remember(enabled, width, rtl) { mutableFloatStateOf(0f) }
    var dragging by remember(enabled, width, rtl) { mutableStateOf(false) }
    val progress by animateFloatAsState(fraction, if (dragging) snap() else tween(210), label = "Slide back")
    val shape = RoundedCornerShape(36.dp)
    Box(Modifier.fillMaxWidth().testTag("alarm-swipe").clip(shape)
        .background(Brush.horizontalGradient(listOf(Color(0x73319A85), Color(0xB0193348), Color(0x695E548C))))
        .border(1.dp, Brush.linearGradient(listOf(Color(0xBAE4FFF1), Color(0x457CCABB),
            Color(0x88D6EFFF))), shape)
        .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Show completion buttons") { buttons = true }
        .padding(6.dp).onSizeChanged { width = it.width }
        .pointerInput(enabled, travel, rtl) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                // Check the original touch, not the first frame after touch slop.
                // A busy device can deliver most of a swipe in one move.
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = if (rtl) size.width - down.position.x else down.position.x
                if (start > thumbPx * 1.5f) return@awaitEachGesture
                val first = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                    change.consume()
                } ?: return@awaitEachGesture
                if (first.id != down.id) return@awaitEachGesture
                fun progressAt(x: Float) = (((if (rtl) size.width - x else x) - start) / travel)
                    .coerceIn(0f, 1f)
                dragging = true
                fraction = progressAt(first.position.x)
                var sameFinger = true
                val released = horizontalDrag(down.id) { change ->
                    if (change.id != down.id) sameFinger = false
                    change.consume()
                    fraction = progressAt(change.position.x)
                }
                val confirmed = released && sameFinger && fraction >= .82f
                dragging = false
                fraction = 0f
                if (confirmed) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    action()
                }
            }
        }, contentAlignment = Alignment.CenterStart) {
        Row(Modifier.fillMaxWidth().heightIn(min = thumb).padding(start = 62.dp, end = 12.dp)
            .graphicsLayer { alpha = (1f - progress * 2.6f).coerceIn(0f, 1f) },
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = Color.White.copy(if (enabled) 1f else .58f),
                style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Icon(Icons.Rounded.KeyboardDoubleArrowRight, null, Modifier.size(24.dp)
                .graphicsLayer { scaleX = if (rtl) -1f else 1f }, tint = Color(0xFFBCEEDB))
        }
        Box(Modifier.offset { IntOffset((progress * travel).roundToInt(), 0) }
            .size(thumb).clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFFE3FFFA), Color(0xFF92F5DD), Color(0xFF61DEB6))))
            .border(1.dp, Color.White.copy(.75f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, null, Modifier.size(30.dp), tint = Color(0xFF143524))
        }
    }
}
