@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused")
package android.speech.tts

import android.content.Context
import android.media.AudioAttributes
import java.util.Locale
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.darwin.NSObject

abstract class UtteranceProgressListener { abstract fun onStart(id: String?); abstract fun onDone(id: String?); abstract fun onError(id: String?) }

/** La voz del iPhone. Funciona sin conexión y con la pantalla apagada. */
class TextToSpeech(c: Context, listo: (Int) -> Unit) {
    var language: Locale = Locale.getDefault()
    private var oye: UtteranceProgressListener? = null
    private val del = object : NSObject(), AVSpeechSynthesizerDelegateProtocol {
        @kotlinx.cinterop.ObjCSignatureOverride override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didFinishSpeechUtterance: AVSpeechUtterance) { if (!synthesizer.speaking) oye?.onDone(null) }
        @kotlinx.cinterop.ObjCSignatureOverride override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didCancelSpeechUtterance: AVSpeechUtterance) { oye?.onDone(null) }
    }
    private val voz = AVSpeechSynthesizer().apply { delegate = del }
    init { compat.luego(0) { listo(SUCCESS) } }
    fun setAudioAttributes(a: AudioAttributes) {}
    fun setOnUtteranceProgressListener(o: UtteranceProgressListener) { oye = o }
    fun speak(t: String, cola: Int, b: android.os.Bundle?, id: String): Int { voz.speakUtterance(AVSpeechUtterance(string = t).apply { voice = AVSpeechSynthesisVoice.voiceWithLanguage(language.toLanguageTag()) }); return SUCCESS }
    fun shutdown() { voz.stopSpeakingAtBoundary(platform.AVFAudio.AVSpeechBoundary.AVSpeechBoundaryImmediate); oye?.onDone(null) }
    companion object { const val SUCCESS = 0; const val QUEUE_ADD = 1 }
}
