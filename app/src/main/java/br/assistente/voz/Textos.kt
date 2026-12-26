package br.assistente.voz

import java.time.LocalDate
import java.time.LocalDateTime

data class Lembrete(val id: Int, val texto: String, val quando: LocalDateTime)
data class Mensagem(val nome: String, val app: String, val quando: LocalDateTime)

object Textos {
    fun ajuda(mensagens: Boolean) = "Diga, por exemplo: ligar para Maria, alarme às seis e meia, " +
        "me lembre de pagar a luz amanhã às nove, o que tenho amanhã, tenho e-mail novo, ${if (mensagens) "quem mandou mensagem, " else ""}ou resumo."
    private val ignorados = setOf("whatsapp", "whatsapp business", "telegram", "instagram", "messenger", "voce", "you", "eu", "mensagens")

    /** Título da notificação -> nome de quem escreveu; null quando não é uma pessoa ou grupo. */
    fun limparRemetente(titulo: String?, grupo: Boolean): String? {
        val t = titulo?.replace(Regex("\\s*\\(\\d+ (novas )?(mensagens|mensagem|messages|message)\\)"), "")
            ?.replace(Regex("[\\u200e\\u200f\\u202a-\\u202e]"), "")?.trim() ?: return null
        if (t.isEmpty() || normalizar(t) in ignorados) return null
        if (normalizar(t).matches(Regex("\\d+ (novas )?(mensagens|mensagem|messages|conversas).*"))) return null
        if (grupo && ": " in t) {
            val pessoa = t.substringAfterLast(": ")
            return if (normalizar(pessoa) in ignorados) null else "$pessoa no grupo ${t.substringBeforeLast(": ")}"
        }
        return t
    }

    fun hora(q: LocalDateTime) = if (q.minute == 0) "${q.hour}h" else "%dh%02d".format(q.hour, q.minute)

    fun quando(q: LocalDateTime, hoje: LocalDate): String = when (q.toLocalDate()) {
        hoje -> "hoje às ${hora(q)}"
        hoje.plusDays(1) -> "amanhã às ${hora(q)}"
        else -> "dia %02d/%02d às %s".format(q.dayOfMonth, q.monthValue, hora(q))
    }

    fun mensagens(lista: List<Mensagem>): String {
        if (lista.isEmpty()) return "Nenhuma mensagem desde ontem à noite."
        val grupos = lista.groupBy { it.nome to it.app }.entries.toList()
        val nomes = grupos.take(10).joinToString("; ") { (k, v) ->
            "${k.first}, ${if (v.size == 1) "1 mensagem" else "${v.size} mensagens"} no ${k.second}"
        }
        val resto = grupos.size - 10
        return "Mandaram mensagem: $nomes${if (resto > 0) "; e mais $resto" else ""}."
    }

    fun agenda(lista: List<Compromisso>, de: LocalDate, dias: Int, hoje: LocalDate): String {
        val periodo = when { dias > 1 -> "nos próximos $dias dias"; de == hoje -> "hoje"; de == hoje.plusDays(1) -> "amanhã"; else -> "dia %02d/%02d".format(de.dayOfMonth, de.monthValue) }
        if (lista.isEmpty()) return "Nada na agenda $periodo."
        val itens = lista.take(12).joinToString("; ") { c ->
            when {
                dias == 1 -> if (c.diaInteiro) "${c.titulo}, o dia todo" else "${hora(c.inicio)}, ${c.titulo}"
                c.diaInteiro -> quando(c.inicio, hoje).substringBefore(" às") + ", ${c.titulo}, o dia todo"
                else -> "${quando(c.inicio, hoje)}, ${c.titulo}"
            }
        }
        val resto = lista.size - 12
        return "Na agenda $periodo: $itens${if (resto > 0) "; e mais $resto" else ""}."
    }

    fun emails(c: Caixa): String {
        if (c.total == 0) return "Nenhum e-mail novo nos últimos 3 dias."
        val itens = c.recentes.joinToString("; ") { "de ${it.de.take(60)}" + if (it.assunto.isEmpty()) "" else ", sobre ${it.assunto.take(100)}" }
        val resto = c.total - c.recentes.size
        return "Você tem ${if (c.total == 1) "1 e-mail não lido" else "${c.total} e-mails não lidos"}: $itens${if (resto > 0) "; e mais $resto" else ""}."
    }

    fun resumo(lembretes: List<Lembrete>, mensagens: List<Mensagem>?, agenda: String? = null, emails: String? = null): String {
        val l = if (lembretes.isEmpty()) "Nenhum lembrete para hoje."
        else "Lembretes de hoje: " + lembretes.sortedBy { it.quando }.joinToString("; ") { "${hora(it.quando)}, ${it.texto}" } + "."
        return listOfNotNull(agenda, l, mensagens?.let(::mensagens), emails).joinToString("\n")
    }

    /** O resumo cobre desde as 19h do dia anterior. */
    fun inicioDoResumo(agora: LocalDateTime): LocalDateTime = agora.toLocalDate().minusDays(1).atTime(19, 0)
}
