package com.proboo.app.ui

import com.proboo.app.ui.WaterIcon as IconButton
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.proboo.app.widgets.*

@Composable
internal fun WidgetGallery() {
    val context=LocalContext.current
    val manager=remember(context) { AppWidgetManager.getInstance(context) }
    var manual by remember { mutableStateOf(!manager.isRequestPinAppWidgetSupported) }
    LazyColumn(contentPadding=gutter,verticalArrangement=sectionSpacing) {
        item {
            Panel {
                Heading("A little ProBoo on Home")
                Hint(if(manual) "Touch and hold an empty spot on Home, choose Widgets, then find ProBoo. Hold a widget and drag it into place."
                    else "Tap + and confirm on your launcher. Touch and hold the widget, then drag its edges to resize.")
                Hint("Your launcher sets the grid. Task and habit names are visible on the Home screen.")
            }
        }
        items(WidgetKind.entries, key={it.name}) { kind ->
            val icon = when (kind) {
                WidgetKind.NOTES -> Icons.Rounded.EditNote
                WidgetKind.TASKS -> Icons.Rounded.CheckCircleOutline
                WidgetKind.HABITS -> Icons.Rounded.Spa
                WidgetKind.SCREEN -> Icons.Rounded.Timelapse
                WidgetKind.FOCUS -> Icons.Rounded.Timer
                WidgetKind.MONTH -> Icons.Rounded.CalendarMonth
                WidgetKind.AGENDA -> Icons.Rounded.ViewAgenda
                WidgetKind.QUOTE -> Icons.Rounded.FormatQuote
                WidgetKind.SHORTCUTS -> Icons.Rounded.Widgets
            }
            Row(Modifier.fillMaxWidth().glass().padding(18.dp), verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Symbol(icon)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(kind.title,style=fonts.titleMedium)
                    Text(kind.detail,style=fonts.bodySmall,color=colors.onSurfaceVariant)
                }
                if (!manual) IconButton({
                    val ok = runCatching {
                        manager.requestPinAppWidget(ComponentName(context,kind.provider),null,null)
                    }.getOrDefault(false)
                    if (!ok) manual=true
                }) { Icon(Icons.Rounded.Add, "Pin ${kind.title}", tint=colors.primary) }
            }
        }
    }
}
