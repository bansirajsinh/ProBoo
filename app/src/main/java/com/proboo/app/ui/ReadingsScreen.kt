package com.proboo.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.ZonedDateTime
import com.proboo.app.ui.WaterChip as FilterChip

@Composable
internal fun currentReading(vm: MainModel): Reading {
    val reading = remember(vm) {
        kotlinx.coroutines.flow.flow {
            while (true) {
                val now = ZonedDateTime.now()
                emit(ReadingShelf.at(now))
                val delay = java.time.Duration.between(now, ReadingShelf.next(now)).toMillis()
                kotlinx.coroutines.delay(delay.coerceIn(1000,60000))
            }
        }
    }
    return reading.collectAsStateWithLifecycle(ReadingShelf.at(ZonedDateTime.now())).value
}

@Composable
internal fun ReadingsScreen(vm: MainModel) {
    val current = currentReading(vm)
    var query by rememberSaveable { mutableStateOf("") }
    var onlyQuotes by rememberSaveable { mutableStateOf(false) }
    val result = remember(current,query,onlyQuotes) {
        ReadingShelf.entries.filter { reading ->
            (!onlyQuotes || reading.excerpt) && listOf(reading.author,reading.book,reading.body)
                .any { it.contains(query.trim(),ignoreCase=true) }
        }.sortedByDescending { it==current }
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=gutter,verticalArrangement=sectionSpacing) {
        item {
            Column(verticalArrangement=controlSpacing) {
                GlassField(query, {query=it.take(120)}, search = true, modifier = Modifier.fillMaxWidth(),
                    label={Text("Find an author, book or phrase")},singleLine=true,
                    leadingIcon={Icon(Icons.Rounded.Search,null)})
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    FilterChip(onlyQuotes,{onlyQuotes=!onlyQuotes},{Text("Quotes only")})
                    Text("${result.size} readings",style=fonts.labelMedium,color=colors.onSurfaceVariant)
                }
                Hint("New at 8 AM and 8 PM. Reflections are ProBoo’s own words.")
            }
        }
        items(result,key={it.body}) { item ->
            Panel {
                if (item==current) Text("Current reading",color=colors.primary,style=fonts.labelMedium)
                Text(item.display,style=fonts.titleMedium)
                Text(item.credit,color=colors.primary,style=fonts.titleSmall)
                Text(item.book,style=fonts.bodySmall,color=colors.onSurfaceVariant)
            }
        }
        if (result.isEmpty()) item { Panel { Hint("No matches. Try a surname or a shorter phrase.") } }
    }
}
