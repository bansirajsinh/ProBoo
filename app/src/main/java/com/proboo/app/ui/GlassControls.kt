package com.proboo.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp

private val lightEdge = Brush.linearGradient(listOf(Color(0x79DBFCFF),Color(0x195393BB),Color(0x5683D9FA)))
private val lightSurface = Brush.linearGradient(listOf(Color(0x404A7399),Color(0x360B1833),Color(0x31507C99)))
private val softSurface = Brush.linearGradient(listOf(Color(0x21599FB4),Color(0x07112246),Color(0x1F6A75BB)))
private val water = Brush.linearGradient(listOf(Color(0xFFC0FFEF),Color(0xFF6EE8C9),Color(0xFF7ECDEE)))

internal fun Modifier.lens(shape: Shape = CircleShape, active: Boolean = false, subtle: Boolean = false) =
    clip(shape).background(when {active -> water; subtle -> softSurface; else -> lightSurface})
        .waterReflection().border(1.dp,if (subtle) Brush.linearGradient(listOf(Color(0x3299EBFF),Color(0x0F7EC3F8))) else lightEdge,shape)

@Composable
internal fun WaterButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) {
    Button(onClick, modifier.lens(active=enabled), enabled, contentPadding=contentPadding,
        colors=ButtonDefaults.buttonColors(containerColor=Color.Transparent),content=content)
}

@Composable
internal fun WaterOutline(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) {
    OutlinedButton(onClick, modifier.lens(), enabled, border=null, contentPadding=contentPadding,content=content)
}

@Composable
internal fun WaterText(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding, content: @Composable RowScope.() -> Unit) {
    TextButton(onClick, modifier.padding(horizontal=2.dp, vertical=3.dp).lens(subtle=true), enabled, contentPadding=contentPadding,content=content)
}

@Composable
internal fun WaterIcon(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    // Leave the Material touch target intact. Inset only the visible glass.
    IconButton(onClick, modifier, enabled) {
        Box(Modifier.size(40.dp).lens(subtle=true), contentAlignment=androidx.compose.ui.Alignment.Center) { content() }
    }
}

@Composable
internal fun WaterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = CircleShape) {
    FilterChip(selected, onClick, label, modifier.padding(vertical=2.dp).lens(shape,active=selected && enabled), enabled,
        shape=shape, border=null, colors=FilterChipDefaults.filterChipColors(
            containerColor=Color.Transparent,selectedContainerColor=Color.Transparent,
            selectedLabelColor=colors.onPrimary,labelColor=colors.onSurfaceVariant))
}

@Composable
internal fun WaterDialog(onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier, dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null, text: (@Composable () -> Unit)? = null) {
    AlertDialog(onDismissRequest, confirmButton, modifier.clip(RoundedCornerShape(28.dp)).aurora().glass(),
        dismissButton=dismissButton, title=title, text=text, containerColor=Color.Transparent,
        titleContentColor=colors.onSurface, textContentColor=colors.onSurfaceVariant)
}
