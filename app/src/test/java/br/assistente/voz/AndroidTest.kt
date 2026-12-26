package br.assistente.voz

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.AlarmClock
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val alarmes get() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms

    private fun aviso(titulo: String, pacote: String = "com.whatsapp", quando: Long = 1L, ajuste: Notification.Builder.() -> Unit = {}): StatusBarNotification {
        val n = Notification.Builder(app, "x").setSmallIcon(R.drawable.ic_mic).setContentTitle(titulo).setContentText("segredo")
            .setCategory(Notification.CATEGORY_MESSAGE).setWhen(quando).apply(ajuste).build()
        return StatusBarNotification(pacote, pacote, 1, titulo, 10001, 0, 0, n, Process.myUserHandle(), System.currentTimeMillis())
    }

    @Test fun nuncaTemComoEnviarMensagens() {
        val ps = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!.toList()
        for (p in listOf("SEND_SMS", "BIND_ACCESSIBILITY_SERVICE")) assertFalse(p, "android.permission.$p" in ps)
        val fontes = File("src/main").walk().filter { it.extension in setOf("kt", "xml") }.toList()
        assertTrue(fontes.size > 10)
        for (f in fontes) for (proibido in listOf("RemoteInput", "SmsManager", "AccessibilityService", "ACTION_SEND", "wa.me", "smsto", "EXTRA_TEXT", "EXTRA_BIG_TEXT", "notification.actions"))
            assertFalse("${f.name} usa $proibido", proibido in f.readText())
        // A internet só aparece no atualizador (só baixa) e na inteligência (só fala com a Anthropic).
        for (f in fontes.filter { it.extension == "kt" }) {
            if (f.name !in setOf("Atualizador.kt", "Inteligencia.kt")) for (rede in listOf("java.net", "HttpURLConnection", "Socket", "WebView", "DownloadManager"))
                assertFalse("${f.name} usa $rede", rede in f.readText())
            if (f.name != "Inteligencia.kt") for (envio in listOf("doOutput", "outputStream", "requestMethod")) assertFalse("${f.name} usa $envio", envio in f.readText())
        }
    }

    @Test fun leSoONome() {
        assertEquals("João", OuvinteNotificacoes.mensagem(aviso("João"), null)?.nome)
        assertEquals("SMS", OuvinteNotificacoes.mensagem(aviso("Ana", "com.sms"), "com.sms")?.app)
        assertNull(OuvinteNotificacoes.mensagem(aviso("João", "com.banco"), null))
        assertNull(OuvinteNotificacoes.mensagem(aviso("WhatsApp"), null))
        assertNull(OuvinteNotificacoes.mensagem(aviso("Backup") { setOngoing(true) }, null))
        assertNull(OuvinteNotificacoes.mensagem(aviso("João") { setGroup("g"); setGroupSummary(true) }, null))
    }

    @Test fun naoContaAvisoRepetido() {
        val s = Robolectric.setupService(OuvinteNotificacoes::class.java)
        s.onNotificationPosted(aviso("João", quando = 1)); s.onNotificationPosted(aviso("João", quando = 1)); s.onNotificationPosted(aviso("João", quando = 2))
        assertEquals(2, Dados(app).mensagensDesde(LocalDateTime.now().minusHours(1)).size)
        assertFalse("segredo" in app.getSharedPreferences("dados", Context.MODE_PRIVATE).all.toString())
    }

    @Test fun reiniciarReagendaLembretesEResumo() {
        Dados(app).novoLembrete("Dentista", LocalDateTime.now().plusDays(1))
        assertEquals(0, alarmes.size)
        ReinicioReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(2, alarmes.size)
        assertTrue(alarmes.any { dataDe(it.triggerAtTime).run { hour == 7 && minute == 0 } })
    }

    @Test fun lembreteEResumoNotificam() {
        val l = Dados(app).novoLembrete("Dentista", LocalDateTime.now())
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        ResumoReceiver().onReceive(app, Intent())
        LembreteReceiver().onReceive(app, Intent().putExtra("id", l.id))
        assertEquals(2, nm.size())
        assertEquals("Ouvir", nm.getNotification(1).actions.single().title)
        assertTrue(Dados(app).lembretes().isEmpty())
    }

    private fun textos(v: View): List<String> =
        if (v is ViewGroup) (0 until v.childCount).flatMap { textos(v.getChildAt(it)) } else listOfNotNull((v as? TextView)?.text?.toString())
    private fun campo(v: View): EditText? =
        if (v is EditText) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { campo(g.getChildAt(it)) } }

    private fun digitar(vararg frases: String): VozActivity {
        shadowOf(app).grantPermissions("android.permission.RECORD_AUDIO")
        val a = Robolectric.buildActivity(VozActivity::class.java, VozActivity.intentOuvir(app)).setup().get()
        for (f in frases) campo(a.window.decorView)!!.apply { setText(f); onEditorAction(EditorInfo.IME_ACTION_GO) }
        return a
    }

    @Test fun telaCriaLembreteMesmoPerguntandoAHora() {
        digitar("me lembre de pagar a luz", "amanhã às 9 da manhã")
        val l = Dados(app).lembretes().single()
        assertEquals("Pagar a luz", l.texto)
        assertEquals(LocalDateTime.now().toLocalDate().plusDays(1).atTime(9, 0), l.quando)
        assertEquals(1, alarmes.size)
    }

    @Test fun telaPedeAlarmeAoRelogio() {
        digitar("alarme às 6 e meia")
        val i = shadowOf(app).nextStartedActivity
        assertEquals(AlarmClock.ACTION_SET_ALARM, i.action)
        assertEquals(6 to 30, i.getIntExtra(AlarmClock.EXTRA_HOUR, -1) to i.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
    }

    @Test fun telaRecusaEnviarMensagem() {
        val a = digitar("mande mensagem para o João")
        assertTrue(textos(a.window.decorView).any { "nunca envio" in it })
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun inteligenciaSoFalaComAAnthropicENaoTemComoEnviarMensagem() {
        val fonte = File("src/main/java/br/assistente/voz/Inteligencia.kt").readText()
        assertEquals(listOf("https://api.anthropic.com"), Regex("https://[a-z][^\"/]*").findAll(fonte).map { it.value }.distinct().toList())
        val (pedidos, _) = conversar(resposta("end_turn", """{"type":"text","text":"Oi"}"""))
        val nomes = pedidos[0].getJSONArray("tools").let { t -> (0 until t.length()).map { t.getJSONObject(it).getString("name") } }
        assertEquals(listOf("web_search", "web_fetch", "criar_lembrete", "listar_lembretes", "apagar_lembrete", "criar_alarme", "ligar"), nomes)
    }

    private fun resposta(parada: String, vararg blocos: String) = """{"stop_reason":"$parada","content":[${blocos.joinToString(",")}],"usage":{"input_tokens":1000,"output_tokens":100}}"""

    private fun conversar(vararg respostas: String, acoes: Acoes = object : Acoes { override fun executar(nome: String, dados: org.json.JSONObject) = "feito" }): Pair<List<org.json.JSONObject>, String> {
        val pedidos = mutableListOf<org.json.JSONObject>()
        Inteligencia.rede = { _, _, corpo -> pedidos += org.json.JSONObject(corpo!!); 200 to respostas[pedidos.size - 1] }
        return pedidos to Inteligencia("k", acoes, false) {}.perguntar("oi", java.time.ZonedDateTime.now())
    }

    @Test fun inteligenciaUsaAcoesEContinuaPesquisaPausada() {
        val busca = """{"type":"server_tool_use","id":"s1","name":"web_search","input":{"query":"tempo"}}"""
        val uso = """{"type":"tool_use","id":"t1","name":"listar_lembretes","input":{}}"""
        val quebrada = object : Acoes { override fun executar(nome: String, dados: org.json.JSONObject): String = throw IllegalStateException("falhou") }
        val (p, final) = conversar(resposta("pause_turn", busca), resposta("tool_use", uso),
            resposta("end_turn", """{"type":"text","text":"Vou ver."}""", busca, """{"type":"text","text":"Vai **chover**, "}""", """{"type":"text","text":"diz o [Inmet](https://x.br)."}"""), acoes = quebrada)
        assertEquals("Vai chover, diz o Inmet.", final)
        val ultimo = p[2].getJSONArray("messages")
        assertEquals(listOf("user", "assistant", "assistant", "user"), (0 until ultimo.length()).map { ultimo.getJSONObject(it).getString("role") })
        val r = ultimo.getJSONObject(3).getJSONArray("content").getJSONObject(0)
        assertEquals("t1", r.getString("tool_use_id")); assertTrue(r.getBoolean("is_error"))
    }

    @Test fun falhaNaoEstragaAConversa() {
        val ia = Inteligencia("k", object : Acoes { override fun executar(nome: String, dados: org.json.JSONObject) = "" }, false) {}
        Inteligencia.rede = { _, _, _ -> 401 to "{}" }
        val e = assertThrows(Inteligencia.Falha::class.java) { ia.perguntar("a", java.time.ZonedDateTime.now()) }
        assertTrue("chave" in e.aviso)
        var n = 0
        Inteligencia.rede = { _, _, c -> n = org.json.JSONObject(c!!).getJSONArray("messages").length(); 200 to resposta("end_turn", """{"type":"text","text":"ok"}""") }
        ia.perguntar("b", java.time.ZonedDateTime.now())
        assertEquals(1, n)
        assertEquals(0.006, Inteligencia.custo(org.json.JSONObject("""{"input_tokens":1000,"output_tokens":100}""")), 1e-9)
    }

    @Test fun telaExecutaAcoesDaInteligencia() {
        val a = digitar()
        val quando = LocalDateTime.now().plusDays(2).withSecond(0).withNano(0)
        val acoes = VozActivity::class.java.getDeclaredField("acoes").run { isAccessible = true; get(a) as Acoes }
        acoes.executar("criar_lembrete", org.json.JSONObject().put("texto", "Levar guarda-chuva").put("quando", quando.toString().take(16)))
        assertEquals(quando, Dados(app).lembretes().single().quando)
        assertThrows(IllegalArgumentException::class.java) { acoes.executar("criar_lembrete", org.json.JSONObject().put("texto", "x").put("quando", "2020-01-01T09:00")) }
        assertThrows(IllegalArgumentException::class.java) { acoes.executar("enviar_whatsapp", org.json.JSONObject()) }
    }

    private fun publicacao(tag: String, origem: String = "https://github.com/gadelhapedro363-lang/assistente-por-voz-android/releases/download") =
        """{"tag_name":"$tag","body":"Listas de compras","assets":[
            {"name":"MeuAssistente.apk","browser_download_url":"$origem/$tag/MeuAssistente.apk"},
            {"name":"MeuAssistente-leve.apk","browser_download_url":"$origem/$tag/MeuAssistente-leve.apk"}]}"""

    @Test fun escolheAVersaoCerta() {
        assertTrue(Atualizador.ler(publicacao("v10"), 9, completo = false)!!.link.endsWith("/v10/MeuAssistente-leve.apk"))
        assertTrue(Atualizador.ler(publicacao("v10"), 9, completo = true)!!.link.endsWith("/v10/MeuAssistente.apk"))
        assertNull(Atualizador.ler(publicacao("v10"), 10, completo = false))
        assertNull(Atualizador.ler(publicacao("v10", "https://outro.site"), 9, completo = false))
    }

    private fun abrirPrincipal(resposta: () -> String): android.app.AlertDialog? {
        Atualizador.buscar = resposta
        org.robolectric.shadows.ShadowAlertDialog.reset()
        Robolectric.buildActivity(MainActivity::class.java).setup()
        for (i in 1..50) { Thread.sleep(10); shadowOf(android.os.Looper.getMainLooper()).idle() }
        return org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
    }

    @Test fun aoAbrirPedeParaAtualizar() {
        val d = abrirPrincipal { publicacao("v999999") }!!
        assertEquals("Listas de compras", shadowOf(d).message.toString())
        // Sem a permissão de instalar, leva a pessoa até ela.
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, shadowOf(app).nextStartedActivity.action)
    }

    @Test fun semInternetOuSemNovidadeNaoPergunta() {
        assertNull(abrirPrincipal { throw java.io.IOException("sem rede") })
        assertNull(abrirPrincipal { publicacao("v0") })
    }

    @org.junit.Before fun semRede() { Atualizador.buscar = { throw java.io.IOException("teste") } }

    @Test fun telaPrincipalEWidgetAbrem() {
        Dados(app).novoLembrete("Dentista", LocalDateTime.now().plusDays(1))
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertTrue(textos(a.window.decorView).any { "Dentista" in it })
        val w = shadowOf(AppWidgetManager.getInstance(app))
        val v = w.getViewFor(w.createWidget(WidgetMicrofone::class.java, R.layout.widget))
        v.findViewById<View>(R.id.widget_raiz).performClick()
        assertEquals(VozActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
    }
}
