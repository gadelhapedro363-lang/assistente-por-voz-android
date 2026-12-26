package br.assistente.voz

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Versao(val numero: Int, val novidades: String, val link: String)

/** Único lugar do app que usa a internet: só baixa a versão nova do próprio app, nunca envia dados. */
object Atualizador {
    private const val ENDERECO = "https://api.github.com/repos/gadelhapedro363-lang/assistente-por-voz-android/releases/latest"
    private const val ORIGEM = "https://github.com/gadelhapedro363-lang/assistente-por-voz-android/releases/download/"

    /** Trocado nos testes, para não depender da rede. */
    var buscar: () -> String = { abrir(ENDERECO).run { try { inputStream.bufferedReader().readText() } finally { disconnect() } } }

    private fun abrir(link: String) = (URL(link).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000; readTimeout = 30_000
        setRequestProperty("User-Agent", "app-android")
        if (responseCode != 200) throw java.io.IOException("resposta $responseCode")
    }

    /** Versão mais nova que a instalada, ou null. Sem internet, também null: nunca atrapalha o uso. */
    fun procurar(ctx: Context): Versao? = runCatching { ler(buscar(), instalada(ctx), leNotificacoes(ctx)) }.getOrNull()

    fun ler(json: String, instalada: Int, completo: Boolean): Versao? {
        val o = JSONObject(json)
        val numero = o.getString("tag_name").removePrefix("v").toInt()
        if (numero <= instalada) return null
        val arquivo = if (completo) "MeuAssistente.apk" else "MeuAssistente-leve.apk"
        val itens = o.getJSONArray("assets")
        val link = (0 until itens.length()).map(itens::getJSONObject)
            .firstOrNull { it.getString("name") == arquivo }?.getString("browser_download_url") ?: return null
        return if (link.startsWith(ORIGEM)) Versao(numero, o.optString("body").trim(), link) else null
    }

    private fun instalada(ctx: Context): Int {
        val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION") return p.versionCode
    }

    /** Baixa direto para o instalador do Android, que só aceita um app assinado com a mesma chave. Roda fora da tela. */
    fun baixar(ctx: Context, v: Versao, progresso: (Int) -> Unit) {
        val inst = ctx.packageManager.packageInstaller
        inst.mySessions.forEach { runCatching { inst.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = inst.createSession(params)
        try {
            inst.openSession(id).use { sessao ->
                val c = abrir(v.link)
                try {
                    val total = c.contentLengthLong
                    var lido = 0L
                    sessao.openWrite("app", 0, total).use { saida ->
                        c.inputStream.use { entrada ->
                            val b = ByteArray(32 * 1024)
                            while (true) {
                                val n = entrada.read(b)
                                if (n < 0) break
                                saida.write(b, 0, n); lido += n
                                if (total > 0) progresso((lido * 100 / total).toInt())
                            }
                        }
                        sessao.fsync(saida)
                    }
                    if (total > 0 && lido != total) throw java.io.IOException("download incompleto")
                } finally { c.disconnect() }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val aviso = PendingIntent.getBroadcast(ctx, id, Intent(ctx, AtualizacaoReceiver::class.java), flags)
                sessao.commit(aviso.intentSender)
            }
        } catch (e: Exception) {
            runCatching { inst.abandonSession(id) }
            throw e
        }
    }
}

/** Resposta do instalador: abre a confirmação do Android ou explica a falha. */
class AtualizacaoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (val s = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val confirmar = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(confirmar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> {}
            else -> Toast.makeText(ctx, "O Android não aceitou a atualização (código $s).", Toast.LENGTH_LONG).show()
        }
    }
}
