package com.proboo.app.ui

import android.app.Activity
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import com.proboo.app.R
import com.proboo.app.limits.LimitRepository

private val night = darkColorScheme(
    primary=Color(0xFFA8F078), onPrimary=Color(0xFF11240C), primaryContainer=Color(0xFF243D22),
    onPrimaryContainer=Color(0xFFC9FFAA), secondary=Color(0xFF72D6C9), onSecondary=Color(0xFF042D29),
    secondaryContainer=Color(0xFF263A32), onSecondaryContainer=Color(0xFFB8F993),
    tertiary=Color(0xFFA99BFF), error=Color(0xFFFF8989),
    background=Color(0xFF0B1014), onBackground=Color(0xFFF5F7FA),
    surface=Color(0xFF141C22), onSurface=Color(0xFFF5F7FA), surfaceVariant=Color(0xFF1C262E),
    onSurfaceVariant=Color(0xFFADBBC6), outline=Color(0xFF75818B), outlineVariant=Color(0xFF303E46),
    surfaceContainerLowest=Color(0xFF0B1014), surfaceContainerLow=Color(0xFF141C22),
    surfaceContainer=Color(0xFF192229), surfaceContainerHigh=Color(0xFF1C262E),
    surfaceContainerHighest=Color(0xFF243039)
)
private val day = lightColorScheme(
    primary=Color(0xFF176B50), onPrimary=Color.White, primaryContainer=Color(0xFFD4F4DF),
    onPrimaryContainer=Color(0xFF093822), secondary=Color(0xFF087F78),
    secondaryContainer=Color(0xFFD5F2E4), onSecondaryContainer=Color(0xFF11583F),
    tertiary=Color(0xFF6756D6), background=Color(0xFFF5F7F5), onBackground=Color(0xFF14251F),
    surface=Color.White, onSurface=Color(0xFF14251F), surfaceVariant=Color(0xFFE8EFEB),
    onSurfaceVariant=Color(0xFF53645D), outlineVariant=Color(0xFFD0DCD5),
    surfaceContainerLowest=Color.White, surfaceContainerLow=Color.White,
    surfaceContainer=Color(0xFFEFF4F1), surfaceContainerHigh=Color(0xFFEAF1ED),
    surfaceContainerHighest=Color(0xFFE2ECE6)
)
@OptIn(ExperimentalTextApi::class)
private val manrope = FontFamily(listOf(400,500,600,700,800).map {
    Font(R.font.manrope, FontWeight(it), variationSettings=FontVariation.Settings(FontVariation.weight(it)))
})
private fun style(size: Int, height: Int, weight: Int) = TextStyle(
    fontFamily=manrope,fontSize=size.sp, lineHeight=height.sp,fontWeight=FontWeight(weight),
    letterSpacing=(if (size >= 22) -0.7 else 0.0).sp
)
private val type = Typography(
    displayLarge=style(54,62,800), displayMedium=style(44,52,800),displaySmall=style(36,44,800),
    headlineLarge=style(31,40,800),headlineMedium=style(27,34,800),headlineSmall=style(23,31,700),
    titleLarge=style(21,28,700),titleMedium=style(17,24,700),titleSmall=style(15,22,700),
    bodyLarge=style(16,24,500),bodyMedium=style(14,21,500),bodySmall=style(12,18,500),
    labelLarge=style(14,20,700),labelMedium=style(12,17,700),labelSmall=style(11,16,700)
)
@Composable
fun ProTheme(theme: String, content: @Composable () -> Unit) {
    val dark = theme == "Dark" || (theme == "System" && isSystemInDarkTheme())
    val view = LocalView.current
    SideEffect {
        val activity = view.context as? Activity
        if (activity != null) WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val target = if (dark) night else day
    val bg by animateColorAsState(target.background, tween(210))
    val card by animateColorAsState(target.surface, tween(210))
    MaterialTheme(colorScheme=target.copy(background=bg, surface=card), typography=type,
        shapes=Shapes(medium=RoundedCornerShape(16.dp),large=RoundedCornerShape(22.dp)),content=content)
}
val colors @Composable get() = MaterialTheme.colorScheme
val fonts @Composable get() = MaterialTheme.typography
val gutter = PaddingValues(start=18.dp,end=18.dp,top=8.dp,bottom=28.dp)

// Fixed light sources and translucent surfaces keep rendering independent of backdrop blur support.
@Composable fun Modifier.aurora(): Modifier {
    val bg=colors.background
    val nightMode=bg.luminance()<.5f
    val green=if(nightMode)Color(0xFF187568) else Color(0xFF91E9C4)
    val blue=if(nightMode)Color(0xFF284373) else Color(0xFFACDCF7)
    val violet=if(nightMode)Color(0xFF6546A1) else Color(0xFFC4BAFF)
    val sea=if(nightMode)Color(0xFF117C8B) else Color(0xFF7DE5E4)
    return drawWithCache {
        // Only the soft background is downsampled. Rasterize its five gradients
        // once per size/theme so scrolling and crossfades need one texture draw.
        val scale = minOf(.25f, 512f / size.maxDimension.coerceAtLeast(1f))
        val w = (size.width * scale).toInt().coerceAtLeast(1)
        val h = (size.height * scale).toInt().coerceAtLeast(1)
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(bg.toArgb())
        val paint = android.graphics.Paint()
        fun light(x: Float, y: Float, radius: Float, tint: Color, opacity: Float, middle: Float? = null) {
            val stops = if (middle == null) listOf(opacity, 0f) else listOf(opacity, middle, 0f)
            paint.shader = android.graphics.RadialGradient(w * x, h * y, w * radius,
                stops.map { tint.copy(alpha = it).toArgb() }.toIntArray(), null,
                android.graphics.Shader.TileMode.CLAMP)
            canvas.drawPaint(paint)
        }
        light(.04f, .05f, .85f, green, .68f)
        light(1.06f, .56f, .92f, blue, .66f)
        light(.93f, .12f, .51f, blue, .38f)
        light(.91f, .94f, .58f, violet, .72f, .21f)
        light(.17f, .96f, .50f, sea, .66f)
        val image = bitmap.asImageBitmap()
        val destination = IntSize(size.width.toInt(), size.height.toInt())
        onDrawBehind {
            drawImage(image, srcOffset = IntOffset.Zero, srcSize = IntSize(w, h),
                dstSize = destination, filterQuality = FilterQuality.Low)
        }
    }
}

@Composable fun Modifier.glass(): Modifier {
    val dark=colors.background.luminance()<.5f
    val shape=RoundedCornerShape(24.dp)
    val glaze=if(dark)listOf(Color(0x8143545E),Color(0x8A15222D),Color(0x76243246))
        else listOf(Color(0xE6FFFFFF),Color(0x90FFFFFF),Color(0xBFFBFFFD))
    val edge=if(dark) listOf(Color(0x6ADAF9FF),Color(0x10E6FFFF),Color(0x437AC4C1))
        else listOf(Color.White,Color(0x7782B7A4),Color.White)
    return clip(shape).background(Brush.linearGradient(glaze)).drawWithCache {
        val frost=Brush.verticalGradient(listOf(Color.White.copy(if(dark).065f else .32f),Color.Transparent),
            endY=minOf(size.height,42.dp.toPx()))
        val shine=Brush.horizontalGradient(listOf(Color.Transparent,Color.White.copy(.46f),Color.Transparent))
        onDrawBehind {
            drawRect(frost)
            drawLine(shine,Offset(0f,.8.dp.toPx()),Offset(size.width*.68f,.8.dp.toPx()),1.dp.toPx())
        }
    }.border(1.dp,Brush.linearGradient(edge),shape)
}
@Composable fun Signature(modifier:Modifier=Modifier) {
    Text("made with 🩷 by Bansirajsinh",modifier,
        style=fonts.labelSmall,color=colors.onSurfaceVariant,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
}

/** Avoids Material 3 1.4 SnackbarHost's currentRecomposeScope crash inside inline containers. */
@Composable fun ProSnackbarHost(host: SnackbarHostState, modifier: Modifier = Modifier) {
    val current = host.currentSnackbarData
    val accessibility = LocalAccessibilityManager.current
    var displayed by remember { mutableStateOf<SnackbarData?>(null) }
    LaunchedEffect(current) {
        if (current == null) {
            kotlinx.coroutines.delay(160)
            displayed = null
            return@LaunchedEffect
        }
        displayed = current
        // A custom host must resume showSnackbar itself, or later messages
        // stay queued and the first one permanently covers the screen.
        val visual = current.visuals
        val timeout = when (visual.duration) {
            SnackbarDuration.Short -> 4_000L
            SnackbarDuration.Long -> 10_000L
            SnackbarDuration.Indefinite -> return@LaunchedEffect
        }
        val duration = accessibility?.calculateRecommendedTimeoutMillis(
            timeout, containsIcons = true, containsText = true,
            containsControls = visual.actionLabel != null || visual.withDismissAction
        ) ?: timeout
        kotlinx.coroutines.delay(duration)
        current.dismiss()
    }
    AnimatedVisibility(
        visible = current != null,
        enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.94f),
        exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.94f),
        modifier = modifier
    ) {
        (current ?: displayed)?.let { Snackbar(it, shape = RoundedCornerShape(22.dp)) }
    }
}

