package br.assistente.voz

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LeveTest {
    private fun textos(v: View): List<String> =
        if (v is ViewGroup) (0 until v.childCount).flatMap { textos(v.getChildAt(it)) } else listOfNotNull((v as? TextView)?.text?.toString())

    @Test fun naoPedeNemPrometeNotificacoes() {
        Atualizador.buscar = { throw java.io.IOException("teste") }
        val app = RuntimeEnvironment.getApplication()
        assertFalse(leNotificacoes(app))
        assertEquals("Nenhum lembrete para hoje.", textoResumo(app))
        val t = textos(Robolectric.buildActivity(MainActivity::class.java).setup().get().window.decorView)
        assertTrue(t.any { "Bateria" in it })
        assertFalse(t.any { "Acesso às notificações" in it || "quem mandou" in it })
    }
}
