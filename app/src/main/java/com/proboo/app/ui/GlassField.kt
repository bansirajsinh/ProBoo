package com.proboo.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/** A single rim carries focus and validation so fields never draw an inner box. */
@Composable
internal fun GlassField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false, minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    shape: Shape = RoundedCornerShape(20.dp), textStyle: TextStyle = fonts.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, isError: Boolean = false,
    search: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val manager = LocalFocusManager.current
    val edge by animateColorAsState(when {
        isError -> colors.error
        focused -> colors.primary.copy(alpha=.85f)
        else -> Color(0x556D98CE)
    })
    val outline = if (search) RoundedCornerShape(30.dp) else shape
    val fill = remember { Brush.linearGradient(listOf(Color(0x78486186),Color(0x78101F40),Color(0x691E305C))) }
    val clear = Color.Transparent
    val prefix: (@Composable () -> Unit)? = if (!search) null else ({
        Icon(Icons.Rounded.Search,null,tint=if (focused) colors.primary else colors.onSurfaceVariant)
    })
    val suffix: (@Composable () -> Unit)? = if (!search || value.isEmpty()) null else ({
        IconButton({onValueChange(""); manager.clearFocus()}) { Icon(Icons.Rounded.Close,"Clear search") }
    })
    TextField(value, onValueChange,
        modifier=modifier.clip(outline).background(fill).waterReflection().border(1.dp,edge,outline),
        textStyle=textStyle, label=label, placeholder=placeholder, isError=isError,
        leadingIcon=leadingIcon ?: prefix, trailingIcon=trailingIcon ?: suffix,
        singleLine=singleLine, minLines=minLines, maxLines=maxLines, shape=outline,
        interactionSource=interaction,
        keyboardOptions=if (search) keyboardOptions.copy(imeAction=ImeAction.Search) else keyboardOptions,
        keyboardActions=KeyboardActions(onSearch={manager.clearFocus()}),
        colors=TextFieldDefaults.colors(
            focusedContainerColor=clear,unfocusedContainerColor=clear,errorContainerColor=clear,
            disabledContainerColor=clear,focusedIndicatorColor=clear,unfocusedIndicatorColor=clear,
            errorIndicatorColor=clear,disabledIndicatorColor=clear,focusedLabelColor=colors.primary,
            focusedTextColor=colors.onSurface,unfocusedTextColor=colors.onSurface,cursorColor=colors.primary
        )
    )
}
