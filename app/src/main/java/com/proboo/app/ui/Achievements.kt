package com.proboo.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.domain.streaks

@Composable
internal fun Achievements(vm: MainModel) {
    val state by vm.facts.collectAsStateWithLifecycle()
    val facts = state ?: return
    val today by vm.today.collectAsStateWithLifecycle()
    val routine = rememberRoutine(vm)
    val rows = remember(facts, today, routine.checks) {
        listOf(
            Triple("Finish 10 tasks", facts.tasks.count { it.completed != null }.toLong(), 10L),
            Triple("Focus for an hour", facts.work.sumOf { it.elapsed } / 60000L, 60L),
            Triple("Check in on 7 habit days", routine.checks.map { it.day }.distinct().size.toLong(), 7L),
            Triple("Complete a 7-day streak", streaks(facts.activity, today).second.toLong(), 7L)
        )
    }
    Panel {
        Heading("Badges  ·  ${rows.count { it.second >= it.third }} of ${rows.size}")
        Hint("Based on your saved history. Each day you finish a task or focus session counts toward your streak.")
        rows.forEach { (label, value, goal) ->
            val earned = value >= goal
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Symbol(if (earned) Icons.Rounded.EmojiEvents else Icons.Rounded.Flag)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(label, style = fonts.titleSmall)
                    LinearProgressIndicator(progress = { (value.toFloat() / goal).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(), color = if (earned) colors.primary else colors.secondary)
                }
                Text(if (earned) "Earned" else "$value/$goal", style = fonts.labelMedium, color = colors.primary)
            }
        }
    }
}
