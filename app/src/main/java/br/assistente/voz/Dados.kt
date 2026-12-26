package br.assistente.voz

import android.content.ComponentName
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

fun LocalDateTime.millis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
fun dataDe(millis: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

/** Tudo fica só no celular. Das mensagens, guarda apenas nome, aplicativo e horário, por 48 horas. */
class Dados(ctx: Context) {
    private val prefs = ctx.applicationContext.getSharedPreferences("dados", Context.MODE_PRIVATE)

    var falarMensagens: Boolean
        get() = prefs.getBoolean("falar", true)
        set(v) = prefs.edit().putBoolean("falar", v).apply()

    fun lembretes(): List<Lembrete> = synchronized(trava) {
        ler("lembretes") { Lembrete(it.getInt("id"), it.getString("texto"), dataDe(it.getLong("quando"))) }
    }

    fun novoLembrete(texto: String, quando: LocalDateTime): Lembrete = synchronized(trava) {
        val id = prefs.getInt("proximoId", 1)
        val l = Lembrete(id, texto, quando)
        prefs.edit().putInt("proximoId", id + 1).commit()
        gravar(lembretes() + l)
        l
    }

    fun removerLembrete(id: Int): Lembrete? = synchronized(trava) {
        val todos = lembretes()
        gravar(todos.filter { it.id != id })
        todos.find { it.id == id }
    }

    fun mensagensDesde(inicio: LocalDateTime): List<Mensagem> = synchronized(trava) {
        ler("mensagens") { Mensagem(it.getString("nome"), it.getString("app"), dataDe(it.getLong("quando"))) }
            .filter { it.quando >= inicio }
    }

    fun guardarMensagem(m: Mensagem) = synchronized(trava) {
        val lista = mensagensDesde(m.quando.minusHours(48)) + m
        val json = JSONArray(lista.takeLast(1000).map {
            JSONObject().put("nome", it.nome).put("app", it.app).put("quando", it.quando.millis())
        })
        prefs.edit().putString("mensagens", json.toString()).commit()
    }

    private fun gravar(lista: List<Lembrete>) {
        val json = JSONArray(lista.map { JSONObject().put("id", it.id).put("texto", it.texto).put("quando", it.quando.millis()) })
        prefs.edit().putString("lembretes", json.toString()).commit()
    }

    private fun <T> ler(chave: String, f: (JSONObject) -> T): List<T> {
        val a = JSONArray(prefs.getString(chave, "[]"))
        return (0 until a.length()).map { f(a.getJSONObject(it)) }
    }

    private companion object { val trava = Any() }
}

/** Falso na versão leve, que não declara o leitor de notificações. */
fun leNotificacoes(ctx: Context): Boolean =
    runCatching { ctx.packageManager.getServiceInfo(ComponentName(ctx, OuvinteNotificacoes::class.java), 0) }.isSuccess

fun textoResumo(ctx: Context, agora: LocalDateTime = LocalDateTime.now()): String {
    val d = Dados(ctx)
    return Textos.resumo(
        d.lembretes().filter { it.quando.toLocalDate() == agora.toLocalDate() },
        if (leNotificacoes(ctx)) d.mensagensDesde(Textos.inicioDoResumo(agora)) else null
    )
}
