package br.assistente.voz

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import android.widget.LinearLayout
import android.widget.ScrollView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime

/** Desenha as telas de verdade. Com a variável CAPTURAS, salva as imagens nessa pasta. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w406dp-h880dp-port-480dpi")
class CapturasTest {
    private val app = RuntimeEnvironment.getApplication()

    @org.junit.Before fun semRede() { Atualizador.buscar = { throw java.io.IOException("teste") } }

    private fun salvar(nome: String, v: View, altura: Int = v.height) {
        val b = Bitmap.createBitmap(v.width, altura, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val pasta = System.getenv("CAPTURAS") ?: return
        File(pasta, "$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun principal(nome: String, cheia: Boolean) {
        shadowOf(app).grantPermissions(*(if (cheia) arrayOf("android.permission.RECORD_AUDIO", "android.permission.READ_CONTACTS",
            "android.permission.CALL_PHONE", "android.permission.POST_NOTIFICATIONS") else arrayOf()))
        if (cheia) {
            val hoje = LocalDateTime.now().toLocalDate()
            Dados(app).novoLembrete("Pagar a luz", hoje.plusDays(1).atTime(9, 0))
            Dados(app).novoLembrete("Dentista", hoje.plusDays(1).atTime(15, 30))
            Dados(app).novoLembrete("Buscar os documentos da reunião no escritório", hoje.plusDays(4).atTime(14, 0))
        }
        val d = Robolectric.buildActivity(MainActivity::class.java).setup().get().window.decorView
        val s = generateSequence(listOf(d)) { l -> l.flatMap { v -> (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).map(g::getChildAt) }.orEmpty() }.ifEmpty { null } }
            .flatten().filterIsInstance<ScrollView>().first()
        val conteudo = s.getChildAt(0) as LinearLayout
        assertEquals("nada passa da largura da tela", d.width, conteudo.width)
        conteudo.setBackgroundColor(app.getColor(R.color.fundo))
        salvar(nome, conteudo)
    }

    @Test fun principalClara() = principal("principal-clara", true)
    @Test @Config(qualifiers = "+night") fun principalEscura() = principal("principal-escura", true)
    @Test fun primeiraVez() = principal("primeira-vez", false)
    @Test @Config(qualifiers = "w320dp-h640dp", fontScale = 1.5f) fun letraGrande() = principal("letra-grande", true)

    @Test fun janelaDeVoz() {
        shadowOf(app).grantPermissions("android.permission.RECORD_AUDIO")
        val a = Robolectric.buildActivity(VozActivity::class.java, VozActivity.intentOuvir(app)).setup().get()
        fun <T> campo(n: String): T { @Suppress("UNCHECKED_CAST") return VozActivity::class.java.getDeclaredField(n).run { isAccessible = true; get(a) as T } }
        campo<android.widget.TextView>("status").text = "Pode falar…"
        campo<android.widget.TextView>("ouvido").text = "me lembre de pagar a luz"
        shadowOf(android.os.Looper.getMainLooper()).idle()
        salvar("voz-ouvindo", a.window.decorView)
        val m = VozActivity::class.java.getDeclaredMethod("escolher", String::class.java, List::class.java).apply { isAccessible = true }
        m.invoke(a, "Qual deles?", listOf(Contato("Maria Silva", "(11) 99999-0001", "Celular"), Contato("Maria Souza", "(11) 99999-0002", "Trabalho")))
        campo<android.widget.TextView>("ouvido").text = "“ligar para Maria”"
        shadowOf(android.os.Looper.getMainLooper()).idle()
        salvar("voz-escolha", a.window.decorView)
    }

    @Test fun widgets() {
        for ((nome, l, w, h) in listOf(Q("widget-pequeno", R.layout.widget, 72, 72), Q("widget-largo", R.layout.widget_largo, 320, 72))) {
            val v = LayoutInflater.from(app).inflate(l, null)
            v.measure(makeMeasureSpec(app.dp(w), EXACTLY), makeMeasureSpec(app.dp(h), EXACTLY))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            salvar(nome, v)
        }
    }
    private data class Q(val nome: String, val layout: Int, val w: Int, val h: Int)
}
