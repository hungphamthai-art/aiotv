package vn.aio.core.designsystem

import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * Remote-friendly text field. Moving onto it only highlights it; the TV keyboard opens when the
 * viewer presses OK (it used to pop up on every pass of the D-pad). Done / Back closes it.
 */
@Composable
fun TvTextField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    onDone: () -> Unit = {},
) {
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    val shell = remember { androidx.compose.ui.focus.FocusRequester() }
    val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.runtime.LaunchedEffect(editing) {
        if (editing) { runCatching { field.requestFocus() }; kb?.show() }
    }
    val light = focused || editing
    androidx.tv.material3.Surface(
        onClick = { editing = true },
        modifier = modifier.fillMaxWidth().height(50.dp).focusRequester(shell)
            .onFocusChanged { focused = it.isFocused || it.hasFocus },
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = C.Surface2, focusedContainerColor = Color.White, pressedContainerColor = Color.White,
        ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Box(Modifier.fillMaxSize().border(1.dp, if (light) Color.Transparent else Color(0x22FFFFFF), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 13.dp)) {
            if (value.isEmpty() && !editing) Text(placeholder + if (focused) "   (bấm OK để nhập)" else "", style = MaterialTheme.typography.titleMedium, color = if (light) Color(0xFF555555) else C.Text3)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = if (light) Color.Black else C.Text),
                cursorBrush = SolidColor(C.Accent),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { kb?.hide(); editing = false; runCatching { shell.requestFocus() }; onDone() }),
                // Not focusable while not editing: the D-pad stops on the shell, not inside the editor.
                modifier = Modifier.fillMaxWidth().focusRequester(field)
                    .focusProperties { canFocus = editing }
                    .onFocusChanged { if (!it.isFocused && editing) editing = false },
            )
        }
    }
}
