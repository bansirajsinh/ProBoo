package com.proboo.app.focus

import com.proboo.app.ui.WaterButton as Button
import com.proboo.app.ui.WaterOutline as OutlinedButton
import com.proboo.app.ui.WaterText as TextButton
import com.proboo.app.ui.WaterIcon as IconButton
import com.proboo.app.ui.WaterDialog as AlertDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.limits.LimitRepository

@Composable
fun RewardSettings(repo: FocusRepository) {
    val policy by repo.policy.collectAsStateWithLifecycle(RewardPolicy())
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text("Reward settings")
    }
    if (!open) return
    val runAction = rememberAction(repo)
    var block by rememberSaveable { mutableStateOf(policy.blockMinutes.toString()) }
    var rate by rememberSaveable { mutableStateOf(policy.awardMinutes.toString()) }
    var cap by rememberSaveable { mutableStateOf(policy.dailyCap.toString()) }
    val valid = (block.toIntOrNull() ?: 0) in 1..480 &&
        (rate.toIntOrNull() ?: 0) in 1..120 && (cap.toIntOrNull() ?: 0) in 5..240
    val problem by repo.warnings.collectAsStateWithLifecycle()
    AlertDialog(onDismissRequest = { open = false },
        title = { Text("Reward settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = gap) {
                Hint("Earn minutes for whole blocks of intentional app use after you confirm the outcome. The rate is fixed at the start of each session.")
                NumberField("Work minutes (1–480)", block) { block = it }
                NumberField("Earned minutes (1–120)", rate) { rate = it }
                NumberField("Daily maximum (5–240)", cap) { cap = it }
                Hint("Passes cost 5 minutes. Unspent minutes and pending passes expire at local midnight.")
                problem?.let { WarmNotice(it) { repo.warnings.value = null } }
            }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = valid, onClick = {
                val next = RewardPolicy(blockMinutes = block.toInt(), awardMinutes = rate.toInt(), dailyCap = cap.toInt())
                runAction { repo.savePolicy(next); open = false }
            }) { Text("Save") }
        })
}

@Composable
internal fun Wallet(
    repo: FocusRepository, limits: LimitRepository, active: Boolean, permissions: () -> Unit, close: () -> Unit
) {
    val balance by repo.balance.collectAsStateWithLifecycle(0)
    val entries by repo.transactions.collectAsStateWithLifecycle(emptyList())
    val policy by repo.policy.collectAsStateWithLifecycle(RewardPolicy())
    val warning by repo.warnings.collectAsStateWithLifecycle()
    val apps by limits.apps.collectAsStateWithLifecycle()
    val eligible by limits.passEligible.collectAsStateWithLifecycle(emptySet())
    val pending by repo.pending.collectAsStateWithLifecycle(emptySet())
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val runAction = rememberAction(repo)
    val today = System.currentTimeMillis().dayKey()
    val lifetime = entries.sumOf { it.minutes.coerceAtLeast(0) }
    val spent = entries.sumOf { -it.minutes.coerceAtMost(0) }
    val earned = entries.sumOf { if (it.day == today) it.minutes.coerceAtLeast(0) else 0 }
    val options = apps.filter { it.pkg in eligible || it.pkg in pending }
    apps.firstOrNull { it.pkg == selection }?.let { app ->
        AlertDialog(onDismissRequest = { selection = null },
            title = { Text("Spend 5 minutes?") },
            text = { Text("Your next blocked opening of ${app.label} gets one 5-minute session. Leaving early ends the pass. This spend cannot be reversed.") },
            confirmButton = {
                Button(onClick = {
                    selection = null
                    runAction {
                        if (!repo.spend(app.pkg, app.label, limits.passEligible)) {
                            repo.warnings.value = "Pass unavailable. Check your balance and today's limits."
                        }
                    }
                }) { Text("Use 5 min") }
            }, dismissButton = { TextButton(onClick = { selection = null }) { Text("Cancel") } })
    }
    LazyColumn(page, contentPadding = pad, verticalArrangement = gap) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to focus") }
                Text("ProBoo Rewards", style = MaterialTheme.typography.titleLarge)
            }
        }
        warning?.let { item { WarmNotice(it) { repo.warnings.value = null } } }
        item {
            SurfaceSection {
                Hint("Available until midnight")
                Text("$balance min", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
                LinearProgressIndicator(progress = { (earned.toFloat() / policy.dailyCap).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth())
                Text("$earned of ${policy.dailyCap} min earned today")
                Hint("All time · $lifetime min earned · $spent min spent · ${(lifetime - spent - balance).coerceAtLeast(0)} min expired")
                HorizontalDivider()
                Text("Earn ${policy.awardMinutes} min for every ${policy.blockMinutes} min of work.",
                    style = MaterialTheme.typography.titleMedium)
                Hint("Start a work timer with one selected app and an objective. When the timer ends, confirm what you finished.")
                RewardSettings(repo)
            }
        }
        item {
            Text("5-minute passes", style = MaterialTheme.typography.titleLarge)
            if (!active) {
                Action(Icons.Outlined.VisibilityOff, "Enable monitoring", "Required for bonus sessions", permissions)
            } else if (options.isEmpty()) {
                Hint("Apps appear after you use their daily quota. Allow rewards and turn off strict mode for an eligible app in App Limits.")
            } else if (balance < 5) {
                Hint("Earn at least 5 minutes to spend a new pass.")
            }
        }
        if (active) items(options, key = { it.pkg }) { app ->
            SurfaceSection {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                    Column(Modifier.weight(1f)) {
                        Text(app.label)
                        Hint(if (app.pkg in pending) "Pass ready until midnight" else "Daily quota used")
                    }
                    if (app.pkg in pending) {
                        Button(onClick = {
                            val launch = context.packageManager.getLaunchIntentForPackage(app.pkg)
                            if (launch == null || runCatching { context.startActivity(launch) }.isFailure)
                                repo.warnings.value = "Can't open this app. Check that it is still installed."
                        }) { Text("Open") }
                    } else {
                        Button(enabled = balance >= 5, onClick = { selection = app.pkg }) { Text("Use 5 min") }
                    }
                }
            }
        }
        item {
            Text("Transactions", style = MaterialTheme.typography.titleLarge)
            if (entries.isEmpty()) Hint("Each credit and pass purchase will appear here.")
        }
        items(entries, key = { it.id }) { entry ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = gap) {
                Column(Modifier.weight(1f)) {
                    Text(entry.source)
                    Hint(timestamp(entry.at))
                }
                Text((if (entry.minutes > 0) "+" else "") + "${entry.minutes}m",
                    color = if (entry.minutes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
