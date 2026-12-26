package br.assistente.voz

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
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

    /** Copia a janela com aceleração gráfica: é o que mostra o desfoque. */
    private fun salvar(nome: String, a: android.app.Activity) {
        val d = a.window.decorView
        val b = Bitmap.createBitmap(d.width, d.height, Bitmap.Config.ARGB_8888)
        var r = -1
        android.view.PixelCopy.request(a.window, b, { r = it }, android.os.Handler(android.os.Looper.getMainLooper()))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(android.view.PixelCopy.SUCCESS, r)
        gravar(nome, b)
    }

    private fun salvar(nome: String, v: View) = gravar(nome, Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) })

    private fun gravar(nome: String, b: Bitmap) {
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
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val s = achar(a.window.decorView, ScrollView::class.java)!!
        assertEquals("nada passa da largura da tela", s.width, s.getChildAt(0).width)
        salvar(nome, a)
        s.scrollTo(0, app.dp(330))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        salvar("$nome-rolada", a)
    }

    private fun <T : View> achar(v: View, c: Class<T>): T? =
        if (c.isInstance(v)) c.cast(v) else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { achar(g.getChildAt(it), c) } }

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
        val o = campo<Onda>("onda")
        val meio = IntArray(2).also(o::getLocationInWindow)[1] + o.height / 2
        assertEquals("onda no centro da tela", a.window.decorView.height / 2f, meio.toFloat(), 2f)
        o.ouvir(8f)
        repeat(20) { salvar("voz-ouvindo", a); Thread.sleep(10) }
        o.descansar()
        val m = VozActivity::class.java.getDeclaredMethod("escolher", String::class.java, List::class.java).apply { isAccessible = true }
        m.invoke(a, "Qual deles?", listOf(Contato("Maria Silva", "(11) 99999-0001", "Celular"), Contato("Maria Souza", "(11) 99999-0002", "Trabalho")))
        campo<android.widget.TextView>("ouvido").text = "“ligar para Maria”"
        shadowOf(android.os.Looper.getMainLooper()).idle()
        campo<Onda>("onda").run { animate().cancel(); alpha = 0.25f }
        salvar("voz-escolha", a)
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
