package br.assistente.voz

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.Charset
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class Email(val de: String, val assunto: String)
data class Caixa(val total: Int, val recentes: List<Email>)

/**
 * Lê no Gmail só o remetente e o assunto dos não lidos. A caixa é aberta em modo de leitura (EXAMINE):
 * nada é marcado como lido, alterado ou enviado. Chamar fora da tela principal.
 */
object Correio {
    private const val SERVIDOR = "imap.gmail.com"
    private const val PORTA = 993
    private const val MAXIMO = 5
    private const val BUSCA = "in:inbox is:unread newer_than:3d -category:promotions -category:social -category:forums"

    class Falha(val aviso: String) : IOException(aviso)
    class Conexao(val entrada: InputStream, val saida: OutputStream, private val fechar: () -> Unit) : Closeable { override fun close() = fechar() }

    /** Trocado nos testes. */
    var conectar: () -> Conexao = {
        val base = Socket()
        try {
            base.connect(InetSocketAddress(SERVIDOR, PORTA), 10_000)
            val s = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(base, SERVIDOR, PORTA, true) as SSLSocket
            s.soTimeout = 15_000
            // Sem isto o Android aceitaria um certificado válido de outro endereço.
            s.sslParameters = s.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            s.startHandshake()
            Conexao(s.inputStream.buffered(), s.outputStream) { s.close() }
        } catch (e: Exception) { runCatching { base.close() }; throw e }
    }

    /** A senha de app tem 16 letras; recusar o resto evita guardar por engano a senha da conta. */
    fun limparSenha(s: String): String? = s.filterNot { it.isWhitespace() || it == '\u00a0' }.lowercase().takeIf { it.matches(Regex("[a-z]{16}")) }

    fun enderecoValido(s: String) = s.matches(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"))

    fun ler(endereco: String, senha: String): Caixa {
        require(enderecoValido(endereco) && limparSenha(senha) == senha)
        try {
            conectar().use { c ->
                val s = Sessao(c)
                s.linha() // saudação
                s.pedir("LOGIN \"$endereco\" \"$senha\"") { Falha("O Gmail não aceitou o e-mail ou a senha de app. Confira na tela inicial do app.") }
                s.pedir("EXAMINE INBOX")
                val ids = s.pedir("UID SEARCH X-GM-RAW \"$BUSCA\"").filter { it.texto.startsWith("* SEARCH") }
                    .flatMap { it.texto.removePrefix("* SEARCH").trim().split(" ") }.mapNotNull { it.toLongOrNull() }.sortedDescending()
                val ultimos = ids.take(MAXIMO)
                val emails = if (ultimos.isEmpty()) emptyList() else
                    s.pedir("UID FETCH ${ultimos.joinToString(",")} (UID BODY.PEEK[HEADER.FIELDS (FROM SUBJECT)])").mapNotNull { l ->
                        val uid = Regex("UID (\\d+)").find(l.texto)?.groupValues?.get(1)?.toLong() ?: return@mapNotNull null
                        l.anexo?.let { uid to cabecalho(it) }
                    }.sortedByDescending { it.first }.map { it.second }
                runCatching { s.pedir("LOGOUT") }
                return Caixa(ids.size, emails)
            }
        } catch (e: Falha) { throw e } catch (e: IOException) { throw Falha("Não consegui falar com o Gmail. Confira a internet.") }
    }

    private class Linha(val texto: String, val anexo: String?)

    private class Sessao(private val c: Conexao) {
        private var n = 0

        fun pedir(comando: String, recusa: () -> Falha = { Falha("O Gmail não respondeu como esperado. Tente mais tarde.") }): List<Linha> {
            val marca = "a${++n}"
            c.saida.write("$marca $comando\r\n".toByteArray()); c.saida.flush()
            val linhas = mutableListOf<Linha>()
            while (true) {
                val l = linha()
                if (l.texto.startsWith("$marca ")) { if (l.texto.startsWith("$marca OK")) return linhas else throw recusa() }
                linhas += l
            }
        }

        /** Uma resposta; quando termina em {n}, os n bytes seguintes são o anexo e a resposta continua depois deles. */
        fun linha(): Linha {
            val texto = StringBuilder()
            var anexo: String? = null
            while (true) {
                val parte = crua()
                texto.append(parte)
                val tam = Regex("\\{(\\d{1,9})\\}$").find(parte)?.groupValues?.get(1)?.toInt() ?: return Linha(texto.toString(), anexo)
                if (tam > 200_000) throw IOException("resposta grande demais")
                val b = ByteArray(tam)
                var lido = 0
                while (lido < tam) { val k = c.entrada.read(b, lido, tam - lido); if (k < 0) throw IOException("conexão encerrada"); lido += k }
                anexo = String(b)
            }
        }

        private fun crua(): String {
            val b = ByteArrayOutputStream()
            while (true) {
                val x = c.entrada.read()
                if (x < 0) throw IOException("conexão encerrada")
                if (x == '\n'.code) return b.toString("UTF-8").trimEnd('\r')
                if (b.size() > 200_000) throw IOException("linha grande demais")
                b.write(x)
            }
        }
    }

    fun cabecalho(bruto: String): Email {
        val campos = bruto.replace(Regex("\\r?\\n[ \\t]+"), " ").lines().filter { ':' in it }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        val de = campos["from"].orEmpty()
        val nome = decodificar(de.substringBefore('<').trim().trim('"').replace("\\\"", "\"")).trim().trim('"')
        val endereco = de.substringAfter('<', de).substringBefore('>')
        return Email(nome.ifEmpty { endereco }.ifEmpty { "remetente desconhecido" }, decodificar(campos["subject"].orEmpty()).trim())
    }

    /** Acentos em cabeçalhos chegam como =?UTF-8?B?...?=. Trechos vizinhos são juntados, pois podem cortar uma letra ao meio. */
    fun decodificar(s: String): String {
        val saida = StringBuilder()
        var pos = 0
        var pendente = ByteArray(0)
        var conjunto = ""
        fun soltar() {
            if (pendente.isNotEmpty()) saida.append(String(pendente, runCatching { Charset.forName(conjunto) }.getOrDefault(Charsets.UTF_8)))
            pendente = ByteArray(0)
        }
        for (m in Regex("=\\?([^?*]+)(?:\\*[^?]*)?\\?([bBqQ])\\?([^?]*)\\?=").findAll(s)) {
            val meio = s.substring(pos, m.range.first)
            val (cs, tipo, dado) = m.destructured
            if (pos == 0 || meio.isNotBlank()) { soltar(); saida.append(meio) }
            if (!cs.equals(conjunto, true)) soltar()
            conjunto = cs
            pendente += if (tipo.equals("b", true)) runCatching { Base64.decode(dado, Base64.DEFAULT) }.getOrDefault(ByteArray(0)) else deQ(dado)
            pos = m.range.last + 1
        }
        soltar()
        return saida.append(s.substring(pos)).toString()
    }

    private fun deQ(d: String): ByteArray {
        val b = ByteArrayOutputStream()
        var i = 0
        while (i < d.length) {
            val hex = if (d[i] == '=' && i + 2 < d.length) d.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) { b.write(hex); i += 3 }
            else { b.write(if (d[i] == '_') ' '.code else d[i].code); i++ }
        }
        return b.toByteArray()
    }
}
