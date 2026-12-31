package com.proboo.app.limits

import com.proboo.app.ui.GlassField

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterIcon as IconButton
import com.proboo.app.ui.WaterChip as FilterChip
import com.proboo.app.ui.WaterDialog as AlertDialog
import com.proboo.app.ui.GlassClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.ui.graphics.Color
import com.proboo.app.ui.glass
import com.proboo.app.ui.aurora
import com.proboo.app.data.ToneSettings
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val colors @Composable get() = MaterialTheme.colorScheme
private val type @Composable get() = MaterialTheme.typography
private val shape = RoundedCornerShape(22.dp)
private val categories = listOf("Productive", "Distracting", "Neutral", "Essential",
    "Entertainment", "Educational", "Social Media")

@Composable
fun LimitsScreen(repo: LimitRepository, active: Boolean, focusing: Boolean, permissions: () -> Unit) {
    val apps by repo.apps.collectAsStateWithLifecycle()
    val limits by repo.rules.collectAsStateWithLifecycle(emptyList())
    val totals by repo.totals.collectAsStateWithLifecycle(emptyList())
    val now by repo.clock.collectAsStateWithLifecycle(ZonedDateTime.now())
    val usage by repo.usage.collectAsStateWithLifecycle(emptyList())
    val usageAccess by repo.hasUsageAccess.collectAsStateWithLifecycle()
    val issue by LimitService.issue.collectAsStateWithLifecycle()
    val lastCheck by LimitService.lastCheck.collectAsStateWithLifecycle()
    val connection = rememberLimitAccess(active)
    val context = LocalContext.current
    val xiaomi = remember { hasXiaomiControls() }
    val paused = connection == LimitAccess.DISCONNECTED
    val lastExit by produceState<String?>(null, paused) {
        value = if (paused) recentLimitExit(context) else null
    }
    var tryApp by remember { mutableStateOf<InstalledApp?>(null) }
    var needsSetup by rememberSaveable { mutableStateOf(false) }
    var startEnabled by rememberSaveable { mutableStateOf(false) }
    val byPackage = remember(limits) { limits.associateBy { it.pkg } }
    val daily = remember(usage) { usage.associateBy { it.pkg } }
    val counted = remember(totals) { totals.associateBy { it.pkg to it.bucket } }
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All apps") }
    var sort by rememberSaveable { mutableStateOf("Limits first") }
    var sorting by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        loading = true
        failed = false
        try { repo.refresh(force = reload > 0) } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { failed = true }
        loading = false
    }
    val visible = remember(apps, byPackage, daily, counted, filter, sort, search, now) {
        fun ledger(pkg: String) = byPackage[pkg]?.takeIf { it.enabled && it.timed() }?.let {
            counted[pkg to it.bucket(now)] ?: Totals()
        }
        val set = apps.filter { app ->
            val rule = byPackage[app.pkg]
            val category = rule?.category ?: "Neutral"
            (app.label.contains(search.trim(), true) || app.pkg.contains(search.trim(), true) ||
                category.contains(search.trim(), true)) && when (filter) {
                "All apps" -> true
                "Limited" -> rule?.enabled == true
                "Focus list" -> rule?.focusBlock == true
                else -> category == filter
            }
        }
        when (sort) {
            "Screen time" -> set.sortedByDescending { ledger(it.pkg)?.used ?: daily[it.pkg]?.ms ?: 0L }
            "Openings" -> set.sortedByDescending { ledger(it.pkg)?.opens ?: daily[it.pkg]?.opens ?: 0 }
            "Name" -> set
            else -> set.sortedBy {
                val rule = byPackage[it.pkg]
                when {
                    rule?.enabled == true -> 0
                    rule?.nudgeOnly() == true || rule?.focusBlock == true -> 1
                    else -> 2
                }
            }
        }
    }
    val count = apps.count { byPackage[it.pkg]?.enabled == true }
    val nudges = apps.count { byPackage[it.pkg]?.nudgeOnly() == true }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 36.dp),
        verticalArrangement = com.proboo.app.ui.sectionSpacing
    ) {
        item("status") {
            Surface(
                onClick = permissions, shape = shape,
                color = (if (active) colors.primary else colors.error).copy(alpha = .095f)
            ) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (active) Icons.Rounded.Shield else Icons.Rounded.Info,
                        contentDescription = null, tint = if (active) colors.primary else colors.error)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(when {
                            !active -> connection.title
                            count == 0 -> "Connected  ·  No daily limits"
                            else -> "Connected  ·  $count enabled"
                        },
                            style = type.titleMedium, fontWeight = FontWeight.Bold)
                        Text(when {
                            !active -> connection.guide
                            !usageAccess -> "Tap to allow Usage access for reports and missed app switches."
                            else -> "Usage access on  ·  Tap to manage access"
                        },
                            style = type.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, null)
                }
            }
            issue?.let { Text(it, color = colors.error, style = type.bodySmall) }
            if (active) lastCheck?.let { Text("Last check · $it", style = type.bodySmall, color = colors.primary) }
            if (!active) {
                if (paused) {
                    lastExit?.let { Text(it, style = type.bodySmall, color = colors.onSurfaceVariant) }
                    if (xiaomi) {
                        Text("Allow ProBoo to start in the background so the phone can restart it after cleanup.",
                            style = type.bodySmall)
                        OutlinedButton({ openAutostart(context) }, Modifier.fillMaxWidth()) {
                            Text("Open Background autostart")
                        }
                    }
                }
                Button(permissions, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (paused) "Review Accessibility" else "Set up app limits")
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (nudges > 0) "$nudges with a nudge only. Set a limit for automatic Home."
                        else "Blocks open full screen. Warnings use a banner.",
                        Modifier.weight(1f), style = type.bodySmall, color = colors.onSurfaceVariant)
                    TextButton({ LimitService.testAlert() }) { Text("Test alert") }
                }
            }
        }
        item("alerts") { LimitPreferences() }
        item("recovery") {
            var enabled by remember { mutableStateOf(LimitRecovery.enabled(context)) }
            var show by rememberSaveable { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().glass().padding(horizontal = 18.dp, vertical = 12.dp)) {
                Toggle("Keep limits active", enabled) {
                    enabled = it
                    LimitRecovery.set(context, it)
                }
                Text(if (enabled && !usageAccess) "Allow Usage access to recover missed app switches."
                    else if (enabled) "Refreshes monitoring after unlock and checks for missed app switches."
                    else "Extra checks and connection alerts are off.",
                    style = type.bodySmall, color = colors.onSurfaceVariant)
                TextButton({ show = !show }) {
                    Text(if (show) "Hide connection help" else "Connection & battery help")
                }
                if (show) {
                    if (xiaomi) {
                        OutlinedButton({ openAutostart(context) }, Modifier.fillMaxWidth()) {
                            Text("Open Background autostart")
                        }
                    }
                    Text("1. In App info → Battery, allow background usage. On POCO, choose No restrictions or Unrestricted for ProBoo if available. This can increase battery use.\n\n2. On POCO or Xiaomi, open Settings → Apps → Permissions → Background autostart if available. Allow ProBoo. Leave Usage access on for missed app switches.\n\n3. Tap Test alert to preview the full screen. Tap Check this rule to test a saved block. After unlocking, monitoring refreshes automatically while Android keeps the service connected.",
                        style = type.bodySmall)
                    TextButton({
                        runCatching {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:${context.packageName}")))
                        }.onFailure { permissions() }
                    }) { Text("Open ProBoo app info") }
                    Text("Android controls Accessibility. With notifications allowed, a periodic check can warn you if the switch stays on but the service disconnects.",
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        item("find") {
            GlassField(search, { search = it }, search = true, modifier = Modifier.fillMaxWidth(), singleLine = true,
                shape = RoundedCornerShape(18.dp), placeholder = { Text("Search apps or categories") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (search.isNotEmpty()) null else {
                    { IconButton(onClick = { reload++ }) {
                        Icon(Icons.Rounded.Refresh, "Refresh installed apps")
                    } }
                })
        }
        item("filter") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val options = listOf("All apps", "Limited", "Focus list") +
                        (categories + limits.map { it.category }).distinct()
                    options.forEach { label ->
                        FilterChip(selected = filter == label, onClick = { filter = label },
                            label = { Text(label) })
                    }
                }
                Box {
                    IconButton(onClick = { sorting = true }) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, "Sort by $sort")
                    }
                    DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                        listOf("Limits first", "Name", "Screen time", "Openings").forEach { key ->
                            DropdownMenuItem(
                                text = { Text(key, color = if (key == sort) colors.primary else colors.onSurface) },
                                onClick = { sort = key; sorting = false }
                            )
                        }
                    }
                }
            }
            Text("Today  ·  ${visible.size} apps  ·  $sort",
                style = type.labelMedium, color = colors.onSurfaceVariant)
        }
        if (failed || visible.isEmpty()) item("empty") {
            Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (loading) CircularProgressIndicator() else {
                    Text(when {
                        failed -> "Unable to load installed apps."
                        filter == "Limited" -> "Choose an app to set your first limit."
                        else -> "No matching apps"
                    }, style = type.titleMedium)
                    TextButton(onClick = { search = ""; filter = "All apps"; reload++ }) {
                        Text(if (failed) "Try again" else "Show all apps")
                    }
                }
            }
        }
        items(visible, key = { it.pkg }) { app ->
            val rule = byPackage[app.pkg] ?: AppLimit(app.pkg)
            val summary = counted[app.pkg to rule.bucket(now)] ?: Totals()
            val info = daily[app.pkg]
            Surface(modifier=Modifier.glass(),shape = shape, color = Color.Transparent,
                contentColor=colors.onSurface, onClick = { startEnabled = false; selection = app.pkg }) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = com.proboo.app.ui.controlSpacing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppBadge(repo, app)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = type.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(app.pkg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = colors.onSurfaceVariant, style = type.labelSmall)
                        }
                        Icon(Icons.Rounded.ChevronRight, "Edit ${app.label} limits", tint = colors.onSurfaceVariant)
                    }
                    val activity = when {
                        rule.enabled && rule.timed() -> "${span(summary.used)} tracked since reset"
                        info != null -> "Android today · ${span(info.ms)} · ${info.opens} launches"
                        usageAccess -> "No Android usage recorded"
                        else -> "Usage access off"
                    }
                    Text("$activity  ·  ${rule.category}", style = type.bodySmall, color = colors.onSurfaceVariant)
                    if (rule.enabled || rule.focusBlock) Text(rule.status(summary, now, focusing),
                        style = type.labelLarge, color = if (active) colors.primary else colors.onSurfaceVariant)
                    if (!rule.enabled && rule.category != "Essential") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (rule.nudgeOnly()) "Nudge only" else "No daily limit",
                                Modifier.weight(1f), style = type.labelMedium, color = colors.onSurfaceVariant)
                            OutlinedButton({ startEnabled = true; selection = app.pkg }) { Text("Set limit") }
                        }
                    }
                    if (active && (rule.enabled || rule.nudgeOnly() || rule.focusBlock)) {
                        OutlinedButton({ tryApp = app }) { Text("Check this rule") }
                    }
                    if (rule.enabled && rule.timed()) {
                        LinearProgressIndicator(progress={rule.progressFraction(summary)},modifier=Modifier.fillMaxWidth())
                        if (rule.freeHours || rule.window) {
                            val hours = if (rule.start == rule.end) "All day" else "${time(rule.start)} – ${time(rule.end)}"
                            val label = if (rule.freeHours) "Free hours" else "Allowed hours"
                            Text("$label · $hours" + if (rule.freeHours && rule.window) " · Blocked outside" else "",
                                style = type.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (rule.counts()) Text("${rule.openings} × ${span(rule.openingMs)}" +
                            (if (rule.totals()) " · ${span(rule.daily * 60_000L)} daily cap" else "") +
                            (if (rule.continues()) " · Continuous" else " · One at a time"),
                            style = type.bodySmall, color = colors.onSurfaceVariant)
                        Text("Reset ${time(rule.reset)}  ·  ${if(rule.bonusAllowed()) "Reward passes on" else "No bonus access"}",
                            style=type.labelMedium,color=colors.onSurfaceVariant)
                    }
                }
            }
        }
        item("policy") {
            Text("System controls, calls, enabled keyboards, launchers and ProBoo stay available. " +
                "Timed rules show ProBoo usage since reset. One uninterrupted visit can use several openings. " +
                "Analytics shows Android’s separate calendar-day totals.",
                style = type.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    tryApp?.let { target ->
        val rule = byPackage[target.pkg] ?: AppLimit(target.pkg)
        AlertDialog(onDismissRequest = { tryApp = null }, title = { Text("Open ${target.label}?") },
            text = { Text(when {
                rule.nudgeOnly() -> "Expect a short reminder. A nudge leaves the app open."
                !rule.enabled || rule.mode == Mode.FOCUS -> "This rule only blocks during an active focus session."
                !rule.restrictedDay(now) -> "This rule is off today. Edit the active days to change it."
                rule.guard(now, focusing) != null -> "${rule.guard(now, focusing)}. ProBoo will return you to Home."
                rule.freeNow(now) -> "Free hours are active. Opening this app uses no openings, minutes or reward passes."
                rule.mode == Mode.SCHEDULE -> "During blocked hours, ProBoo will return you to Home."
                else -> "This uses a real visit. Expect a banner and a return to Home when your allowance runs out. If you see neither, check Accessibility and Usage access."
            }) },
            confirmButton = { Button({
                tryApp = null
                runCatching {
                    val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(target.pkg))
                    context.startActivity(launch)
                }.onFailure { android.widget.Toast.makeText(context, "Open the app from your launcher.", android.widget.Toast.LENGTH_LONG).show() }
            }) { Text("Open app") } },
            dismissButton = { TextButton({ tryApp = null }) { Text("Cancel") } })
    }
    val selected = apps.firstOrNull { it.pkg == selection }
    if (selected != null) {
        val saved = byPackage[selected.pkg] ?: AppLimit(selected.pkg)
        LimitEditor(repo, selected, if (startEnabled) saved.copy(enabled = true) else saved, active,
            savedRule = { needsSetup = !active && (it.enabled || it.focusBlock || it.nudgeOnly()) }) {
            selection = null
        }
    }
    if (needsSetup && !active) AlertDialog(
        onDismissRequest = { needsSetup = false },
        title = { Text("Rule saved · setup needed") },
        text = { Text(connection.guide) },
        confirmButton = { Button({ needsSetup = false; permissions() }) { Text("Set up app limits") } },
        dismissButton = { TextButton({ needsSetup = false }) { Text("Later") } }
    )
}

