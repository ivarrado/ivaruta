@file:Suppress("UNUSED_PARAMETER")
package androidx.core.content.pm
import android.content.Context
import android.content.Intent
import androidx.core.graphics.drawable.IconCompat
/** El atajo de mantener pulsado el icono está en el Info.plist del iPhone. */
class ShortcutInfoCompat { class Builder(c: Context, id: String) { fun setShortLabel(s: CharSequence) = this; fun setIcon(i: IconCompat) = this; fun setIntent(i: Intent) = this; fun build() = ShortcutInfoCompat() } }
object ShortcutManagerCompat { fun pushDynamicShortcut(c: Context, s: ShortcutInfoCompat) = true }
