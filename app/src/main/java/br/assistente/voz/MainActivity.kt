package br.assistente.voz

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_CONTACTS
import android.Manifest.permission.RECORD_AUDIO
import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalTime

/** Em cima, o que vem a seguir no dia; embaixo, lembretes, frases e o que falta configurar. */
class MainActivity : Activity() {
    private lateinit var tela: LinearLayout
    private lateinit var caixa: LinearLayout
    private var nova: Versao? = null
    private var esperandoPermissao = false
    private var baixando = false
    private companion object { const val AGENDA = 2 }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        tela = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rolagem = ScrollView(this).apply { isVerticalScrollBarEnabled = false; setBackgroundColor(getColor(R.color.fundo)); addView(tela) }
        val falar = Vidro(this, rolagem, 38, 0xC7FF9A6B.toInt()).apply {
            addView(icone(R.drawable.ic_mic, R.color.petroleo), FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
            contentDescription = "Falar"
            setOnClickListener { startActivity(VozActivity.intentOuvir(this@MainActivity)) }
        }
        rolagem.setOnScrollChangeListener { _, _, _, _, _ -> falar.invalidate() }
        tela.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> falar.invalidate() }
        setContentView(FrameLayout(this).apply {
            addView(rolagem)
            addView(falar, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(20), dp(24)) })
        })
        Thread {
            val v = Atualizador.procurar(this) ?: return@Thread
            runOnUiThread { if (!isDestroyed) { nova = v; montar(); perguntar(v) } }
        }.start()
    }

    private fun perguntar(v: Versao) {
        AlertDialog.Builder(this).setTitle("Nova versão disponível")
            .setMessage(v.novidades.ifEmpty { "Seus lembretes e ajustes continuam como estão." })
            .setPositiveButton("Atualizar") { _, _ -> atualizar(v) }
            .setNegativeButton("Depois", null).show()
    }

    private fun atualizar(v: Versao) {
        if (baixando) return
        if (!packageManager.canRequestPackageInstalls()) {
            esperandoPermissao = true
            aviso("Ligue a permissão para o Meu Assistente se atualizar e volte.")
            return abrir(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, meuPacote()))
        }
        baixando = true
        val texto = rotulo("Baixando…", 18f, R.color.tinta).apply { setPadding(dp(24), dp(24), dp(24), dp(24)) }
        val janela = AlertDialog.Builder(this).setTitle("Atualizando").setView(texto).setCancelable(false).show()
        Thread {
            val r = runCatching {
                Atualizador.baixar(this, v) { p -> runOnUiThread { texto.text = if (p < 100) "Baixando… $p%" else "Instalando… O app pode fechar. É só abrir de novo." } }
            }
            runOnUiThread {
                baixando = false
                if (!isDestroyed) janela.dismiss()
                if (r.isFailure) aviso("Não consegui baixar. Confira a internet e tente de novo.")
            }
        }.start()
    }

    override fun onResume() { super.onResume(); Agenda.tudo(this); montar()
        if (esperandoPermissao) {
            esperandoPermissao = false
            if (packageManager.canRequestPackageInstalls()) nova?.let(::atualizar)
        }
    }

    private fun montar() {
        tela.removeAllViews()
        val dados = Dados(this)
        val lembretes = dados.lembretes().sortedBy { it.quando }
        val completo = leNotificacoes(this)
        tela.addView(painel(lembretes.firstOrNull()))
        caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(4), dp(24), dp(124)) /* espaço para o botão flutuante */ }
        tela.addView(caixa)

        nova?.let { v ->
            titulo("Nova versão disponível")
            acao("Atualizar agora", "Seus lembretes e ajustes continuam como estão.") { atualizar(v) }
        }
        preparacao(completo)
        titulo("Lembretes")
        if (lembretes.isEmpty()) texto("Nada marcado. Toque no microfone e diga: “me lembre de pagar a luz amanhã às 9”.")
        lembretes.forEach { l -> caixa.addView(linhaLembrete(l, dados)); divisoria() }

        if (completo) {
            titulo("Mensagens")
            @Suppress("UseSwitchCompatOrMaterialCode")
            caixa.addView(Switch(this).apply {
                text = "Falar o nome de quem mandou mensagem"
                textSize = 17f; typeface = resources.getFont(R.font.gabarito_regular); setTextColor(getColor(R.color.tinta))
                minHeight = dp(56); isChecked = dados.falarMensagens
                setOnCheckedChangeListener { _, v -> dados.falarMensagens = v }
            })
            texto("O app só vê o nome. Ele não lê o conteúdo e nunca envia mensagens.")
        }

        val cofre = Cofre(this)
        titulo("Agenda e Gmail")
        if (Calendario.liberado(this)) {
            val hoje = rotulo("Olhando sua agenda…", 17f, R.color.nevoa)
            caixa.addView(hoje)
            val ctx = applicationContext
            Thread { val t = textoAgenda(ctx, LocalDate.now(), 1, LocalDate.now()); runOnUiThread { hoje.text = t } }.start()
        }
        else acao("Ligar a agenda", "Para ver e marcar compromissos na agenda do celular. É grátis.", false) { requestPermissions(Calendario.PERMISSOES, AGENDA) }
        if (cofre.temCorreio) acao("Gmail ligado", "Toque para trocar ou desligar.", false) { pedirGmail() }
        else acao("Ligar o Gmail", "Para saber quem escreveu e o assunto. É grátis e só para leitura.", false) { pedirGmail() }

        titulo("Inteligência")
        if (cofre.temChave) {
            texto("Ligada. Pergunte qualquer coisa: ele pesquisa na internet, escreve textos e cria lembretes por você.")
            texto("Gasto estimado neste mês: US$ %.2f".format(java.util.Locale("pt", "BR"), cofre.gastoDoMes()))
            acao("Trocar ou remover a chave", "", false) { pedirChave() }
        } else {
            acao("Ligar a inteligência", "Conversa livre e pesquisa na internet com o Claude. É pago por uso, na sua conta da Anthropic.", false) { pedirChave() }
        }

        titulo("Você pode dizer")
        val frases = listOf("Ligar para Maria", "Alarme às seis e meia", "Me lembre de tirar o bolo em 20 minutos",
            "O que tenho amanhã?", "Marque dentista amanhã às 15h", "Tenho e-mail novo?") +
            (if (completo) listOf("Quem mandou mensagem?") else emptyList()) + "Resumo" +
            (if (cofre.temChave) listOf("Pesquise a previsão do tempo e me lembre do guarda-chuva se for chover", "Escreva um anúncio para vender minha bicicleta") else emptyList())
        frases.forEach { caixa.addView(rotulo("“$it”", 18f, R.color.tinta).apply { setPadding(0, dp(7), 0, dp(7)) }) }

        titulo("Tela inicial")
        acao("Colocar o microfone na tela inicial", "Depois, estique para os lados para virar uma barra.", false) {
            val g = getSystemService(AppWidgetManager::class.java)
            val ok = g.isRequestPinAppWidgetSupported && g.requestPinAppWidget(ComponentName(this, WidgetMicrofone::class.java), null, null)
            if (!ok) aviso("Segure um espaço vazio da tela inicial, toque em Widgets e procure Meu Assistente.")
        }
    }

    override fun onRequestPermissionsResult(code: Int, ps: Array<String>, r: IntArray) {
        // Depois de duas recusas o Android não pergunta mais: só dá para liberar nas informações do app.
        if (code == AGENDA && !Calendario.liberado(this) && ps.isNotEmpty() && !shouldShowRequestPermissionRationale(ps[0])) {
            aviso("Toque em Permissões, depois em Agenda, e permita.")
            abrir(infoDoApp())
        }
    }

    private fun pedirGmail() {
        val cofre = Cofre(this)
        val email = EditText(this).apply {
            hint = "seu e-mail do Gmail"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val senha = EditText(this).apply {
            hint = "senha de app (16 letras)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val dentro = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(rotulo("Não use a senha da sua conta. Toque em Criar senha, dê o nome Assistente e copie as 16 letras que o Google mostrar. Ela fica cifrada só neste celular, e você pode cancelar no Google quando quiser.", 16f, R.color.nevoa))
            addView(email, largura().apply { topMargin = dp(12) })
            addView(senha, largura().apply { topMargin = dp(4) })
        }
        AlertDialog.Builder(this).setTitle("Ligar o Gmail").setView(ScrollView(this).apply { addView(dentro) })
            .setPositiveButton("Ligar") { _, _ -> conferirGmail(email.text.toString().trim(), senha.text.toString()) }
            .setNegativeButton("Criar senha") { _, _ -> abrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/apppasswords"))) }
            .apply { if (cofre.temCorreio) setNeutralButton("Desligar") { _, _ -> cofre.apagarCorreio(); montar() } }
            .show()
    }

    private fun conferirGmail(email: String, digitada: String) {
        if (!Correio.enderecoValido(email)) return aviso("Confira o endereço de e-mail.")
        val senha = Correio.limparSenha(digitada) ?: return aviso("A senha de app tem 16 letras. Não é a senha da sua conta.")
        aviso("Conferindo com o Gmail…")
        Thread {
            val problema = runCatching { Correio.ler(email, senha) }.fold(
                { runCatching { Cofre(this).guardarCorreio(email, senha) }.fold({ null }, { "O celular não deixou guardar a senha." }) },
                { if (it is Correio.Falha) it.aviso else "Não consegui ler o Gmail." })
            runOnUiThread { if (!isDestroyed) { aviso(problema ?: "Gmail ligado."); montar() } }
        }.start()
    }

    private fun pedirChave() {
        val cofre = Cofre(this)
        val campo = EditText(this).apply {
            hint = "sk-ant-…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val dentro = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(rotulo("Cole a chave criada em platform.claude.com. O que você perguntar vai para a Anthropic; a chave fica cifrada só neste celular.", 16f, R.color.nevoa))
            addView(campo, largura().apply { topMargin = dp(12) })
        }
        AlertDialog.Builder(this).setTitle("Chave da inteligência").setView(dentro)
            .setPositiveButton("Salvar") { _, _ -> conferirChave(campo.text.toString().trim()) }
            .setNegativeButton("Criar chave") { _, _ -> abrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://platform.claude.com/settings/keys"))) }
            .apply { if (cofre.temChave) setNeutralButton("Remover") { _, _ -> cofre.apagar(); montar() } }
            .show()
    }

    private fun conferirChave(chave: String) {
        if (!chave.matches(Regex("[\\x21-\\x7e]{20,300}"))) return aviso("Isso não parece uma chave. Copie o texto inteiro, que começa com sk-ant-.")
        aviso("Conferindo a chave…")
        Thread {
            val problema = Inteligencia.conferir(chave) ?: runCatching { Cofre(this).guardar(chave) }.fold({ null }, { "O celular não deixou guardar a chave." })
            runOnUiThread { if (!isDestroyed) { aviso(problema ?: "Inteligência ligada."); montar() } }
        }.start()
    }

    private fun painel(proximo: Lembrete?): View {
        val saudacao = when (LocalTime.now().hour) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
        val manchete = if (proximo == null) "Nada marcado por enquanto"
            else "${proximo.texto}, ${Textos.quando(proximo.quando, LocalDate.now())}"
        val fundo = FrameLayout(this).apply {
            addView(Luzes(context))
            addView(Onda(context), FrameLayout.LayoutParams(MATCH_PARENT, dp(120), Gravity.BOTTOM).apply { setMargins(dp(24), 0, dp(24), dp(36)) })
        }
        val resumo = Vidro(this, fundo, 28, 0x2EFFFFFF).apply {
            addView(rotulo("Ouvir resumo", 18f, R.color.branco, forte = true).apply { setPadding(dp(26), 0, dp(26), 0) },
                FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            setOnClickListener { startActivity(VozActivity.intentResumo(this@MainActivity)) }
        }
        val frente = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(28), dp(24), dp(68))
            addView(rotulo(saudacao, 18f, R.color.claro))
            addView(rotulo(manchete, 38f, R.color.branco, forte = true).apply {
                maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 0.96f)
            }, largura().apply { topMargin = dp(8) })
            addView(resumo, LinearLayout.LayoutParams(WRAP_CONTENT, dp(56)).apply { topMargin = dp(68); gravity = Gravity.END })
        }
        // O fundo acompanha a altura do texto.
        return object : FrameLayout(this) {
            override fun onMeasure(w: Int, h: Int) {
                super.onMeasure(w, h)
                fundo.measure(View.MeasureSpec.makeMeasureSpec(measuredWidth, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(measuredHeight, View.MeasureSpec.EXACTLY))
            }
        }.apply { addView(fundo, FrameLayout.LayoutParams(MATCH_PARENT, 0)); addView(frente) }
    }

    /** Só mostra o que ainda falta; quando tudo está pronto, a seção some. */
    private fun preparacao(completo: Boolean) {
        val passos = mutableListOf<() -> Unit>()
        val ps = listOf(RECORD_AUDIO, READ_CONTACTS, CALL_PHONE) + if (Build.VERSION.SDK_INT >= 33) listOf(POST_NOTIFICATIONS) else emptyList()
        if (ps.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) passos += {
            acao("Permitir microfone, contatos, telefone e avisos", "Se nada aparecer, abra as informações do app e permita por lá.") {
                requestPermissions(ps.toTypedArray(), 1)
            }
            acao("Abrir as informações do app", "", false) { abrir(infoDoApp()) }
        }
        val lendo = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
            .split(":").any { ComponentName.unflattenFromString(it)?.packageName == packageName }
        if (completo && !lendo) passos += {
            acao("Acesso às notificações", "Para saber quem escreveu.") { abrir(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            acao("Apareceu “configuração restrita”?", "Toque aqui, depois nos três pontinhos no alto e em “Permitir configurações restritas”.", false) { abrir(infoDoApp()) }
        }
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) passos += {
            acao("Bateria sem restrições", "Para os lembretes chegarem na hora.") {
                abrir(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, meuPacote()))
            }
        }
        val prefs = getSharedPreferences("tela", MODE_PRIVATE)
        // O sistema não informa se o início automático está ligado: some depois que a pessoa abre a tela.
        if (Build.MANUFACTURER.equals("xiaomi", true) && !prefs.getBoolean("inicioAutomatico", false)) passos += {
            acao("Início automático", "Ligue a chave do Meu Assistente na lista.") {
                prefs.edit().putBoolean("inicioAutomatico", true).apply()
                val i = Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
                abrir(i, infoDoApp())
            }
        }
        if (passos.isEmpty()) return
        titulo(if (passos.size == 1) "Falta um ajuste" else "Faltam ${passos.size} ajustes")
        passos.forEach { it() }
    }

    private fun linhaLembrete(l: Lembrete, dados: Dados) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(72)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(12))
            addView(rotulo(l.texto, 19f, R.color.tinta, forte = true))
            addView(rotulo(Textos.quando(l.quando, LocalDate.now()).replaceFirstChar { it.uppercase() }, 16f, R.color.nevoa))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(icone(R.drawable.ic_lixeira, R.color.nevoa).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = toque(forma(R.color.fundo, 24))
            contentDescription = "Apagar ${l.texto}"
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity).setMessage("Apagar o lembrete “${l.texto}”?")
                    .setPositiveButton("Apagar") { _, _ -> Agenda.cancelar(this@MainActivity, l.id); dados.removerLembrete(l.id); montar() }
                    .setNegativeButton("Manter", null).show()
            }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
    }

    private fun infoDoApp() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, meuPacote())

    private fun meuPacote() = Uri.fromParts("package", packageName, null)

    private fun abrir(vararg opcoes: Intent) {
        for (i in opcoes) if (runCatching { startActivity(i) }.isSuccess) return
        aviso("Não consegui abrir essa tela neste celular.")
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun titulo(t: String) = caixa.addView(rotulo(t, 24f, R.color.tinta, forte = true).apply {
        setPadding(0, dp(32), 0, dp(8))
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    })

    private fun texto(t: String) = caixa.addView(rotulo(t, 17f, R.color.nevoa))

    private fun divisoria() = caixa.addView(View(this).apply { setBackgroundColor(getColor(R.color.linha)) }, LinearLayout.LayoutParams(MATCH_PARENT, dp(1)))

    /** Passo pendente (destacado) ou ação comum. */
    private fun acao(t: String, detalhe: String, pendente: Boolean = true, fazer: () -> Unit) = caixa.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56)
        background = toque(forma(if (pendente) R.color.linha else R.color.fundo, 18, if (pendente) null else R.color.linha))
        setPadding(dp(20), dp(14), dp(20), dp(14))
        addView(rotulo(t, 18f, R.color.tinta, forte = true))
        if (detalhe.isNotEmpty()) addView(rotulo(detalhe, 16f, R.color.nevoa))
        setOnClickListener { fazer() }
    }, largura().apply { topMargin = dp(8) })

    private fun icone(id: Int, cor: Int) = ImageView(this).apply {
        setImageResource(id); imageTintList = ColorStateList.valueOf(getColor(cor))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }
}
