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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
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

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        tela = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(tela) })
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
        caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(4), dp(24), dp(40)) }
        tela.addView(caixa)

        nova?.let { v ->
            titulo("Nova versão disponível")
            acao("Atualizar agora", "Seus lembretes e ajustes continuam como estão.") { atualizar(v) }
        }
        preparacao(completo)
        titulo("Lembretes")
        if (lembretes.isEmpty()) texto("Nada marcado. Toque em Falar e diga: “me lembre de pagar a luz amanhã às 9”.")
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

        titulo("Você pode dizer")
        val frases = listOf("Ligar para Maria", "Alarme às seis e meia", "Me lembre de tirar o bolo em 20 minutos") +
            (if (completo) listOf("Quem mandou mensagem?") else emptyList()) + "Resumo"
        frases.forEach { caixa.addView(rotulo("“$it”", 18f, R.color.tinta).apply { setPadding(0, dp(7), 0, dp(7)) }) }

        titulo("Tela inicial")
        acao("Colocar o microfone na tela inicial", "Depois, estique para os lados para virar uma barra.", false) {
            val g = getSystemService(AppWidgetManager::class.java)
            val ok = g.isRequestPinAppWidgetSupported && g.requestPinAppWidget(ComponentName(this, WidgetMicrofone::class.java), null, null)
            if (!ok) aviso("Segure um espaço vazio da tela inicial, toque em Widgets e procure Meu Assistente.")
        }
    }

    private fun painel(proximo: Lembrete?): View {
        val saudacao = when (LocalTime.now().hour) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
        val manchete = if (proximo == null) "Nada marcado por enquanto"
            else "${proximo.texto}, ${Textos.quando(proximo.quando, LocalDate.now())}"
        val falar = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = toque(forma(R.color.papaia, 32))
            addView(icone(R.drawable.ic_mic, R.color.petroleo), LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(10) })
            addView(rotulo("Falar", 21f, R.color.petroleo, forte = true))
            contentDescription = "Falar"
            setOnClickListener { startActivity(VozActivity.intentOuvir(this@MainActivity)) }
        }
        val resumo = rotulo("Ouvir resumo", 18f, R.color.branco, forte = true).apply {
            gravity = Gravity.CENTER
            background = toque(forma(R.color.petroleo_claro, 32))
            setOnClickListener { startActivity(VozActivity.intentResumo(this@MainActivity)) }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.petroleo))
            setPadding(dp(24), dp(28), dp(24), dp(28))
            addView(rotulo(saudacao, 18f, R.color.claro))
            addView(rotulo(manchete, 38f, R.color.branco, forte = true).apply {
                maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 0.96f)
            }, largura().apply { topMargin = dp(8) })
            addView(Onda(this@MainActivity), LinearLayout.LayoutParams(MATCH_PARENT, dp(88)).apply { topMargin = dp(28); bottomMargin = dp(28) })
            addView(LinearLayout(this@MainActivity).apply {
                addView(falar, LinearLayout.LayoutParams(0, dp(64), 1.15f))
                addView(resumo, LinearLayout.LayoutParams(0, dp(64), 1f).apply { marginStart = dp(12) })
            })
        }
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
