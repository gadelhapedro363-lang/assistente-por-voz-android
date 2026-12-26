package br.assistente.voz

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.READ_CONTACTS
import android.Manifest.permission.RECORD_AUDIO
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDateTime

/** Janela que ouve, entende e executa. Também aceita o comando digitado. */
class VozActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var ouvido: TextView
    private lateinit var opcoes: LinearLayout
    private lateinit var campo: EditText
    private lateinit var onda: Onda
    private lateinit var voz: Voz
    private val ui = Handler(Looper.getMainLooper())
    private var reconhecedor: SpeechRecognizer? = null
    private var pendente: String? = null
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
        if (i.action == RESUMO) responder(textoResumo(this), fechar = false) else ouvir()
    }

    private fun montarTela() {
        status = rotulo("", 28f, R.color.branco, forte = true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        ouvido = rotulo("", 17f, R.color.claro)
        opcoes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        onda = Onda(this)
        campo = EditText(this).apply {
            hint = "Ou escreva o pedido"
            typeface = resources.getFont(R.font.gabarito_regular)
            textSize = 17f
            setTextColor(getColor(R.color.branco)); setHintTextColor(getColor(R.color.claro))
            background = forma(R.color.petroleo_claro, 26)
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
            background = toque(forma(R.color.papaia, 28))
            contentDescription = "Falar"
            setOnClickListener { voz.calar(); ouvir() }
        }
        val rodape = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(campo, LinearLayout.LayoutParams(0, dp(52), 1f))
            addView(falar, LinearLayout.LayoutParams(dp(56), dp(56)).apply { marginStart = dp(12) })
        }
        val folha = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(getColor(R.color.petroleo))
                val r = dp(32).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            isClickable = true
            isFocusableInTouchMode = true // o campo de texto só ganha foco quando tocado
            setPadding(dp(24), dp(32), dp(24), dp(20))
            addView(status)
            addView(ouvido, largura().apply { topMargin = dp(8) })
            addView(opcoes, largura().apply { topMargin = dp(12) })
            addView(onda, LinearLayout.LayoutParams(MATCH_PARENT, dp(72)).apply { topMargin = dp(20); bottomMargin = dp(24) })
            addView(rodape)
        }
        // Ocupa só a parte de baixo; tocar fora fecha.
        val rolagem = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(folha) }
        setContentView(FrameLayout(this).apply {
            setOnClickListener { finish() }
            addView(rolagem, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        })
    }

    private fun opcao(titulo: String, detalhe: String, acao: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = toque(forma(R.color.petroleo_claro, 18))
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
        status.textSize = 28f
        status.text = if (pendente == null) "Pode falar…" else "Que horas?"
        reconhecedor = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(Escuta())
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5))
        }
    }

    private inner class Escuta : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) = onda.ouvir(v)
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() { status.text = "Entendendo…" }
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(p: Bundle?) { textos(p).firstOrNull()?.let { ouvido.text = it } }
        override fun onResults(r: Bundle?) { parar(); entender(textos(r)) }
        override fun onError(e: Int) {
            parar()
            status.text = when (e) {
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    "O reconhecimento de voz precisa de internet agora."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Libere o microfone para o app do Google também."
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Não ouvi nada. Toque em Falar."
                else -> "Não consegui ouvir (erro $e). Toque em Falar."
            }
        }
        private fun textos(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
    }

    private fun parar() { reconhecedor?.destroy(); reconhecedor = null; onda.descansar() }

    private fun entender(textos: List<String>) {
        if (textos.isEmpty()) { status.text = "Não ouvi nada. Toque em Falar."; return }
        opcoes.removeAllViews()
        val agora = LocalDateTime.now()
        val pedido = pendente
        pendente = null
        val frases = if (pedido == null) textos else textos.flatMap { listOf("$pedido $it", "$pedido às $it") }
        val lidas = frases.map { it to Interprete.interpretar(it, agora) }
        val (frase, comando) = lidas.firstOrNull { it.second !is Comando.Desconhecido && it.second !is Comando.FaltaHora }
            ?: lidas.firstOrNull { it.second is Comando.FaltaHora } ?: lidas.first()
        ouvido.text = "“$frase”"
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
            Comando.Resumo -> responder(textoResumo(this, agora), fechar = false)
            Comando.PedidoDeEnvio -> responder("Eu nunca envio mensagens. Só aviso quem escreveu.", fechar = false)
            is Comando.Desconhecido -> responder("Não entendi. ${Textos.ajuda(leNotificacoes(this))}", fechar = false)
        }
    }

    private fun responder(texto: String, fechar: Boolean = true) {
        status.text = texto
        status.textSize = if (texto.length > 60) 20f else 28f
        onda.falar()
        voz.falar(texto) { onda.descansar(); if (fechar) ui.postDelayed({ finish() }, 2500) }
    }

    private fun alarme(c: Comando.Alarme) {
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, c.hora).putExtra(AlarmClock.EXTRA_MINUTES, c.minuto)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Assistente").putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        val hora = Textos.hora(LocalDateTime.now().withHour(c.hora).withMinute(c.minuto))
        try {
            startActivity(i)
            responder("Alarme pedido ao relógio para $hora.")
        } catch (e: RuntimeException) { // sem app de relógio, ou relógio que recusa o pedido
            responder("Não consegui falar com o aplicativo de relógio.", fechar = false)
        }
    }

    private fun ligar(nome: String) = comPermissao(READ_CONTACTS, CALL_PHONE, falta = "Preciso das permissões de contatos e telefone para ligar.") {
        val digitos = nome.filter { it.isDigit() }
        if (digitos.length >= 3 && nome.none { it.isLetter() }) {
            escolher("Ligar para este número?", listOf(Contato("", digitos)))
        } else when (val r = Contatos.procurar(nome, contatos())) {
            is Contatos.Resultado.Unico -> chamar(r.contato)
            is Contatos.Resultado.Varios -> escolher(if (r.opcoes.size == 1) "É este contato?" else "Qual deles?", r.opcoes)
            Contatos.Resultado.Nenhum -> responder("Não encontrei $nome nos seus contatos.", fechar = false)
        }
    }

    private fun escolher(pergunta: String, lista: List<Contato>) {
        status.text = pergunta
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
            startActivity(Intent(acao, Uri.fromParts("tel", c.numero, null)))
            finish()
        } catch (e: RuntimeException) {
            responder("Não consegui fazer a ligação.", fechar = false)
        }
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

    override fun onStop() { super.onStop(); parar(); if (!isChangingConfigurations) voz.calar() }

    override fun onDestroy() { ui.removeCallbacksAndMessages(null); parar(); voz.fechar(); super.onDestroy() }

    companion object {
        private const val RESUMO = "br.assistente.voz.RESUMO"
        private const val OUVIR = "br.assistente.voz.OUVIR"
        private fun base(ctx: Context, acao: String) =
            Intent(ctx, VozActivity::class.java).setAction(acao).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun intentOuvir(ctx: Context) = base(ctx, OUVIR)
        fun intentResumo(ctx: Context) = base(ctx, RESUMO)
    }
}