@Composable fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth().glass(),shape=RoundedCornerShape(24.dp),color=Color.Transparent,contentColor=colors.onSurface) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
    }
}
@Composable fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text,modifier,style=fonts.bodyMedium,color=colors.onSurfaceVariant)
}
@Composable fun Heading(text: String) = Text(text,style=fonts.titleMedium)
@Composable fun Symbol(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(modifier.size(40.dp).background(colors.primary.copy(alpha=.12f),CircleShape),contentAlignment=Alignment.Center) {
        Icon(icon,null,Modifier.size(22.dp),tint=colors.primary)
    }
}
@Composable fun Metric(name: String, value: String, modifier: Modifier=Modifier) {
    Column(modifier) {
        Text(value,style=fonts.titleLarge)
        Text(name,style=fonts.bodySmall,color=colors.onSurfaceVariant)
    }
}

@Composable fun AppIcon(pkg: String, repo: LimitRepository, size: Int = 36) {
    val bitmap by produceState<ImageBitmap?>(null,pkg) { value = repo.icon(pkg) }
    Box(Modifier.size(size.dp).clip(CircleShape).background(colors.surfaceVariant),contentAlignment=Alignment.Center) {
        bitmap?.let { Image(it,null,Modifier.fillMaxSize()) } ?: Text(pkg.substringAfterLast('.').take(1).uppercase())
    }
}

@Composable fun Dial(values: List<Pair<Float,Color>>, modifier: Modifier, center: @Composable ()->Unit) {
    val track = colors.surfaceVariant
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started=true }
    val reveal by animateFloatAsState(if(started) 1f else 0f,tween(330))
    Box(modifier.aspectRatio(1f),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.width*.064f
            val style = Stroke(stroke,cap=StrokeCap.Round)
            val d = size.width-stroke
            drawCircle(track,d/2,style=style)
            var angle = -90f
            for ((portion,tint) in values) {
                val sweep = portion.coerceIn(0f,1f)*360*reveal
                val gap = if(values.size > 1) minOf(sweep*.7f,11f) else 0f
                if (sweep>0) drawArc(tint,angle+gap/2,sweep-gap,false,Offset(stroke/2,stroke/2), Size(d,d),style=style)
                angle+=sweep
            }
        }
        center()
    }
}
fun duration(ms: Long): String {
    val m = ms.coerceAtLeast(0)/60000
    return when {
        m>=60 -> "${m/60}h ${m%60}m"
        ms in 1..59999 -> "${maxOf(1,ms/1000)}s"
        else -> "${m}m"
    }
}
