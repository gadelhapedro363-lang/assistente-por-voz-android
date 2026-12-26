package br.assistente.voz

data class Contato(val nome: String, val numero: String, val tipo: String = "", val principal: Boolean = false)

object Contatos {
    sealed class Resultado {
        data class Unico(val contato: Contato) : Resultado()
        data class Varios(val opcoes: List<Contato>) : Resultado()
        object Nenhum : Resultado()
    }

    /** Só devolve Unico quando o nome falado é exatamente o do contato; senão, quem escolhe é a pessoa. */
    fun procurar(nome: String, lista: List<Contato>): Resultado {
        val busca = palavras(nome)
        if (busca.isEmpty()) return Resultado.Nenhum
        val unicos = lista.sortedByDescending { it.principal }
            .distinctBy { normalizar(it.nome) to it.numero.filter(Char::isDigit).takeLast(8) }

        val exatos = unicos.filter { palavras(it.nome) == busca }
        val parciais = unicos.filter { c -> palavras(c.nome).let { p -> busca.all(p::contains) } }
        // Há "Maria" e "Maria Silva": falar "Maria" é ambíguo só se não houver uma "Maria" exata.
        if (exatos.isNotEmpty()) {
            exatos.singleOrNull()?.let { return Resultado.Unico(it) }
            exatos.filter { it.principal }.singleOrNull()?.let { return Resultado.Unico(it) }
            return Resultado.Varios(exatos.take(6))
        }
        if (parciais.isNotEmpty()) return Resultado.Varios(parciais.take(6))
        val parecidos = unicos.filter { c ->
            palavras(c.nome).let { p -> busca.all { b -> p.any { parecida(b, it) } } }
        }
        return if (parecidos.isEmpty()) Resultado.Nenhum else Resultado.Varios(parecidos.take(6))
    }

    private val separador = Regex("[^a-z0-9]+")
    private fun palavras(s: String) = normalizar(s).split(separador).filter { it.isNotEmpty() }

    /** Iguais, começo igual, ou uma letra de diferença (Taís/Thaís, Luiz/Luis). */
    private fun parecida(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length >= 3 && b.startsWith(a)) return true
        if (minOf(a.length, b.length) < 4 || kotlin.math.abs(a.length - b.length) > 1) return false
        var ini = 0
        while (ini < minOf(a.length, b.length) && a[ini] == b[ini]) ini++
        var fim = 0
        while (fim < minOf(a.length, b.length) - ini && a[a.length - 1 - fim] == b[b.length - 1 - fim]) fim++
        return maxOf(a.length, b.length) - ini - fim <= 1
    }
}
