package com.proboo.app.limits

import android.app.TimePickerDialog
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
fun LimitsScreen(repo: LimitRepository, active: Boolean, permissions: () -> Unit) {
    val apps by repo.apps.collectAsStateWithLifecycle()
    val limits by repo.rules.collectAsStateWithLifecycle(emptyList())
    val totals by repo.totals.collectAsStateWithLifecycle(emptyList())
    val now by repo.clock.collectAsStateWithLifecycle(ZonedDateTime.now())
    val usage by repo.usage.collectAsStateWithLifecycle(emptyList())
    val usageAccess by repo.hasUsageAccess.collectAsStateWithLifecycle()
    val issue by LimitService.issue.collectAsStateWithLifecycle()
    val connection = rememberLimitAccess(active)
    val context = LocalContext.current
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
        try { repo.refresh() } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { failed = true }
        loading = false
    }
    val visible = remember(apps, byPackage, daily, filter, sort, search) {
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
            "Screen time" -> set.sortedByDescending { daily[it.pkg]?.ms ?: 0L }
            "Openings" -> set.sortedByDescending { daily[it.pkg]?.opens ?: 0 }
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
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
            if (!active) {
                Button(permissions, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Set up app limits")
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (nudges > 0) "$nudges with a nudge only. Set a limit for automatic Home."
                        else "Tap an app to set a limit. Banners use Accessibility.",
                        Modifier.weight(1f), style = type.bodySmall, color = colors.onSurfaceVariant)
                    TextButton({ LimitService.testAlert() }) { Text("Test alert") }
                }
                var chime by remember { mutableStateOf(ToneSettings.limitSound(context)) }
                Toggle("Sound when a limit is reached", chime) {
                    chime = it
                    ToneSettings.limitSound(context, it)
                }
            }
        }
        item("find") {
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                shape = RoundedCornerShape(18.dp), placeholder = { Text("Search apps or categories") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (search.isNotEmpty()) IconButton(onClick = { search = "" }) {
                        Icon(Icons.Rounded.Close, "Clear search")
                    } else IconButton(onClick = { reload++ }) {
                        Icon(Icons.Rounded.Refresh, "Refresh installed apps")
                    }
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
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Text((info?.let { "${span(it.ms)}  ·  ${it.opens} opens" }
                        ?: if (usageAccess) "No usage recorded" else "Usage access off") +
                        "  ·  ${rule.category}", style = type.bodySmall, color = colors.onSurfaceVariant)
                    if (rule.enabled || rule.focusBlock) Text(rule.status(summary, now),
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
                        val share=if(rule.counts())summary.opens.toFloat()/rule.openings
                            else summary.used.toFloat()/(rule.daily*60000)
                        LinearProgressIndicator(progress={share.coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                        Text("Reset ${time(rule.reset)}  ·  ${if(rule.bonusAllowed()) "Reward passes on" else "No bonus access"}",
                            style=type.labelMedium,color=colors.onSurfaceVariant)
                    }
                }
            }
        }
        item("policy") {
            Text("System controls, calls, keyboards, launchers and ProBoo stay available. " +
                "Today’s usage comes from Android. Limit counters begin when a rule is active.",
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

@Composable private fun AppLimit.status(stats: Totals, now: ZonedDateTime): String {
    if (!enabled) return "Focus list only"
    if (mode == Mode.FOCUS) return mode.title
    if (!restrictedDay(now)) return "Off today"
    if (outside(now)) return "Scheduled block"
    if (mode == Mode.SCHEDULE) return "Allowed now"
    if (quota(stats) != null) return "Locked  ·  Resets ${time(reset)}"
    val wait = cooldownLeft(stats, now.ms())
    if (wait > 0) return "Cooling down  ·  ${span(wait)}"
    return mode.title + if (counts()) "  ·  ${openings - stats.opens}/$openings left  ·  ${minutes}m each"
        else "  ·  ${span(daily * 60_000L - stats.used)} left"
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
                    if (custom) OutlinedTextField(r.category, { r = r.copy(category = it.take(32)) },
                        Modifier.fillMaxWidth(), singleLine = true, label = { Text("Category name") })
                    if (essential) {
                        Text("Essential apps stay accessible, including during focus.", color = colors.primary)
                    } else {
                        Toggle("Apply limits", r.enabled) {
                            r = r.copy(enabled = it, focusBlock = if (r.mode == Mode.FOCUS) it else r.focusBlock)
                        }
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
                                Toggle("Set allowed hours", r.window) { r = r.copy(window = it) }
                            }
                            if (r.mode != Mode.FOCUS) {
                                if (r.mode == Mode.SCHEDULE || r.window) {
                                    Text(if (r.mode == Mode.SCHEDULE) "Blocked hours" else "Allowed hours",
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
    OutlinedTextField(if (value < 0) "" else value.toString(), {
        if (it.length <= 4 && it.all(Char::isDigit)) changed(it.toIntOrNull() ?: -1)
    }, Modifier.fillMaxWidth(), label = { Text("$label (${range.first}–${range.last})") },
        singleLine = true, shape = RoundedCornerShape(14.dp), isError = value !in range,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun ClockButton(label: String, minutes: Int, change: (Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(onClick = {
        TimePickerDialog(context, { _, h, m -> change(h * 60 + m) }, minutes / 60, minutes % 60, ToneSettings.use24(context)).show()
    }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, Modifier.weight(1f))
        Text(time(minutes))
    }
}
