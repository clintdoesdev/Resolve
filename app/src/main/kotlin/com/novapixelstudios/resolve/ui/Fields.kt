package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import kotlinx.coroutines.delay

/**
 * A line to type on, in the look of the app.
 *
 * [filter] keeps what is not allowed from ever showing up. [light] can colour the words while they are typed.
 */
@Composable
fun Line(
    text: String, hint: String, modifier: Modifier = Modifier, style: TextStyle = type(17, 450, 1.3f), lines: Int = 1, keyboard: KeyboardType = KeyboardType.Text,
    focus: Boolean = false, label: String = hint, light: OutputTransformation? = null, action: ImeAction = ImeAction.Done, filter: ((String) -> String)? = null, onChange: (String) -> Unit,
) {
    val look = LocalLook.current
    val manager = LocalFocusManager.current
    val first = remember { FocusRequester() }
    val state = rememberTextFieldState(text)
    val change by rememberUpdatedState(onChange)
    var sent by remember { mutableStateOf(text) }
    // Only a text that came from somewhere else, like the microphone, is written into the field.
    LaunchedEffect(text) { if (text != sent) { sent = text; state.setTextAndPlaceCursorAtEnd(text) } }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { typed -> if (typed != sent) { sent = typed; change(typed) } }
    }
    if (focus) LaunchedEffect(Unit) {
        delay(500)
        try { first.requestFocus() } catch (_: IllegalStateException) { /* The page was left in the meantime. */ }
    }
    BasicTextField(
        state, modifier.fillMaxWidth().focusRequester(first).semantics { contentDescription = label },
        inputTransformation = filter?.let { keep -> InputTransformation { val ok = keep(asCharSequence().toString()); if (ok != asCharSequence().toString()) replace(0, length, ok) } },
        textStyle = style.copy(color = look.ink), cursorBrush = SolidColor(look.ember), outputTransformation = light,
        lineLimits = if (lines == 1) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(maxHeightInLines = lines),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, keyboardType = keyboard, imeAction = action),
        onKeyboardAction = { default -> if (action == ImeAction.Done) manager.clearFocus() else default() },
        decorator = { field -> Box { if (state.text.isEmpty()) Txt(hint, style, color = look.ink3); field() } },
    )
}

/** The same line in a box of its own. */
@Composable
fun BoxedLine(
    text: String, hint: String, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text, focus: Boolean = false, label: String = hint,
    filter: ((String) -> String)? = null, onChange: (String) -> Unit,
) = Box(modifier.fillMaxWidth().surface(RoundedCornerShape(24.dp)).heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 16.dp)) {
    Line(text, hint, keyboard = keyboard, focus = focus, label = label, filter = filter, onChange = onChange)
}

@Composable
fun NoteField(text: String, hint: String, onChange: (String) -> Unit) =
    Box(Modifier.fillMaxWidth().surface(RoundedCornerShape(26.dp)).heightIn(min = 96.dp).padding(18.dp)) {
        Line(text, hint, lines = 6, focus = text.isEmpty(), action = ImeAction.Default, onChange = onChange)
    }
