package androidx.compose.ui.res
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
@Composable fun painterResource(id: Int): Painter = remember(id) { compat.Recursos.pintor(id) }
@Composable fun stringResource(id: Int): String = compat.Recursos.texto(id)
