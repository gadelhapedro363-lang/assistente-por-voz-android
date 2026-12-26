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
        // A internet só aparece no atualizador (só baixa) e na inteligência (só fala com a Anthropic) e no correio (só lê o Gmail).
        for (f in fontes.filter { it.extension == "kt" }) {
            if (f.name !in setOf("Atualizador.kt", "Inteligencia.kt", "Correio.kt")) for (rede in listOf("java.net", "HttpURLConnection", "Socket", "WebView", "DownloadManager"))
                assertFalse("${f.name} usa $rede", rede in f.readText())
            if (f.name !in setOf("Inteligencia.kt", "Correio.kt")) for (envio in listOf("doOutput", "outputStream", "requestMethod")) assertFalse("${f.name} usa $envio", envio in f.readText())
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

    private val cabecalhos = listOf(
        7L to "From: =?UTF-8?B?Sm/Do28=?= Silva <joao@x.br>\r\nSubject: =?utf-8?Q?Reuni=C3=A3o_de?=\r\n =?utf-8?Q?_amanh=C3?= =?utf-8?Q?=A3?=\r\n\r\n",
        9L to "From: loja@y.br\r\nSubject: Pedido {12}\r\n\r\n")

    /** Servidor IMAP de mentira; devolve o que foi lido e os comandos recebidos. */
    private fun gmail(aceita: Boolean = true): MutableList<String> {
        val pedidos = mutableListOf<String>()
        Correio.conectar = {
            val respostas = java.io.PipedOutputStream()
            val entrada = java.io.PipedInputStream(respostas, 64 * 1024)
            respostas.write("* OK Gimap ready\r\n".toByteArray())
            val saida = object : java.io.ByteArrayOutputStream() {
                override fun flush() {
                    val l = toString().trim(); reset()
                    val (marca, c) = l.split(" ", limit = 2)
                    pedidos += c
                    respostas.write(when {
                        c.startsWith("LOGIN") && !aceita -> "$marca NO [AUTHENTICATIONFAILED] Invalid credentials\r\n"
                        c.startsWith("UID SEARCH") -> "* SEARCH 7 9\r\n$marca OK\r\n"
                        c.startsWith("UID FETCH") -> cabecalhos.joinToString("") { (u, h) -> "* 1 FETCH (UID $u BODY[HEADER.FIELDS (FROM SUBJECT)] {${h.toByteArray().size}}\r\n$h)\r\n" } + "$marca OK\r\n"
                        else -> "* 2 EXISTS\r\n$marca OK\r\n"
                    }.toByteArray()); respostas.flush()
                }
            }
            Correio.Conexao(entrada, saida) {}
        }
        return pedidos
    }

    @Test fun correioSoLeRemetenteEAssunto() {
        val pedidos = gmail()
        val c = Correio.ler("eu@gmail.com", "abcdefghijklmnop")
        assertEquals(Caixa(2, listOf(Email("loja@y.br", "Pedido {12}"), Email("João Silva", "Reunião de amanhã"))), c)
        assertEquals("Você tem 2 e-mails não lidos: de loja@y.br, sobre Pedido {12}; de João Silva, sobre Reunião de amanhã.", Textos.emails(c))
        assertEquals(listOf("LOGIN", "EXAMINE", "UID SEARCH", "UID FETCH", "LOGOUT"), pedidos.map { p -> p.split(" ").let { if (it[0] == "UID") "UID ${it[1]}" else it[0] } })
        assertTrue(pedidos.single { "FETCH" in it }.endsWith("(UID BODY.PEEK[HEADER.FIELDS (FROM SUBJECT)])"))
        val fonte = File("src/main/java/br/assistente/voz/Correio.kt").readText()
        for (p in listOf("STORE", "APPEND", "EXPUNGE", "SELECT", "COPY", "MOVE", "DELETE", "smtp", "SMTP", "BODY[")) assertFalse(p, p in fonte)
        assertEquals(1, Regex("[a-z]+\\.gmail\\.com").findAll(fonte).count())
    }

    @Test fun correioRecusado() {
        gmail(aceita = false)
        val e = assertThrows(Correio.Falha::class.java) { Correio.ler("eu@gmail.com", "abcdefghijklmnop") }
        assertTrue("não aceitou" in e.aviso)
        Correio.conectar = { throw java.net.UnknownHostException() }
        assertTrue("internet" in assertThrows(Correio.Falha::class.java) { Correio.ler("eu@gmail.com", "abcdefghijklmnop") }.aviso)
        assertEquals("abcdefghijklmnop", Correio.limparSenha("abcd efgh ijkl mnop"))
        assertNull(Correio.limparSenha("MinhaSenha123"))
        assertFalse(Correio.enderecoValido("eu\" x@gmail.com"))
    }

    @Test fun semGmailLigadoExplicaComoLigar() {
        val a = digitar("tenho e-mail novo?")
        assertTrue(textos(a.window.decorView).any { "Ligar o Gmail" in it })
    }

    /** Agenda do celular de mentira. */
    class AgendaFalsa : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun getType(u: android.net.Uri) = null
        override fun delete(u: android.net.Uri, s: String?, a: Array<String>?): Int = throw AssertionError("apagou")
        override fun update(u: android.net.Uri, v: android.content.ContentValues?, s: String?, a: Array<String>?): Int = throw AssertionError("mudou")
        override fun insert(u: android.net.Uri, v: android.content.ContentValues?): android.net.Uri { criados += u.lastPathSegment!! to v!!; return android.content.ContentUris.withAppendedId(u, 5) }
        override fun query(u: android.net.Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = android.database.MatrixCursor(p!!).apply {
            if (u.path!!.startsWith("/calendars")) { addRow(arrayOf(1, "LOCAL", "x", "x")); addRow(arrayOf(2, "com.google", "eu@g", "feriados")); addRow(arrayOf(3, "com.google", "eu@g", "eu@g")) }
            else eventos.forEach { addRow(it) }
        }
        companion object { val criados = mutableListOf<Pair<String, android.content.ContentValues>>(); var eventos = listOf<Array<Any?>>() }
    }

    private fun agendaFalsa() {
        AgendaFalsa.criados.clear(); AgendaFalsa.eventos = emptyList()
        Robolectric.setupContentProvider(AgendaFalsa::class.java, "com.android.calendar")
        shadowOf(app).grantPermissions(*Calendario.PERMISSOES)
    }

    @Test fun marcaNaAgendaPrincipal() {
        agendaFalsa()
        digitar("marque dentista amanhã às 15h")
        val (onde, v) = AgendaFalsa.criados[0]
        val q = LocalDateTime.now().toLocalDate().plusDays(1).atTime(15, 0)
        assertEquals("events", onde)
        assertEquals(listOf<Any?>(3L, "Dentista", q.millis(), q.plusHours(1).millis()), listOf("calendar_id", "title", "dtstart", "dtend").map { v.get(it) })
        assertEquals("reminders", AgendaFalsa.criados[1].first)
        assertTrue(Dados(app).lembretes().isEmpty())
    }

    @Test fun leAAgendaSemErrarODiaInteiro() {
        agendaFalsa()
        val d = LocalDateTime.now().toLocalDate()
        fun utc(x: java.time.LocalDate) = x.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        AgendaFalsa.eventos = listOf(
            arrayOf("Ontem", utc(d.minusDays(1)), utc(d), 1, 0, 1), arrayOf("Feriado", utc(d), utc(d.plusDays(1)), 1, 0, 1), arrayOf("Amanhã", utc(d.plusDays(1)), utc(d.plusDays(2)), 1, 0, 1),
            arrayOf("Recusada", d.atTime(9, 0).millis(), d.atTime(10, 0).millis(), 0, 2, 1), arrayOf("Reunião", d.atTime(14, 30).millis(), d.atTime(15, 0).millis(), 0, 1, 1))
        assertEquals("Na agenda hoje: Feriado, o dia todo; 14h30, Reunião.", textoAgenda(app, d, 1, d))
        assertTrue(textoResumo(app).startsWith("Na agenda hoje: Feriado"))
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        esperar { textos(a.window.decorView).any { "14h30, Reunião" in it } }
    }

    private fun esperar(ok: () -> Boolean) {
        for (i in 1..200) { shadowOf(android.os.Looper.getMainLooper()).idle(); if (ok()) return; Thread.sleep(10) }
        fail("não aconteceu")
    }

    class ContatosFalsos : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun getType(u: android.net.Uri) = null
        override fun delete(u: android.net.Uri, s: String?, a: Array<String>?) = 0
        override fun update(u: android.net.Uri, v: android.content.ContentValues?, s: String?, a: Array<String>?) = 0
        override fun insert(u: android.net.Uri, v: android.content.ContentValues?) = null
        override fun query(u: android.net.Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): android.database.Cursor {
            assertNotSame("contatos lidos na tela principal", android.os.Looper.getMainLooper(), android.os.Looper.myLooper())
            return android.database.MatrixCursor(p!!).apply { for (i in 1..3000) addRow(arrayOf("Pessoa $i", "1190000$i", 2, null, 0)); addRow(arrayOf("Maria", "11999990001", 2, null, 0)) }
        }
    }

    @Test fun ligaParaOContatoSemCongelarESemFecharAntesDaHora() {
        Robolectric.setupContentProvider(ContatosFalsos::class.java, "com.android.contacts")
        shadowOf(app).grantPermissions("android.permission.READ_CONTACTS", "android.permission.CALL_PHONE")
        val a = digitar("ligar para Maria")
        var i: Intent? = null
        esperar { i = shadowOf(app).nextStartedActivity; i != null }
        assertEquals(Intent.ACTION_CALL to "tel:11999990001", i!!.action to i!!.dataString)
        assertFalse(a.isFinishing)
        // A ligação não assumiu a tela: oferece o discador.
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(6))
        assertTrue(textos(a.window.decorView).any { "Abrir no telefone" in it })
    }

    private fun ouvindo(): Pair<VozActivity, org.robolectric.shadows.ShadowSpeechRecognizer> {
        org.robolectric.shadows.ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val f = android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE)
        val s = android.content.ComponentName("com.fabricante", "com.fabricante.Voz")
        shadowOf(app.packageManager).run { addServiceIfNotPresent(s); addIntentFilterForService(s, f) }
        val a = digitar()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return a to shadowOf(org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    }

    @Test fun naoTravaQuandoOServicoDeVozNaoResponde() {
        val (a, r) = ouvindo()
        r.triggerOnEndOfSpeech()
        assertTrue(textos(a.window.decorView).any { "Entendendo" in it })
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(6))
        assertTrue(textos(a.window.decorView).any { "não respondeu" in it })
    }

    @Test fun usaOQueJaOuviuQuandoOResultadoFinalNaoChega() {
        val (_, r) = ouvindo()
        r.triggerOnPartialResults(android.os.Bundle().apply { putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("alarme às 6 e meia")) })
        r.triggerOnEndOfSpeech()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(6))
        assertEquals(AlarmClock.ACTION_SET_ALARM, shadowOf(app).nextStartedActivity.action)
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
