package uz.mros.stone

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Shisha kalit. [night]: kunduz/tun (sariq/binafsha). [onChange] null bo'lsa bosishni qator o'zi oladi. */
@Composable
fun ShishaKalit(checked: Boolean, dark: Boolean, modifier: Modifier = Modifier, night: Boolean = false, label: String? = null, onChange: ((Boolean) -> Unit)?) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val p = animateFloatAsState(if (checked) 1f else 0f, spring(.66f, 340f), label = "kalit")
    val press = animateFloatAsState(if (pressed) 1f else 0f, spring(.6f, 500f), label = "bosish")
    val art = remember { KalitChizma() }
    var m = modifier.size(62.dp, 30.dp)
    if (onChange != null) m = m.toggleable(checked, src, indication = null, role = Role.Switch, onValueChange = onChange)
    if (label != null) m = m.semantics { contentDescription = label }
    Canvas(m) { drawIntoCanvas { art.draw(it.nativeCanvas, 0f, 0f, size.width, size.height, p.value, dark, night, press.value) } }
}