@Composable private fun AppLimit.status(stats: Totals, now: ZonedDateTime, focusing: Boolean): String {
    guard(now, focusing)?.let { return it }
    if (!enabled) return "Focus list only"
    if (mode == Mode.FOCUS) return mode.title
    if (!restrictedDay(now)) return "Off today"
    if (mode == Mode.SCHEDULE) return "Allowed now"
    if (freeNow(now)) return "Free hours active · No time or openings charged"
    val balance = balance(stats)
    if (balance.reason != null) return "${balance.text}\nLocked until ${time(reset)}"
    if (cooldown > 0 && stats.last > 0L) {
        val remaining by produceState(cooldownLeft(stats, System.currentTimeMillis()), stats.last, cooldown, now) {
            while (true) {
                value = cooldownLeft(stats, System.currentTimeMillis())
                if (value == 0L) break
                kotlinx.coroutines.delay(minOf(value, 1_000L))
            }
        }
        if (remaining > 0L) return "${balance.text}\nCooling down · ${span(remaining)}"
    }
    return balance.text
}

@Composable
private fun AppBadge(repo: LimitRepository, app: InstalledApp) {
    val icon by produceState<ImageBitmap?>(null, app.pkg) { value = repo.icon(app.pkg) }
    icon?.let { Image(it, null, Modifier.size(44.dp)) }
        ?: Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Text(app.label.take(1), style = type.titleLarge, color = colors.primary)
        }
}

