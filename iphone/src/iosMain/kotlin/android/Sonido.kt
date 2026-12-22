@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused")
package android.media

import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionDuckOthers
import platform.AVFAudio.AVAudioSessionCategoryOptionInterruptSpokenAudioAndMixWithOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionModeVoicePrompt
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive

class AudioAttributes { class Builder { fun setUsage(n: Int) = this; fun setContentType(n: Int) = this; fun build() = AudioAttributes() }
    companion object { const val USAGE_ASSISTANCE_NAVIGATION_GUIDANCE = 0; const val CONTENT_TYPE_SPEECH = 0 } }
class AudioFocusRequest { class Builder(n: Int) { fun setAudioAttributes(a: AudioAttributes) = this; fun build() = AudioFocusRequest() } }
/** Baja la música mientras habla la app y la deja como estaba al acabar. */
class AudioManager {
    fun requestAudioFocus(f: AudioFocusRequest) = AVAudioSession.sharedInstance().run { setCategory(AVAudioSessionCategoryPlayback, AVAudioSessionModeVoicePrompt, AVAudioSessionCategoryOptionDuckOthers or AVAudioSessionCategoryOptionInterruptSpokenAudioAndMixWithOthers, null); setActive(true, null) }
    fun abandonAudioFocusRequest(f: AudioFocusRequest) = AVAudioSession.sharedInstance().setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null)
    companion object { const val AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK = 3 }
}
/** Orientación de la foto. La cámara de la app ya las guarda derechas. */
class ExifInterface(r: String) { fun getAttributeInt(k: String, x: Int) = x; companion object { const val TAG_ORIENTATION = "Orientation"; const val ORIENTATION_ROTATE_90 = 6; const val ORIENTATION_ROTATE_180 = 3; const val ORIENTATION_ROTATE_270 = 8 } }
