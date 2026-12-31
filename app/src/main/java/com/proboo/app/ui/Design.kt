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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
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
    primary=Color(0xFF70E9CC), onPrimary=Color(0xFF00251F), primaryContainer=Color(0xFF123E3B),
    onPrimaryContainer=Color(0xFFA1F5DF), secondary=Color(0xFF93B7FF), onSecondary=Color(0xFF091E42),
    secondaryContainer=Color(0xFF203458), onSecondaryContainer=Color(0xFFCFDFFF),
    tertiary=Color(0xFFA99BFF), error=Color(0xFFFF8989),
    background=Color(0xFF060D20), onBackground=Color(0xFFF5F7FA),
    surface=Color(0xFF0A142C), onSurface=Color(0xFFF5F7FA), surfaceVariant=Color(0xFF152343),
    onSurfaceVariant=Color(0xFFCBD7EB), outline=Color(0xFF75818B), outlineVariant=Color(0xFF303E46),
    surfaceContainerLowest=Color(0xFF060D20), surfaceContainerLow=Color(0xFF0A142C),
    surfaceContainer=Color(0xFF111D37), surfaceContainerHigh=Color(0xFF152343),
    surfaceContainerHighest=Color(0xFF152334)
)
@OptIn(ExperimentalTextApi::class)
private val manrope = FontFamily(listOf(400,500,600,700,800).map {
    Font(R.font.manrope, FontWeight(it), variationSettings=FontVariation.Settings(FontVariation.weight(it)))
})
private fun style(size: Int, height: Int, weight: Int) = TextStyle(
    fontFamily=manrope,fontSize=size.sp, lineHeight=height.sp,fontWeight=FontWeight(weight),
    letterSpacing=when {
        size >= 36 -> (-1).sp
        size >= 22 -> (-.6).sp
        size >= 17 -> (-.2).sp
        size <= 12 -> .16.sp
        else -> 0.sp
    },
    fontFeatureSettings = if (size >= 21) "tnum" else null
)
private val type = Typography(
    displayLarge=style(54,62,800), displayMedium=style(44,52,800),displaySmall=style(36,44,800),
    headlineLarge=style(31,40,800),headlineMedium=style(27,34,800),headlineSmall=style(23,31,700),
    titleLarge=style(21,28,700),titleMedium=style(17,24,700),titleSmall=style(15,22,700),
    bodyLarge=style(16,24,500),bodyMedium=style(14,21,500),bodySmall=style(12,18,500),
    labelLarge=style(14,20,700),labelMedium=style(12,17,700),labelSmall=style(11,16,700)
)
@Composable
fun ProTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    SideEffect {
        val activity = view.context as? Activity
        if (activity != null) WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
    MaterialTheme(colorScheme = night, typography = type,
        shapes=Shapes(medium=RoundedCornerShape(16.dp),large=RoundedCornerShape(22.dp)),content=content)
}
val colors @Composable get() = MaterialTheme.colorScheme
val fonts @Composable get() = MaterialTheme.typography
val gutter = PaddingValues(start=20.dp,end=20.dp,top=16.dp,bottom=36.dp)
val sectionSpacing = Arrangement.spacedBy(20.dp)
val controlSpacing = Arrangement.spacedBy(14.dp)

fun Modifier.aurora(): Modifier = drawWithCache {
    val backdrop = DropletBackdrop().apply { setBounds(0, 0, size.width.toInt(), size.height.toInt()) }
    onDrawBehind { drawIntoCanvas { backdrop.draw(it.nativeCanvas) } }
}

/** A shallow curved reflection follows the upper edge. Keep the middle clear for text. */
internal fun Modifier.waterReflection(): Modifier {
    return drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val depth = minOf(42.dp.toPx(), h * .36f)
        val glint = Path().apply {
            moveTo(0f, depth * .68f)
            cubicTo(w * .21f, depth * 1.14f, w * .52f, -depth * .36f, w, depth * .22f)
        }
        val reflection = Path().apply {
            addPath(glint)
            lineTo(w, 0f)
            lineTo(0f, 0f)
            close()
        }
        val surface = Brush.linearGradient(listOf(Color(0x1CDEFFFF), Color(0x08CCEDFF),
            Color.Transparent, Color(0x15C6C5FF)), end = Offset(w, depth))
        val filament = Brush.horizontalGradient(listOf(Color.Transparent, Color(0x31B4EDFF),
            Color.Transparent, Color.Transparent, Color(0x21BAD6FF)))
        val rim = Brush.radialGradient(listOf(Color(0x1963DDFF), Color.Transparent),
            center = Offset(w * .86f, h + depth * .8f), radius = depth * 2.25f)
        val thickness = .7.dp.toPx()
        onDrawBehind {
            drawRect(rim)
            drawPath(reflection, surface)
            drawPath(glint, filament, style = Stroke(width = thickness))
        }
    }
}

@Composable fun Modifier.glass(): Modifier {
    val shape=RoundedCornerShape(24.dp)
    val glaze=listOf(Color(0x6244567A), Color(0x87060D22), Color(0x63111B40))
    val edge=listOf(Color(0x76E3ECFF), Color(0x17B5D2FF), Color(0x57929FD7))
    return clip(shape).background(Brush.linearGradient(glaze)).waterReflection().drawWithCache {
        val frost=Brush.verticalGradient(listOf(Color.White.copy(.065f),Color.Transparent),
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
        (current ?: displayed)?.let { Snackbar(it, modifier = Modifier.glass(), containerColor=Color(0xD7101933), contentColor=colors.onSurface, actionColor=colors.primary, shape = RoundedCornerShape(22.dp)) }
    }
}

@Composable fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth().glass(),shape=RoundedCornerShape(24.dp),color=Color.Transparent,contentColor=colors.onSurface) {
        Column(Modifier.padding(20.dp),verticalArrangement=controlSpacing,content=content)
    }
}
@Composable fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text,modifier,style=fonts.bodyMedium,color=colors.onSurfaceVariant)
}
@Composable fun Heading(text: String) = Text(text,style=fonts.titleMedium)
@Composable fun Symbol(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(modifier.size(40.dp).lens(),contentAlignment=Alignment.Center) {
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
