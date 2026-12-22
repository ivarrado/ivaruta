package com.iparsan.maprog.recording

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Avisos hablados con la voz del móvil. Baja la música un momento mientras habla. Funciona sin conexión. */
class Voz(private val ctx: Context) {
    private var tts: TextToSpeech? = null
    private var lista = false
    private val espera = ArrayDeque<String>()
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val atributos = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(atributos).build()

    fun di(texto: String) {
        val t = tts
        if (t == null) {
            espera += texto
            tts = TextToSpeech(ctx.applicationContext) { ok ->
                if (ok != TextToSpeech.SUCCESS) return@TextToSpeech
                tts?.apply {
                    language = Locale("es", "ES")
                    setAudioAttributes(atributos)
                    setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { audio?.abandonAudioFocusRequest(foco) }
                        @Deprecated("Deprecated in Java") override fun onError(id: String?) { audio?.abandonAudioFocusRequest(foco) }
                    })
                }
                lista = true
                while (espera.isNotEmpty()) habla(espera.removeFirst())
            }
        } else if (lista) habla(texto) else espera += texto
    }

    private fun habla(texto: String) {
        audio?.requestAudioFocus(foco)
        tts?.speak(texto, TextToSpeech.QUEUE_ADD, null, "ivaruta")
    }

    fun cierra() { tts?.shutdown(); tts = null; lista = false; espera.clear() }
}
