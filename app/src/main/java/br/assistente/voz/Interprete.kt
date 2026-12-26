package br.assistente.voz

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

sealed class Comando {
    data class Ligar(val nome: String) : Comando()
    data class Alarme(val hora: Int, val minuto: Int) : Comando()
    /** O app Relógio só aceita o próximo horário, não uma data distante. */
    object AlarmeLonge : Comando()
    data class Lembrete(val texto: String, val quando: LocalDateTime) : Comando()
    data class FaltaHora(val pedido: String, val agenda: Boolean = false) : Comando()
    data class Compromisso(val texto: String, val quando: LocalDateTime) : Comando()
    data class VerAgenda(val dia: LocalDate, val dias: Int = 1) : Comando()
    object MudarAgenda : Comando()
    object VerEmails : Comando()
    object HorarioPassado : Comando()
    object QuemMandou : Comando()
    object Resumo : Comando()
    object PedidoDeEnvio : Comando()
    data class Desconhecido(val texto: String) : Comando()
}

private val acentos = Regex("\\p{M}+")
fun normalizar(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(acentos, "")

/** Entende frases prontas em português, sem internet e sem IA. */
object Interprete {
    private val unidades = listOf(
        "zero", "um", "dois", "tres", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez",
        "onze", "doze", "treze", "quatorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove"
    ).withIndex().associate { it.value to it.index } + mapOf("uma" to 1, "duas" to 2, "catorze" to 14)
    private val dezenas = mapOf("vinte" to 20, "trinta" to 30, "quarenta" to 40, "cinquenta" to 50)
    private val periodos = setOf("manha", "tarde", "noite", "madrugada")
    private val dias = mapOf(
        "segunda" to DayOfWeek.MONDAY, "terca" to DayOfWeek.TUESDAY, "quarta" to DayOfWeek.WEDNESDAY,
        "quinta" to DayOfWeek.THURSDAY, "sexta" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY,
        "domingo" to DayOfWeek.SUNDAY
    )
    private val meses = listOf(
        "janeiro", "fevereiro", "marco", "abril", "maio", "junho", "julho",
        "agosto", "setembro", "outubro", "novembro", "dezembro"
    )
    private val cortesia = setOf("por", "favor", "ei", "oi", "ola", "quero", "queria", "pode", "agora", "assistente")
    private val verbosLigar = setOf("liga", "ligar", "ligue", "telefona", "telefonar", "telefone", "chama", "chamar", "chame", "disca", "discar", "disque")
    private val verbosEnviar = setOf("manda", "mandar", "mande", "envia", "enviar", "envie", "responde", "responder", "responda", "escreve", "escrever", "escreva")
    private val verbosMarcar = setOf("marca", "marcar", "marque", "agenda", "agendar", "agende")
    private val verbosAnotar = setOf("anota", "anotar", "anote", "coloca", "colocar", "coloque", "bota", "botar", "bote", "poe", "adiciona", "adicionar", "adicione", "cria", "criar", "crie", "novo")
    private val podeSeguirHora = setOf("hora", "horas", "e", "da", "de", "do", "para", "pra", "hoje", "amanha", "em", "no", "na", "que", "depois", "dia") + dias.keys

    /** Com [ia] ligada, só fica com o que é claramente um comando; o resto vai para a inteligência. */
    fun interpretar(texto: String, agora: LocalDateTime, ia: Boolean = false): Comando {
        val orig = texto.trim().split(Regex("[\\s,;!?]+")).map { it.trim('.', ':', '"') }.filter { it.isNotEmpty() }
            .dropWhile { normalizar(it) in cortesia }
            .let { if (it.size > 2 && normalizar(it.takeLast(2).joinToString(" ")) == "por favor") it.dropLast(2) else it }
        val t = orig.map(::normalizar)
        if (t.isEmpty()) return Comando.Desconhecido(texto)

        val curto = !ia || t.size <= 5
        val quem = "quem" in t && (t.any { it.startsWith("mensage") } || curto && t.any { it == "mandou" || !ia && it == "escreveu" })
        val gatilho = if (quem) 0 else tamanhoGatilhoLembrete(t)
        if (gatilho > 0) return lembrete(orig.drop(gatilho), t.drop(gatilho), agora, texto)
        if (!quem && !(ia && t.any { it.startsWith("escrev") }) && t.any { it in verbosEnviar } && t.any { it.startsWith("mensage") || it.startsWith("whats") || it == "zap" || it == "sms" || ehEmail(it) })
            return Comando.PedidoDeEnvio
        if (t.any { it.startsWith("alarme") || it == "despertador" || it in setOf("acorda", "acorde", "acordar") || it == "despertar" || it == "desperte" })
            return alarme(t, agora, texto)
        if (curto && t.any(::ehEmail)) return Comando.VerEmails
        agenda(orig, t, agora, texto, ia)?.let { return it }
        if (quem || curto && t.any { it.startsWith("mensage") }) return Comando.QuemMandou
        if ("resumo" in t && (!ia || t.size <= 2 || "dia" in t && curto)) return Comando.Resumo

        val v = t.indexOfFirst { it in verbosLigar }
        if (v in 0..2 && t[0] !in setOf("como", "qual", "quem", "que", "o", "quando", "onde")) {
            var resto = orig.drop(v + 1)
            while (resto.isNotEmpty() && normalizar(resto[0]) in setOf("para", "pra", "pro", "com", "o", "a", "ao")) resto = resto.drop(1)
            while (resto.isNotEmpty() && normalizar(resto.last()) == "agora") resto = resto.dropLast(1)
            if (resto.isNotEmpty()) return Comando.Ligar(resto.joinToString(" "))
        }
        return Comando.Desconhecido(texto)
    }

    private fun ehEmail(p: String) = p in setOf("email", "emails", "e-mail", "e-mails", "gmail")

    private fun agenda(orig: List<String>, t: List<String>, agora: LocalDateTime, texto: String, ia: Boolean): Comando? {
        val fala = t.any { it == "agenda" || it == "calendario" || it.startsWith("compromisso") }
        val m = momento(t)
        if (t[0].startsWith("desmar") || fala && t.any { it.startsWith("apag") || it.startsWith("cancel") || it.startsWith("remov") || it.startsWith("exclu") }) return Comando.MudarAgenda
        val anotar = fala && t[0] in verbosAnotar
        // "agenda de amanhã" é consulta; "agenda dentista amanhã às 15h" é para marcar.
        val marcar = t[0] in verbosMarcar && (t[0] != "agenda" || m?.hora != null)
        if (anotar || marcar && (!ia || fala || m != null)) {
            val fora = orig.indices.filter { i ->
                i == 0 || t[i] in setOf("agenda", "calendario") || t[i].startsWith("compromisso") ||
                    t[i] in setOf("na", "no", "minha", "meu") && t.drop(i + 1).take(2).any { it == "agenda" || it == "calendario" }
            }.toMutableSet()
            var i = 1
            while (i in t.indices && (i in fora || t[i] in setOf("um", "uma", "o", "a", "novo", "nova", "para", "pra", "de"))) { if (relogio(t, i, false, emptySet()) != null) break; fora += i; i++ }
            val fica = orig.indices.filter { it !in fora }
            return when (val c = lembrete(fica.map { orig[it] }, fica.map { t[it] }, agora, texto)) {
                is Comando.Lembrete -> Comando.Compromisso(if (c.texto == "Lembrete") "Compromisso" else c.texto, c.quando)
                is Comando.FaltaHora -> Comando.FaltaHora(texto, agenda = true)
                else -> c
            }
        }
        val pergunta = t.size <= 7 && "que" in t && "tenho" in t && (m?.dia != null || "semana" in t || t.last() == "tenho")
        if (!pergunta && !(fala && (!ia || t.size <= 7))) return null
        val hoje = agora.toLocalDate()
        if ("semana" in t || t.any { it.startsWith("proximo") } && m?.dia == null) return Comando.VerAgenda(hoje, 7)
        return Comando.VerAgenda(m?.dia?.invoke(hoje) ?: hoje)
    }

    private fun tamanhoGatilhoLembrete(t: List<String>): Int {
        if (t[0].startsWith("lembr")) return 1
        if (t.size > 1 && t[0] == "me" && (t[1].startsWith("lembr") || t[1].startsWith("avis"))) return 2
        val i = t.take(4).indexOfFirst { it.startsWith("lembrete") }
        if (i > 0) return i + 1
        return 0
    }

    private fun lembrete(orig: List<String>, t: List<String>, agora: LocalDateTime, texto: String): Comando {
        val m = momento(t) ?: return Comando.FaltaHora(texto)
        val livres = orig.indices.filter { it !in m.usados }.toMutableList()
        while (livres.isNotEmpty() && t[livres.first()] in setOf("de", "que", "para", "pra", "e", "me", "em")) livres.removeAt(0)
        while (livres.isNotEmpty() && t[livres.last()] in setOf("de", "para", "pra", "e", "em", "no", "na", "as", "a")) livres.removeAt(livres.lastIndex)
        val oque = livres.joinToString(" ") { orig[it] }.ifEmpty { "Lembrete" }.replaceFirstChar { it.uppercase() }

        m.emMinutos?.let { return Comando.Lembrete(oque, agora.plusMinutes(it).withNano(0)) }
        val hora = m.hora ?: return Comando.FaltaHora(texto)
        val data = m.dia?.invoke(agora.toLocalDate())
        // "às 3" sem dizer manhã ou tarde: escolhe o próximo horário entre 6h e 23h.
        val opcoes = if (m.exata || hora.hour !in 1..11) listOf(hora)
            else listOf(hora, hora.plusHours(12)).filter { it.hour >= 6 }
        if (data == null) {
            val hoje = opcoes.map { agora.toLocalDate().atTime(it) }.firstOrNull { it > agora }
            return Comando.Lembrete(oque, hoje ?: agora.toLocalDate().plusDays(1).atTime(opcoes.first()))
        }
        val quando = opcoes.map { data.atTime(it) }.firstOrNull { it > agora } ?: return Comando.HorarioPassado
        return Comando.Lembrete(oque, quando)
    }

    private fun alarme(falado: List<String>, agora: LocalDateTime, texto: String): Comando {
        // Em "marque um alarme às 6", "um" não é a hora.
        val t = falado.filterIndexed { i, p -> !(p == "um" && falado.getOrNull(i + 1)?.let { it.startsWith("alarme") || it == "despertador" || it == "novo" } == true) }
        val m = momento(t, soltos = true) ?: return Comando.FaltaHora(texto)
        m.emMinutos?.let {
            if (it >= 24 * 60) return Comando.AlarmeLonge
            // O Relógio não aceita segundos: arredonda para cima para nunca tocar antes.
            val q = agora.plusMinutes(it).let { x -> if (x.second > 0) x.plusMinutes(1) else x }
            return Comando.Alarme(q.hour, q.minute)
        }
        val hora = m.hora ?: return Comando.FaltaHora(texto)
        val hoje = agora.toLocalDate()
        val proximo = if (hoje.atTime(hora) > agora) hoje else hoje.plusDays(1)
        val pedido = m.dia?.invoke(hoje)
        if (pedido != null && pedido != proximo) return Comando.AlarmeLonge
        return Comando.Alarme(hora.hour, hora.minute)
    }

    private class Momento(
        val usados: Set<Int>, val hora: LocalTime?, val exata: Boolean,
        val emMinutos: Long?, val dia: ((LocalDate) -> LocalDate)?
    )

    /** Número a partir de i: valor e quantas palavras ocupou. */
    private fun numero(t: List<String>, i: Int): Pair<Int, Int>? {
        val p = t.getOrNull(i) ?: return null
        if (p.matches(Regex("\\d{1,3}"))) return p.toInt() to 1
        unidades[p]?.let { return it to 1 }
        val d = dezenas[p] ?: return null
        val u = if (t.getOrNull(i + 1) == "e") unidades[t.getOrNull(i + 2)] else null
        return if (u != null && u in 1..9) d + u to 3 else d to 1
    }

    private fun momento(t: List<String>, soltos: Boolean = false): Momento? {
        relativo(t)?.let { (faixa, min) -> return Momento(faixa.toSet(), null, true, min, null) }
        val usados = mutableSetOf<Int>()
        val dia = data(t, usados)
        val h = t.indices.firstNotNullOfOrNull { if (it in usados) null else relogio(t, it, soltos, usados) }
        if (h == null) return if (dia == null) null else Momento(usados, null, false, null, dia)
        usados += h.faixa
        var hora = h.hora
        var exata = h.exata
        val p = t.indices.firstOrNull { it > 0 && t[it] in periodos && t[it - 1] in setOf("da", "de", "a", "pela") && it !in usados }
        if (p != null) {
            if (p - 2 in usados) usados += listOf(p - 1, p)
            hora = when (t[p]) {
                "tarde" -> if (hora.hour < 12) hora.plusHours(12) else hora
                "noite" -> if (hora.hour == 12) hora.minusHours(12) else if (hora.hour in 5..11) hora.plusHours(12) else hora
                "madrugada" -> if (hora.hour == 12) hora.minusHours(12) else hora
                else -> hora
            }
            exata = true
        }
        return Momento(usados, hora, exata, null, dia)
    }

    private fun relativo(t: List<String>): Pair<IntRange, Long>? {
        for (i in t.indices) {
            var j = when {
                t[i] == "daqui" && t.getOrNull(i + 1) in setOf("a", "ha") -> i + 2
                t[i] == "daqui" || t[i] == "em" -> i + 1
                t[i] == "dentro" && t.getOrNull(i + 1) == "de" -> i + 2
                else -> continue
            }
            if (t.getOrNull(j) == "meia" && t.getOrNull(j + 1) == "hora") return i..j + 1 to 30L
            val (n, tam) = numero(t, j) ?: continue
            j += tam
            val fator = when (t.getOrNull(j)) {
                "minuto", "minutos", "min" -> 1L
                "hora", "horas", "h" -> 60L
                "dia", "dias" -> 1440L
                "semana", "semanas" -> 10080L
                else -> continue
            }
            var total = n * fator
            if (total == 0L) continue
            if (fator == 60L && t.getOrNull(j + 1) == "e") {
                if (t.getOrNull(j + 2) == "meia") { total += 30; j += 2 }
                else numero(t, j + 2)?.let { (m, k) ->
                    if (t.getOrNull(j + 2 + k) in setOf("minuto", "minutos", "min")) { total += m; j += 2 + k }
                }
            }
            return i..j to total
        }
        return null
    }

    private fun data(t: List<String>, usados: MutableSet<Int>): ((LocalDate) -> LocalDate)? {
        for (i in t.indices) {
            if (t[i] == "hoje") { usados += i; return { it } }
            if (t[i] == "amanha") {
                if (i >= 2 && t[i - 1] == "de" && t[i - 2] == "depois") { usados += listOf(i - 2, i - 1, i); return { it.plusDays(2) } }
                usados += i; return { it.plusDays(1) }
            }
            val nome = t[i].removeSuffix("-feira")
            val semana = dias[nome]
            // "segunda via" e "quarta parcela" não são dias: exige "na", "no", "-feira", "feira" ou fim.
            if (semana != null && (nome != t[i] || t.getOrNull(i + 1) == "feira" || i == t.lastIndex ||
                    t.getOrNull(i - 1) in setOf("na", "no", "proxima", "proximo", "nesta", "neste") ||
                    t.getOrNull(i + 1) == "as")) {
                var a = i
                while (a > 0 && t[a - 1] in setOf("na", "no", "proxima", "proximo", "nesta", "neste")) a--
                usados += a..(if (t.getOrNull(i + 1) == "feira") i + 1 else i)
                return { h -> generateSequence(h.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek == semana } }
            }
            if (t[i] == "dia") {
                val (n, tam) = numero(t, i + 1) ?: if (t.getOrNull(i + 1) in setOf("primeiro", "1º", "1o")) 1 to 1 else continue
                if (n !in 1..31) continue
                val fim = i + tam
                val mes = if (t.getOrNull(fim + 1) == "de") meses.indexOf(t.getOrNull(fim + 2)) + 1 else 0
                usados += (if (t.getOrNull(i - 1) == "no") i - 1 else i)..(if (mes > 0) fim + 2 else fim)
                return { h ->
                    generateSequence(h) { it.plusDays(1) }.take(366 * 4 + 1)
                        .firstOrNull { it.dayOfMonth == n && (mes == 0 || it.monthValue == mes) } ?: h
                }
            }
        }
        return null
    }

    private class Relogio(val faixa: IntRange, val hora: LocalTime, val exata: Boolean)

    private fun relogio(t: List<String>, i: Int, soltos: Boolean, usados: Set<Int>): Relogio? {
        // Início opcional: "às", "para as", "ao", "até as".
        var j = i
        if (t[j] in setOf("para", "pra", "ate") && t.getOrNull(j + 1) in setOf("as", "a", "o")) j++
        val prefixo = when (t[j]) {
            "as", "pras", "pelas", "ao", "a", "o", "pro" -> { j++; t[j - 1] }
            else -> null
        }
        if (j in usados) return null
        val p = t.getOrNull(j) ?: return null

        val especial = when {
            p == "meio-dia" -> 12 to 1
            p == "meia-noite" -> 0 to 1
            p == "meio" && t.getOrNull(j + 1) == "dia" -> 12 to 2
            p == "meia" && t.getOrNull(j + 1) == "noite" -> 0 to 2
            else -> null
        }
        if (especial != null) {
            var fim = j + especial.second - 1
            var min = 0
            if (t.getOrNull(fim + 1) == "e") minutos(t, fim + 2)?.let { (m, k) -> min = m; fim += 1 + k }
            return Relogio(i..fim, LocalTime.of(especial.first, min), true)
        }

        Regex("(\\d{1,2})(?::|h)(\\d{2})(?:h|min)?").matchEntire(p)?.let {
            val h = it.groupValues[1].toInt(); val m = it.groupValues[2].toInt()
            if (h > 23 || m > 59) return null
            val fim = if (t.getOrNull(j + 1) in setOf("hora", "horas")) j + 1 else j
            return Relogio(i..fim, LocalTime.of(h, m), it.groupValues[1].startsWith("0"))
        }
        Regex("(\\d{1,2})(?:h|hs|hrs)").matchEntire(p)?.let {
            val h = it.groupValues[1].toInt()
            if (h > 23) return null
            var fim = j; var min = 0
            if (t.getOrNull(j + 1) == "e") minutos(t, j + 2)?.let { (m, k) -> min = m; fim = j + 1 + k }
            return Relogio(i..fim, LocalTime.of(h, min), false)
        }

        val (n, tam) = numero(t, j) ?: return null
        // "quinze para as sete"
        if (n in 1..30 && t.getOrNull(j + tam) in setOf("para", "pra") && t.getOrNull(j + tam + 1) in setOf("as", "a", "o")) {
            numero(t, j + tam + 2)?.let { (h, k) ->
                if (h in 1..23) return Relogio(i..j + tam + 1 + k, LocalTime.of(h, 0).minusMinutes(n.toLong()), false)
            }
        }
        if (n > 23) return null
        var fim = j + tam - 1
        val temHoras = t.getOrNull(fim + 1) in setOf("hora", "horas")
        val prox = t.getOrNull(fim + 1)
        val seguido = prox == null || prox in podeSeguirHora
        val ok = temHoras || when (prefixo) {
            "as", "pras", "pelas" -> p[0].isDigit() || seguido
            "a" -> n == 1 && (prox == null || prox == "da" || prox == "e")
            else -> soltos
        }
        if (!ok) return null
        if (temHoras) fim++
        var min = 0
        if (t.getOrNull(fim + 1) == "e") minutos(t, fim + 2)?.let { (m, k) -> min = m; fim += 1 + k }
        else if (t.getOrNull(fim + 1)?.matches(Regex("[0-5]\\d")) == true) { min = t[fim + 1].toInt(); fim++ }
        if (t.getOrNull(fim + 1) in setOf("minuto", "minutos")) fim++
        if (t.getOrNull(fim + 1) == "em" && t.getOrNull(fim + 2) == "ponto") fim += 2
        return Relogio(i..fim, LocalTime.of(n, min), false)
    }

    private fun minutos(t: List<String>, i: Int): Pair<Int, Int>? =
        if (t.getOrNull(i) == "meia") 30 to 1 else numero(t, i)?.takeIf { it.first in 1..59 }
}
