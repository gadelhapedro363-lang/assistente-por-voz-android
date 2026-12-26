package br.assistente.voz

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.READ_CONTACTS
import android.Manifest.permission.RECORD_AUDIO
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.function.Consumer

/** Tela que ouve, entende e executa. Também aceita o comando digitado. */
class VozActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var ouvido: TextView
    private lateinit var opcoes: LinearLayout
    private lateinit var campo: EditText
    private lateinit var onda: Onda
    private lateinit var voz: Voz
    private val ui = Handler(Looper.getMainLooper())
    private var reconhecedor: SpeechRecognizer? = null
    private var escuta: Escuta? = null
    private val vigia = Runnable { semResposta() }
    private var servico = 0
    private var telefonando = false
    private var naFrente = false
    private var conferirLigacao: Runnable? = null
    private var pendente: String? = null
    private var inteligencia: Inteligencia? = null
    private var pedidoAtual = 0
    private var depoisDaPermissao: (() -> Unit)? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        voz = Voz(this)
        montarTela()
        tratar(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); tratar(intent) }

    private fun tratar(i: Intent) {
        ui.removeCallbacksAndMessages(null)
        voz.calar()
        pendente = null
        telefonando = false
        pedidoAtual++
        inteligencia = null // conversa nova a cada abertura
        if (i.action == RESUMO) resumir() else ouvir()
    }

    private fun montarTela() {
        status = rotulo("", 34f, R.color.branco, forte = true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        ouvido = rotulo("", 20f, R.color.claro)
        opcoes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        onda = Onda(this, grande = true)
        campo = EditText(this).apply {
            hint = "Ou escreva o pedido"
            typeface = resources.getFont(R.font.gabarito_regular)
            textSize = 17f
            setTextColor(getColor(R.color.branco)); setHintTextColor(getColor(R.color.claro))
            background = vidro(28)
            setPadding(dp(20), 0, dp(20), 0)
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ ->
                val t = text.toString().trim()
                if (t.isNotEmpty()) { setText(""); parar(); entender(listOf(t)) }
                true
            }
        }
        val falar = ImageButton(this).apply {
            setImageResource(R.drawable.ic_mic)
            imageTintList = ColorStateList.valueOf(getColor(R.color.petroleo))
            background = toque(vidro(36, 0xD9FF9A6B.toInt()))
            contentDescription = "Falar"
            setOnClickListener { voz.calar(); ouvir() }
        }
        val fechar = rotulo("Fechar", 17f, R.color.branco, forte = true).apply {
            gravity = Gravity.CENTER
            background = toque(vidro(24))
            setPadding(dp(20), 0, dp(20), 0)
            setOnClickListener { finish() }
        }
        val textos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusableInTouchMode = true // o campo de texto só ganha foco quando tocado
            setPadding(dp(24), dp(20), dp(24), dp(24))
            addView(status)
            addView(ouvido, largura().apply { topMargin = dp(8) })
            addView(opcoes, largura().apply { topMargin = dp(16) })
        }
        val rodape = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(20))
            addView(campo, LinearLayout.LayoutParams(0, dp(56), 1f).apply { marginEnd = dp(12) })
            addView(falar, LinearLayout.LayoutParams(dp(72), dp(72)))
        }
        val frente = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(fechar, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)).apply { gravity = Gravity.END; topMargin = dp(12); marginEnd = dp(20) })
            addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(textos) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(rodape)
        }
        val raiz = FrameLayout(this).apply {
            addView(onda, FrameLayout.LayoutParams(MATCH_PARENT, dp(260), Gravity.CENTER))
            addView(frente)
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            // Só a frente desvia das barras e do teclado: a onda continua no centro exato da tela.
            frente.setOnApplyWindowInsetsListener { v, i ->
                val m = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(m.left, m.top, m.right, m.bottom)
                i
            }
        }
        setContentView(raiz)
        desfocarFundo(raiz)
    }

    /** Desfoca o que está atrás da janela. Se o celular não permitir (economia de bateria, por exemplo), escurece mais. */
    private fun desfocarFundo(raiz: View) {
        fun cor(desfoca: Boolean) = raiz.setBackgroundColor(if (desfoca) 0x99082C34.toInt() else 0xF2082C34.toInt())
        cor(false)
        if (Build.VERSION.SDK_INT < 31) return
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.apply { blurBehindRadius = dp(28) }
        val ouvinte = Consumer<Boolean> { cor(it) }
        raiz.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = windowManager.addCrossWindowBlurEnabledListener(ouvinte)
            override fun onViewDetachedFromWindow(v: View) = windowManager.removeCrossWindowBlurEnabledListener(ouvinte)
        })
    }

    /** Com texto longo ou opções na frente, a onda recua para não atrapalhar a leitura. */
    private fun recuarOnda(recuar: Boolean) { onda.animate().alpha(if (recuar) 0.25f else 1f).setDuration(250).start() }

    private fun opcao(titulo: String, detalhe: String, acao: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = toque(vidro(22))
        setPadding(dp(20), dp(14), dp(20), dp(14))
        addView(rotulo(titulo, 19f, R.color.branco, forte = true))
        if (detalhe.isNotBlank()) addView(rotulo(detalhe, 15f, R.color.claro))
        setOnClickListener { acao() }
    }

    private fun tem(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun comPermissao(vararg ps: String, falta: String, acao: () -> Unit) {
        if (ps.all(::tem)) return acao()
        depoisDaPermissao = { if (ps.all(::tem)) acao() else responder(falta, fechar = false) }
        requestPermissions(ps, 1)
    }

    override fun onRequestPermissionsResult(code: Int, ps: Array<String>, r: IntArray) {
        depoisDaPermissao.also { depoisDaPermissao = null }?.invoke()
    }

    private fun ouvir() = comPermissao(RECORD_AUDIO, falta = "Preciso da permissão do microfone. Você também pode escrever o pedido.") {
        ui.removeCallbacksAndMessages(null)
        opcoes.removeAllViews()
        ouvido.text = ""
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "O reconhecimento de voz não está disponível. Escreva o pedido abaixo."
            return@comPermissao
        }
        parar()
        status.textSize = 34f
        recuarOnda(false)
        status.text = if (pendente == null) "Pode falar…" else "Que horas?"
        val s = servicosDeVoz().let { it.getOrNull(servico.coerceAtMost(it.lastIndex)) }
        vigiar(8)
        reconhecedor = SpeechRecognizer.createSpeechRecognizer(this, s).apply {
            setRecognitionListener(Escuta().also { escuta = it })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5))
        }
    }

    /** O do Google primeiro: em alguns celulares o serviço padrão é o do fabricante e não responde em português. Null é o padrão. */
    private fun servicosDeVoz(): List<ComponentName?> {
        val google = packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" }
        return listOfNotNull(google) + null
    }

    private fun vigiar(segundos: Long) { ui.removeCallbacks(vigia); ui.postDelayed(vigia, segundos * 1000) }

    /** O serviço de voz não respondeu: usa o que já tinha ouvido, tenta o outro serviço ou avisa. Nunca fica esperando. */
    private fun semResposta() {
        val ouviu = escuta?.parcial.orEmpty()
        parar()
        when {
            ouviu.isNotBlank() -> entender(listOf(ouviu))
            servico < servicosDeVoz().lastIndex -> { servico++; ouvir() }
            else -> { servico = 0; status.textSize = 22f; status.text = "O reconhecimento de voz do celular não respondeu. Toque no microfone para tentar de novo ou escreva o pedido." }
        }
    }

    private inner class Escuta : RecognitionListener {
        var parcial = ""
        private val vale get() = escuta === this
        override fun onReadyForSpeech(p: Bundle?) { if (vale) vigiar(15) }
        override fun onBeginningOfSpeech() { if (vale) vigiar(30) }
        override fun onRmsChanged(v: Float) { if (vale) onda.ouvir(v) }
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() { if (vale) { status.text = "Entendendo…"; vigiar(5) } }
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(p: Bundle?) { if (vale) textos(p).firstOrNull()?.let { parcial = it; ouvido.text = it } }
        override fun onResults(r: Bundle?) { if (vale) { parar(); entender(textos(r).ifEmpty { listOf(parcial).filter { it.isNotBlank() } }) } }
        override fun onError(e: Int) {
            if (!vale) return
            val semFala = e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (parcial.isNotBlank() || !semFala && servico < servicosDeVoz().lastIndex) return semResposta()
            parar()
            status.text = when (e) {
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    "O reconhecimento de voz precisa de internet agora."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Libere o microfone para o app do Google também."
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Não ouvi nada. Toque no microfone."
                else -> "Não consegui ouvir (erro $e). Toque no microfone."
            }
        }
        private fun textos(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
    }

    private fun parar() { ui.removeCallbacks(vigia); escuta = null; reconhecedor?.destroy(); reconhecedor = null; onda.descansar() }

    private fun entender(textos: List<String>) {
        if (textos.isEmpty()) { status.text = "Não ouvi nada. Toque no microfone."; return }
        opcoes.removeAllViews()
        pedidoAtual++
        val ia = Cofre(this).temChave
        val agora = LocalDateTime.now()
        val pedido = pendente
        pendente = null
        val frases = if (pedido == null) textos else textos.flatMap { listOf("$pedido $it", "$pedido às $it") }
        val lidas = frases.map { it to Interprete.interpretar(it, agora, ia) }
        val (frase, comando) = lidas.firstOrNull { it.second !is Comando.Desconhecido && it.second !is Comando.FaltaHora }
            ?: lidas.firstOrNull { it.second is Comando.FaltaHora } ?: lidas.first()
        ouvido.text = "“$frase”"
        if (ia && (comando is Comando.Desconhecido || comando is Comando.FaltaHora && !comando.agenda)) return pensar(textos.first())
        executar(comando, agora, jaPerguntou = pedido != null)
    }

    private fun executar(c: Comando, agora: LocalDateTime, jaPerguntou: Boolean) {
        when (c) {
            is Comando.Ligar -> ligar(c.nome)
            is Comando.Alarme -> alarme(c)
            is Comando.Lembrete -> {
                Agenda.lembrete(this, Dados(this).novoLembrete(c.texto, c.quando))
                responder("Lembrete marcado para ${Textos.quando(c.quando, agora.toLocalDate())}: ${c.texto}.")
            }
            is Comando.FaltaHora ->
                if (jaPerguntou) responder("Não entendi o horário. Tente, por exemplo: às nove da manhã.", fechar = false)
                else {
                    pendente = c.pedido
                    status.text = "Que horas?"
                    onda.falar()
                    voz.falar("Que horas?") { ouvir() }
                }
            Comando.AlarmeLonge -> responder("O relógio só aceita alarme para as próximas 24 horas. Para outro dia, peça um lembrete.", fechar = false)
            Comando.HorarioPassado -> responder("Esse horário já passou.", fechar = false)
            Comando.QuemMandou -> responder(if (!leNotificacoes(this)) "A versão leve não vê quem mandou mensagem." else Textos.mensagens(Dados(this).mensagensDesde(Textos.inicioDoResumo(agora))), fechar = false)
            Comando.Resumo -> resumir()
            is Comando.Compromisso -> comPermissao(*Calendario.PERMISSOES, falta = SEM_AGENDA) {
                val ok = runCatching { Calendario.criar(this, c.texto, c.quando) }.getOrDefault(false)
                if (ok) responder("Marquei na agenda ${Textos.quando(c.quando, agora.toLocalDate())}: ${c.texto}. Você será avisado ${Calendario.AVISO_MINUTOS} minutos antes.")
                else responder("Não encontrei uma agenda neste celular. Abra o Google Agenda uma vez e tente de novo.", fechar = false)
            }
            is Comando.VerAgenda -> comPermissao(*Calendario.PERMISSOES, falta = SEM_AGENDA) {
                emFundo("Olhando sua agenda…", { textoAgenda(it, c.dia, c.dias, agora.toLocalDate()) }) { responder(it, fechar = false) }
            }
            Comando.MudarAgenda -> responder("Eu só leio e marco compromissos. Para mudar ou apagar, abra o Google Agenda.", fechar = false)
            Comando.VerEmails -> if (!Cofre(this).temCorreio) responder("O Gmail ainda não está ligado. Abra o app e toque em Ligar o Gmail.", fechar = false)
                else emFundo("Olhando seus e-mails…", ::textoEmails) { responder(it, fechar = false) }
            Comando.PedidoDeEnvio -> responder("Eu nunca envio mensagens nem e-mails. Só aviso quem escreveu.", fechar = false)
            is Comando.Desconhecido -> responder("Não entendi. ${Textos.ajuda(leNotificacoes(this))} Para perguntar qualquer coisa, ligue a inteligência na tela inicial do app.", fechar = false)
        }
    }

    private fun resumir() {
        emFundo("Preparando o resumo…", { textoResumo(it, emails = if (Cofre(it).temCorreio) textoEmails(it) else null) }) { responder(it, fechar = false) }
    }

    /** Trabalho demorado fora da tela, para ela nunca congelar. O resultado é descartado se a pessoa já pediu outra coisa. */
    private fun <T> emFundo(espera: String, trabalho: (Context) -> T, pronto: (T) -> Unit) {
        val meu = pedidoAtual
        status.textSize = 34f
        status.text = espera
        recuarOnda(false)
        onda.falar()
        val ctx = applicationContext
        Thread {
            val r = runCatching { trabalho(ctx) }
            runOnUiThread {
                if (meu != pedidoAtual || isDestroyed) return@runOnUiThread
                r.fold(pronto) { responder("Algo deu errado. Tente de novo.", fechar = false) }
            }
        }.start()
    }

    /** Manda para o Claude o que as frases prontas não resolvem. */
    private fun pensar(texto: String) {
        val chave = Cofre(this).ler() ?: return responder("Não consegui abrir a chave da inteligência. Coloque de novo na tela inicial do app.", fechar = false)
        val meu = ++pedidoAtual
        val ia = inteligencia ?: Inteligencia(chave, acoes, leNotificacoes(this)) { Cofre(this).somarGasto(it) }.also { inteligencia = it }
        status.textSize = 34f
        status.text = "Pensando…"
        recuarOnda(false)
        onda.falar()
        Thread {
            val r = runCatching { synchronized(ia) { ia.perguntar(texto, ZonedDateTime.now()) } }
            runOnUiThread {
                if (meu != pedidoAtual || isDestroyed) return@runOnUiThread
                val resposta = r.getOrNull() ?: return@runOnUiThread responder((r.exceptionOrNull() as? Inteligencia.Falha)?.aviso ?: "Algo deu errado. Tente de novo.", fechar = false)
                opcoes.addView(opcao("Copiar resposta", "") {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Resposta", resposta))
                    Toast.makeText(this, "Copiado", Toast.LENGTH_SHORT).show()
                }, largura().apply { topMargin = dp(8) })
                // Se ele perguntou algo, já volta a ouvir.
                responder(resposta, fechar = false) { if (meu == pedidoAtual && resposta.endsWith("?") && hasWindowFocus()) ouvir() }
            }
        }.start()
    }

    /** Ações pedidas pelo Claude. Ligar sempre passa pelo toque da pessoa. */
    private val acoes = object : Acoes {
        override fun executar(nome: String, dados: JSONObject): String {
            val meu = pedidoAtual
            val tarefa = FutureTask { if (isDestroyed || meu != pedidoAtual) "A pessoa saiu; nada foi feito." else fazer(nome, dados) }
            runOnUiThread(tarefa)
            return try { tarefa.get(20, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw e.cause as? Exception ?: e }
        }
    }

    private fun fazer(nome: String, d: JSONObject): String {
        val agora = LocalDateTime.now()
        return when (nome) {
            "criar_lembrete" -> {
                val q = LocalDateTime.parse(d.getString("quando").take(19))
                require(q > agora) { "esse horário já passou; agora são $agora" }
                val l = Dados(this).novoLembrete(d.getString("texto").trim().ifEmpty { "Lembrete" }, q)
                Agenda.lembrete(this, l)
                "Lembrete ${l.id} criado para $q."
            }
            "listar_lembretes" -> Dados(this).lembretes().sortedBy { it.quando }.joinToString("\n") { "${it.id}: ${it.texto}, ${it.quando}" }.ifEmpty { "Nenhum lembrete." }
            "apagar_lembrete" -> {
                val l = requireNotNull(Dados(this).removerLembrete(d.getInt("numero"))) { "não existe lembrete com esse número" }
                Agenda.cancelar(this, l.id)
                "Apagado: ${l.texto}."
            }
            "criar_alarme" -> {
                val c = Comando.Alarme(d.getInt("hora"), d.getInt("minuto"))
                require(c.hora in 0..23 && c.minuto in 0..59) { "horário inválido" }
                check(pedirAlarme(c)) { "o app de relógio não respondeu" }
                "Alarme pedido ao relógio para %02d:%02d.".format(c.hora, c.minuto)
            }
            "ligar" -> { ligar(d.getString("nome"), confirmar = true); "Mostrei na tela o resultado da busca nos contatos. A pessoa precisa tocar para ligar." }
            "quem_mandou_mensagem" -> Textos.mensagens(Dados(this).mensagensDesde(Textos.inicioDoResumo(agora)))
            else -> throw IllegalArgumentException("ação desconhecida")
        }
    }

    private fun responder(texto: String, fechar: Boolean = true, depois: () -> Unit = {}) {
        status.text = texto
        status.textSize = if (texto.length > 60) 22f else 34f
        recuarOnda(texto.length > 160)
        onda.falar()
        voz.falar(texto.take(3900)) { onda.descansar(); if (fechar) ui.postDelayed({ finish() }, 2500); depois() }
    }

    private fun alarme(c: Comando.Alarme) {
        val hora = Textos.hora(LocalDateTime.now().withHour(c.hora).withMinute(c.minuto))
        if (pedirAlarme(c)) responder("Alarme pedido ao relógio para $hora.")
        else responder("Não consegui falar com o aplicativo de relógio.", fechar = false)
    }

    private fun pedirAlarme(c: Comando.Alarme): Boolean {
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, c.hora).putExtra(AlarmClock.EXTRA_MINUTES, c.minuto)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Assistente").putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        // Falha quando não há app de relógio ou ele recusa o pedido.
        return runCatching { startActivity(i) }.isSuccess
    }

    private fun ligar(nome: String, confirmar: Boolean = false) = comPermissao(READ_CONTACTS, CALL_PHONE, falta = "Preciso das permissões de contatos e telefone para ligar.") {
        val digitos = nome.filter { it.isDigit() }
        if (digitos.length >= 3 && nome.none { it.isLetter() }) {
            escolher("Ligar para este número?", listOf(Contato("", digitos)))
        } else emFundo("Procurando $nome…", { Contatos.procurar(nome, contatos()) }) { r -> when (r) {
            is Contatos.Resultado.Unico -> if (confirmar) escolher("É este contato?", listOf(r.contato)) else chamar(r.contato)
            is Contatos.Resultado.Varios -> escolher(if (r.opcoes.size == 1) "É este contato?" else "Qual deles?", r.opcoes)
            Contatos.Resultado.Nenhum -> responder("Não encontrei $nome nos seus contatos.", fechar = false)
        } }
    }

    private fun escolher(pergunta: String, lista: List<Contato>) {
        status.text = pergunta
        recuarOnda(true)
        onda.falar()
        voz.falar(pergunta) { onda.descansar() }
        lista.forEach { c ->
            val detalhe = if (c.nome.isEmpty()) "" else listOf(c.tipo, c.numero).filter { it.isNotBlank() }.joinToString(", ")
            opcoes.addView(opcao(c.nome.ifEmpty { c.numero }, detalhe) { voz.calar(); chamar(c) }, largura().apply { topMargin = dp(8) })
        }
    }

    private fun chamar(c: Contato) {
        status.text = "Ligando para ${c.nome.ifEmpty { c.numero }}…"
        // O Android não deixa apps comuns discarem direto para emergência (190, 192): abre o discador.
        val acao = if (c.numero.count(Char::isDigit) <= 3) Intent.ACTION_DIAL else Intent.ACTION_CALL
        try {
            startActivity(Intent(acao, Uri.fromParts("tel", c.numero, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // Só fecha quando a ligação assume a tela (onStop). Se nada acontecer, oferece o discador.
            telefonando = true
            conferirLigacao = Runnable { if (telefonando && naFrente) discar(c) }.also { ui.postDelayed(it, 5000) }
        } catch (e: RuntimeException) {
            discar(c)
        }
    }

    private fun discar(c: Contato) {
        telefonando = false
        opcoes.removeAllViews()
        opcoes.addView(opcao("Abrir no telefone", c.numero) {
            runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", c.numero, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, largura().apply { topMargin = dp(8) })
        responder("O celular não começou a ligação. Toque para abrir no telefone.", fechar = false)
    }

    private fun contatos(): List<Contato> {
        val lista = mutableListOf<Contato>()
        val colunas = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY)
        contentResolver.query(Phone.CONTENT_URI, colunas, null, null, Phone.DISPLAY_NAME)?.use { q ->
            while (q.moveToNext()) {
                val nome = q.getString(0) ?: continue
                val numero = q.getString(1) ?: continue
                val tipo = Phone.getTypeLabel(resources, q.getInt(2), q.getString(3)).toString()
                lista += Contato(nome, numero, tipo, q.getInt(4) != 0)
            }
        }
        return lista
    }

    override fun onResume() {
        super.onResume()
        naFrente = true
        // Voltou da escolha do chip sem ligar: confere de novo.
        if (telefonando) conferirLigacao?.let { ui.removeCallbacks(it); ui.postDelayed(it, 3000) }
    }

    override fun onPause() { super.onPause(); naFrente = false }

    override fun onStop() { super.onStop(); parar(); if (!isChangingConfigurations) voz.calar(); if (telefonando) finish() }

    override fun onDestroy() { ui.removeCallbacksAndMessages(null); parar(); voz.fechar(); super.onDestroy() }

    companion object {
        private const val RESUMO = "br.assistente.voz.RESUMO"
        private const val SEM_AGENDA = "Preciso da permissão da agenda. Abra o app e toque em Ligar a agenda."
        private const val OUVIR = "br.assistente.voz.OUVIR"
        private fun base(ctx: Context, acao: String) =
            Intent(ctx, VozActivity::class.java).setAction(acao).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun intentOuvir(ctx: Context) = base(ctx, OUVIR)
        fun intentResumo(ctx: Context) = base(ctx, RESUMO)
    }
}
