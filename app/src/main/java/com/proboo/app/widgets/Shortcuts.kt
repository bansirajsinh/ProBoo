package com.proboo.app.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import com.proboo.app.MainActivity
import com.proboo.app.R

private fun Context.route(screen: String) = Intent(this, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    .setData(Uri.Builder().scheme("proboo").authority("open").appendPath(screen).build())
    .putExtra("route", screen)

internal fun Context.shortcut(screen: String) = PendingIntent.getActivity(
    this, screen.hashCode(), route(screen), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)

class ProBooWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.shortcuts)
        views.setOnClickPendingIntent(R.id.focus_link, context.shortcut("focus"))
        views.setOnClickPendingIntent(R.id.planner_link, context.shortcut("calendar"))
        views.setOnClickPendingIntent(R.id.task_link, context.shortcut("tasks"))
        manager.updateAppWidget(ids, views)
    }
}

class FocusTileService : TileService() {
    // The PendingIntent overload was added in API 34. Older devices have only Intent.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        unlockAndRun {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(shortcut("focus"))
            else startActivityAndCollapse(route("focus"))
        }
    }
}