@Composable private fun time(minutes: Int) = ToneSettings.time(LocalContext.current,minutes)

@Composable
private fun LimitEditor(repo: LimitRepository, app: InstalledApp, initial: AppLimit, active: Boolean,
    savedRule: (AppLimit) -> Unit, close: () -> Unit) {
    var r by rememberSaveable(app.pkg) { mutableStateOf(initial) }
    var custom by rememberSaveable(app.pkg) { mutableStateOf(initial.category !in categories) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val essential = r.category.trim().equals("Essential", ignoreCase = true)
    val enabled = r.enabled && !essential
    val valid = r.category.trim().isNotEmpty() && (!enabled || !r.timed() ||
        ((!r.counts() || (r.openings in 1..999 && r.minutes in 1..1440)) &&
            (!r.totals() || r.daily in 1..1440) && r.cooldown in 0..1440 && r.warning in 0..3600))
    Dialog(onDismissRequest = { if (!saving) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = 640.dp).fillMaxSize(), color = colors.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AppBadge(repo, app)
                    Text(app.label, Modifier.padding(horizontal = 12.dp).weight(1f),
                        style = type.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = close, enabled = !saving) {
                        Icon(Icons.Rounded.Close, "Discard edits")
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(app.pkg, style = type.bodySmall, color = colors.onSurfaceVariant)
                    Text("Category", style = type.titleMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (categories + "Custom").forEach { category ->
                            val isCustom = category == "Custom"
                            FilterChip(selected = if (custom) isCustom else category == r.category,
                                onClick = {
                                    custom = isCustom
                                    r = r.copy(category = if (isCustom) "" else category)
                                }, label = { Text(category) })
                        }
                    }
                    if (custom) GlassField(r.category, { r = r.copy(category = it.take(32)) },
                        Modifier.fillMaxWidth(), singleLine = true, label = { Text("Category name") })
                    if (essential) {
                        Text("Essential apps stay accessible, including during focus.", color = colors.primary)
                    } else {
                        Toggle("Apply limits", r.enabled) {
                            r = r.copy(enabled = it, focusBlock = if (r.mode == Mode.FOCUS) it else r.focusBlock)
                        }
                        OutlinedButton({ r = r.blockAllDay() }, Modifier.fillMaxWidth()) {
                            Text("Block all day")
                        }
                        Text("Sets a 24-hour block for every day. Tap Save limit to apply. You can change it here at any time.",
                            style = type.bodySmall, color = colors.onSurfaceVariant)
                        if (!active) {
                            Text("Enable ProBoo in Accessibility after saving to activate alerts and blocking.",
                                style = type.bodySmall, color = colors.error)
                        } else if (!enabled) {
                            Text(if (r.nudgeOnly()) "A short nudge appears at launch. Turn on Apply limits to end visits automatically."
                                else "Turn on Apply limits to configure automatic blocking.",
                                style = type.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (!(r.mode == Mode.FOCUS && enabled)) {
                            Toggle("Block during focus", r.focusBlock) { r = r.copy(focusBlock = it) }
                        }
                        if (enabled) {
                            Text("Blocking mode", style = type.titleMedium)
                            Surface(color = colors.surface, shape = shape) {
                                Column {
                                    Mode.entries.forEach { mode ->
                                        Row(Modifier.fillMaxWidth()
                                            .clickable { r = r.copy(mode = mode) }
                                            .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                            RadioButton(r.mode == mode, onClick = null)
                                            Spacer(Modifier.width(12.dp))
                                            Column {
                                                Text(mode.title, style = type.titleSmall)
                                                Text(mode.explanation, color = colors.onSurfaceVariant,
                                                    style = type.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                            if (r.timed()) {
                                Text("Daily allowance", style = type.titleMedium)
                                if (r.counts()) {
                                    Amount("Openings", r.openings, 1..999) { r = r.copy(openings = it) }
                                    Amount("Minutes per opening", r.minutes, 1..1440) { r = r.copy(minutes = it) }
                                }
                                if (r.totals()) Amount("Total minutes", r.daily, 1..1440) { r = r.copy(daily = it) }
                                if (r.mode == Mode.COMBINED || r.mode == Mode.SESSION) {
                                    if (r.canContinue()) {
                                        Toggle("Continue to next opening", r.continuous) { r = r.copy(continuous = it) }
                                    }
                                    if (valid) Text(when {
                                        r.strict -> "Strict lock ends the first timed opening and locks the app until reset."
                                        r.cooldown > 0 -> "Each opening ends with a cooldown. Set it to 0 to continue automatically."
                                        !r.continuous -> "Return Home after each opening. Reopen the app to use the next one."
                                        else -> "Up to ${span(r.allowance(Totals(), false))} without leaving. Every ${span(r.openingMs)} uses an opening and shows a notice. Leaving early spends the current opening."
                                    }, style = type.bodySmall, color = colors.onSurfaceVariant)
                                }
                                Amount("Cooldown in minutes", r.cooldown, 0..1440) { r = r.copy(cooldown = it) }
                                Amount("Warning in seconds", r.warning, 0..3600) { r = r.copy(warning = it) }
                                Text("Use 0 to turn off cooldown or warnings. Warnings never exceed half a visit.",
                                    style = type.bodySmall, color = colors.onSurfaceVariant)
                                if (r.mode != Mode.STRICT) {
                                    Toggle("Strict lock on timeout", r.strict) { r = r.copy(strict = it) }
                                    if (!r.strict) Toggle("Allow reward passes", r.rewards) {
                                        r = r.copy(rewards = it)
                                    }
                                }
                                ClockButton("Reset every day", r.reset) { r = r.copy(reset = it) }
                                Text("Hours", style = type.titleMedium)
                                Toggle("Free hours", r.freeHours) { r = r.copy(freeHours = it) }
                                Text("Use this app during the selected hours even after reaching a limit. Free time uses no openings, minutes or reward passes.",
                                    style = type.bodySmall, color = colors.onSurfaceVariant)
                                Toggle("Block outside these hours", r.window) { r = r.copy(window = it) }
                                Text(when {
                                    r.freeHours && r.window -> "Unlimited inside the window. Blocked outside it."
                                    r.freeHours -> "Unlimited inside the window. Normal limits apply outside it."
                                    r.window -> "Normal limits apply inside the window. Blocked outside it."
                                    else -> "Normal limits apply all day."
                                }, style = type.bodyMedium, color = colors.primary)
                                if (r.focusBlock && r.freeHours) Text("Block during focus still applies during free hours.",
                                    style = type.bodySmall, color = colors.onSurfaceVariant)
                            }
                            if (r.mode != Mode.FOCUS) {
                                if (r.mode == Mode.SCHEDULE || r.window || r.freeHours) {
                                    Text(when {
                                        r.mode == Mode.SCHEDULE -> "Blocked hours"
                                        r.freeHours -> "Free hours"
                                        else -> "Allowed hours"
                                    },
                                        style = type.titleMedium)
                                    ClockButton("Start", r.start) { r = r.copy(start = it) }
                                    ClockButton("End", r.end) { r = r.copy(end = it) }
                                    Text("For overnight ranges select both days. Equal times cover the whole day.",
                                        style = type.bodySmall, color = colors.onSurfaceVariant)
                                }
                                Text("Active days", style = type.titleMedium)
                                Row(Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DayOfWeek.values().forEach { day ->
                                        val bit = 1 shl (day.value - 1)
                                        FilterChip(selected = (r.weekdays and bit) != 0,
                                            onClick = {
                                                val mask = r.weekdays xor bit
                                                if (mask > 0) r = r.copy(weekdays = mask)
                                            }, label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)) })
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                error?.let { Text(it, color = colors.error) }
                Button(onClick = {
                    saving = true
                    scope.launch {
                        try {
                            val updated = r.copy(
                                category = if (essential) "Essential" else r.category.trim(),
                                enabled = enabled,
                                focusBlock = !essential && (r.focusBlock || (enabled && r.mode == Mode.FOCUS)),
                                window = r.timed() && r.window,
                                freeHours = r.timed() && r.freeHours,
                                openings = r.openings.takeIf { it in 1..999 } ?: initial.openings,
                                minutes = r.minutes.takeIf { it in 1..1440 } ?: initial.minutes,
                                daily = r.daily.takeIf { it in 1..1440 } ?: initial.daily,
                                cooldown = r.cooldown.takeIf { it in 0..1440 } ?: initial.cooldown,
                                warning = r.warning.takeIf { it in 0..3600 } ?: initial.warning
                            )
                            repo.save(updated)
                            savedRule(updated)
                            close()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            error = "Unable to save. Check storage and try again."
                        } finally { saving = false }
                    }
                }, enabled = valid && !saving,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp)) {
                    Text(when {
                        saving -> "Saving…"
                        enabled -> "Save limit"
                        r.nudgeOnly() -> "Save nudge"
                        else -> "Save changes"
                    })
                }
            }
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, changed: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = value, role = Role.Switch, onValueChange = changed),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onCheckedChange = null)
    }
}

@Composable
private fun Amount(label: String, value: Int, range: IntRange, changed: (Int) -> Unit) {
    GlassField(if (value < 0) "" else value.toString(), {
        if (it.length <= 4 && it.all(Char::isDigit)) changed(it.toIntOrNull() ?: -1)
    }, Modifier.fillMaxWidth(), label = { Text("$label (${range.first}–${range.last})") },
        singleLine = true, shape = RoundedCornerShape(14.dp), isError = value !in range,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun ClockButton(label: String, minutes: Int, change: (Int) -> Unit) {
    val context = LocalContext.current
    var clockOpen by remember { mutableStateOf(false) }
    if(clockOpen) GlassClock(minutes,{clockOpen=false}) { clockOpen=false; change(it) }
    OutlinedButton(onClick = {
        clockOpen=true
    }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, Modifier.weight(1f))
        Text(time(minutes))
    }
}

@Composable
private fun LimitPreferences() {
    val context = LocalContext.current
    var showing by rememberSaveable { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(AlertOption.entries.filter { it.enabled(context) }.toSet()) }
    val summary = when {
        enabled.isEmpty() -> "Only full-screen blocks"
        enabled.size == AlertOption.entries.size -> "Once per visit and at limit changes"
        else -> "${enabled.size} of ${AlertOption.entries.size} reminders on · Blocks always active"
    }
    Row(Modifier.fillMaxWidth().glass().clickable(role = Role.Button) { showing = true }
        .heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(if (enabled.isEmpty()) Icons.Rounded.NotificationsOff else Icons.Rounded.NotificationsActive,
            null, tint = colors.secondary)
        Column(Modifier.weight(1f)) {
            Text("Alert settings", style = type.titleSmall)
            Text(summary, style = type.bodySmall, color = colors.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = colors.primary)
    }
    if (showing) Dialog(onDismissRequest = { showing = false },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(30.dp), color = colors.surfaceContainer) {
            Column(Modifier.aurora().glass().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("App limit alerts", style = type.headlineSmall)
                Text("Switching between screens in the same app stays quiet. Full-screen blocks still apply at the limit.",
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
                for (option in AlertOption.entries) {
                    val checked = option in enabled
                    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch) {
                        option.save(context, it)
                        enabled = if (it) enabled + option else enabled - option
                    }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(option.label, style = type.titleSmall)
                            Text(option.detail, style = type.bodySmall, color = colors.onSurfaceVariant)
                        }
                        Switch(checked, null)
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
                var chime by remember { mutableStateOf(ToneSettings.limitSound(context)) }
                Toggle("Sound when a limit is reached", chime) {
                    chime = it
                    ToneSettings.limitSound(context, it)
                }
                Button({ showing = false }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Done") }
            }
        }
    }
}
