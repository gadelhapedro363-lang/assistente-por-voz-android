package br.assistente.voz

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Fala em português pelo sintetizador do celular. Se não houver voz, segue em silêncio. */
class Voz(ctx: Context, private val uso: Int = AudioAttributes.USAGE_ASSISTANT) {
    private enum class Estado { INICIANDO, PRONTO, FALHOU }
    private val ui = Handler(Looper.getMainLooper())
    private var estado = Estado.INICIANDO
    private var n = 0
    private val fila = mutableListOf<Pair<String, () -> Unit>>()
    private val aoTerminar = mutableMapOf<String, () -> Unit>()
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext) { s -> ui.post { iniciou(s) } }

    private fun iniciou(s: Int) {
        estado = if (s == TextToSpeech.SUCCESS && tts.setLanguage(Locale("pt", "BR")) >= 0) Estado.PRONTO else Estado.FALHOU
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(uso).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = fim(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = fim(id)
            override fun onStop(id: String?, interrupted: Boolean) { ui.post { aoTerminar.remove(id) } }
        })
        fila.toList().also { fila.clear() }.forEach { (t, f) -> falar(t, f) }
    }

    fun falar(texto: String, depois: () -> Unit = {}) {
        when (estado) {
            Estado.INICIANDO -> fila += texto to depois
            Estado.FALHOU -> depois()
            Estado.PRONTO -> {
                val id = "f${n++}"
                aoTerminar[id] = depois
                if (tts.speak(texto, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) fim(id)
            }
        }
    }

    private fun fim(id: String?) { ui.post { aoTerminar.remove(id)?.invoke() } }

    fun calar() { fila.clear(); aoTerminar.clear(); if (estado == Estado.PRONTO) tts.stop() }

    fun fechar() { calar(); tts.shutdown() }
}
