package br.assistente.voz

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class LogicaTest {
    // sábado, 10h
    private val agora = LocalDateTime.of(2026, 12, 26, 10, 0, 20)
    private fun i(s: String) = Interprete.interpretar(s, agora)
    private fun em(mes: Int, dia: Int, h: Int, m: Int = 0) = LocalDateTime.of(if (mes == 12) 2026 else 2027, mes, dia, h, m)
    private fun lembra(frase: String, texto: String, quando: LocalDateTime) =
        assertEquals(frase, Comando.Lembrete(texto, quando), i(frase))

    @Test fun ligar() {
        assertEquals(Comando.Ligar("Maria"), i("Ligar para Maria"))
        assertEquals(Comando.Ligar("João Silva"), i("liga pro João Silva, por favor"))
        assertEquals(Comando.Ligar("mãe"), i("Por favor, ligue para a mãe agora"))
    }

    @Test fun alarmes() {
        for (f in listOf("alarme às 6 e meia", "alarme às seis e meia", "criar alarme para as 6:30", "me acorde às 6h30", "alarme 6 30", "alarme amanhã às 6:30 da manhã"))
            assertEquals(f, Comando.Alarme(6, 30), i(f))
        assertEquals(Comando.Alarme(6, 45), i("alarme quinze para as sete"))
        assertEquals(Comando.Alarme(18, 0), i("liga o alarme às 6 da tarde"))
        assertEquals(Comando.Alarme(7, 0), i("despertador às 7 horas"))
        assertEquals(Comando.Alarme(12, 30), i("alarme ao meio-dia e meia"))
        assertEquals(Comando.Alarme(0, 0), i("alarme à meia-noite"))
        assertEquals(Comando.Alarme(21, 25), i("alarme às vinte e uma e vinte e cinco"))
        assertEquals(Comando.Alarme(10, 21), i("alarme daqui a 20 minutos"))
        assertEquals(Comando.AlarmeLonge, i("alarme segunda-feira às 7"))
        assertEquals(Comando.FaltaHora("criar alarme"), i("criar alarme"))
    }

    @Test fun lembretes() {
        lembra("Me lembre de pagar a luz amanhã às 9", "Pagar a luz", em(12, 27, 9))
        lembra("me lembra amanhã às nove horas de pagar a luz", "Pagar a luz", em(12, 27, 9))
        lembra("criar um lembrete para ligar pro banco segunda-feira às 14:30", "Ligar pro banco", em(12, 28, 14, 30))
        lembra("me lembre de tomar remédio às 8 da noite", "Tomar remédio", em(12, 26, 20))
        lembra("me lembre de tomar água daqui a uma hora e meia", "Tomar água", em(12, 26, 11, 30).withSecond(20))
        lembra("me avise em meia hora de tirar o bolo", "Tirar o bolo", em(12, 26, 10, 30).withSecond(20))
        lembra("lembrete dentista dia 5 de janeiro às 15h", "Dentista", em(1, 5, 15))
        lembra("me lembre de levar as duas bolsas às 11", "Levar as duas bolsas", em(12, 26, 11))
        lembra("me lembre de ir a uma reunião às 16h", "Ir a uma reunião", em(12, 26, 16))
        lembra("me lembre de pedir a segunda via amanhã às 10", "Pedir a segunda via", em(12, 27, 10))
        lembra("me lembre de mandar mensagem para o João às 18h", "Mandar mensagem para o João", em(12, 26, 18))
        lembra("me lembre de sair depois de amanhã às 7 da manhã", "Sair", em(12, 28, 7))
    }

    @Test fun horaAmbiguaOuPassada() {
        lembra("me lembre de sair às 3", "Sair", em(12, 26, 15))
        lembra("me lembre de sair amanhã às 3", "Sair", em(12, 27, 15))
        lembra("me lembre de sair às 3 da manhã", "Sair", em(12, 27, 3))
        lembra("me lembre de sair às 9 da manhã", "Sair", em(12, 27, 9))
        assertEquals(Comando.HorarioPassado, i("me lembre de sair hoje às 9 da manhã"))
        assertEquals(Comando.FaltaHora("me lembre de pagar a luz"), i("me lembre de pagar a luz"))
        assertEquals(Comando.FaltaHora("me lembre de pagar a luz amanhã"), i("me lembre de pagar a luz amanhã"))
    }

    @Test fun mensagensEResumo() {
        assertEquals(Comando.QuemMandou, i("quem me mandou mensagem?"))
        assertEquals(Comando.QuemMandou, i("me avise quem mandou mensagem"))
        assertEquals(Comando.Resumo, i("me dá o resumo do dia"))
        assertTrue(i("que dia bonito") is Comando.Desconhecido)
        assertTrue(i("") is Comando.Desconhecido)
    }

    @Test fun comInteligenciaPerguntasLivresNaoViramComando() {
        fun ia(s: String) = Interprete.interpretar(s, agora, ia = true)
        for (f in listOf("quem escreveu Dom Casmurro", "faz um resumo do livro O Cortiço", "como chama o presidente da França",
            "escreva uma mensagem de feliz aniversário para minha mãe", "o que foi o acordo de Paris", "qual a mensagem principal do filme Cidade de Deus"))
            assertTrue(f, ia(f) is Comando.Desconhecido)
        assertEquals(Comando.QuemMandou, ia("quem me mandou mensagem hoje"))
        assertEquals(Comando.Resumo, ia("resumo do dia"))
        assertEquals(Comando.Ligar("Maria"), ia("ligar para Maria"))
        assertEquals(Comando.PedidoDeEnvio, ia("mande uma mensagem para o João no WhatsApp"))
    }

    @Test fun agendaEEmail() {
        val hoje = agora.toLocalDate()
        for (f in listOf("minha agenda", "o que eu tenho hoje", "qual é a minha agenda de hoje", "o que tenho na agenda hoje?")) assertEquals(f, Comando.VerAgenda(hoje), i(f))
        for (f in listOf("o que tenho amanhã", "agenda de amanhã", "tenho algum compromisso amanhã?")) assertEquals(f, Comando.VerAgenda(hoje.plusDays(1)), i(f))
        assertEquals(Comando.VerAgenda(hoje.plusDays(2)), i("agenda de segunda-feira"))
        assertEquals(Comando.VerAgenda(hoje, 7), i("agenda da semana"))
        assertEquals(Comando.VerAgenda(hoje, 7), i("próximos compromissos"))
        fun marca(f: String, texto: String, q: LocalDateTime) = assertEquals(f, Comando.Compromisso(texto, q), i(f))
        marca("marque dentista amanhã às 15h", "Dentista", em(12, 27, 15))
        marca("marcar uma reunião com a Ana segunda-feira às 10 da manhã", "Reunião com a Ana", em(12, 28, 10))
        marca("agenda dentista amanhã às 15h", "Dentista", em(12, 27, 15))
        marca("coloque na minha agenda almoço com João amanhã ao meio-dia", "Almoço com João", em(12, 27, 12))
        marca("anote na agenda às 18h buscar o bolo", "Buscar o bolo", em(12, 26, 18))
        marca("marque um compromisso amanhã às 9", "Compromisso", em(12, 27, 9))
        assertEquals(Comando.FaltaHora("marque dentista amanhã", agenda = true), i("marque dentista amanhã"))
        marca("marque dentista amanhã às 15h", "Dentista", em(12, 27, 15))
        for (f in listOf("apague o compromisso de amanhã", "desmarque a reunião")) assertEquals(f, Comando.MudarAgenda, i(f))
        for (f in listOf("tenho e-mail novo?", "ler meus e-mails", "quem me mandou email", "gmail")) assertEquals(f, Comando.VerEmails, i(f))
        assertEquals(Comando.PedidoDeEnvio, i("envie um e-mail para o João"))
        lembra("me lembre de marcar consulta amanhã às 9", "Marcar consulta", em(12, 27, 9))
        lembra("me lembre de responder o e-mail da Ana às 18h", "Responder o e-mail da Ana", em(12, 26, 18))
        assertEquals(Comando.Alarme(6, 30), i("marque um alarme às 6 e meia"))
        assertTrue(Interprete.interpretar("marca de carro mais vendida no Brasil", agora, ia = true) is Comando.Desconhecido)
        assertTrue(Interprete.interpretar("escreva um e-mail pedindo férias para meu chefe", agora, ia = true) is Comando.Desconhecido)
    }

    @Test fun nuncaEnvia() {
        assertEquals(Comando.PedidoDeEnvio, i("mande uma mensagem para o João"))
        assertEquals(Comando.PedidoDeEnvio, i("responde a Maria no WhatsApp"))
    }

    @Test fun contatos() {
        val maria = Contato("Maria", "11 99999-0001")
        val silva = Contato("Maria Silva", "11 99999-0002")
        val thais = Contato("Thaís", "11 99999-0003")
        val lista = listOf(maria, silva, thais, maria.copy(numero = "+55 11 99999-0001"))
        assertEquals(Contatos.Resultado.Unico(maria), Contatos.procurar("maria", lista))
        assertEquals(Contatos.Resultado.Varios(listOf(silva)), Contatos.procurar("Silva", lista))
        assertEquals(Contatos.Resultado.Varios(listOf(thais)), Contatos.procurar("Tais", lista))
        assertEquals(Contatos.Resultado.Nenhum, Contatos.procurar("Pedro", lista))
        val dois = listOf(maria, maria.copy(numero = "1133330000"))
        assertEquals(Contatos.Resultado.Varios(dois), Contatos.procurar("Maria", dois))
    }

    @Test fun remetentes() {
        assertEquals("João", Textos.limparRemetente("João (3 mensagens)", false))
        assertEquals("Ana no grupo Família", Textos.limparRemetente("Família (2 mensagens): Ana", true))
        for (t in listOf(null, "", "WhatsApp", "Você", "5 novas mensagens")) assertNull(t, Textos.limparRemetente(t, false))
    }

    @Test fun textoDoResumo() {
        val m = Mensagem("João", "WhatsApp", agora)
        assertEquals(
            "Lembretes de hoje: 9h30, Dentista.\nMandaram mensagem: João, 2 mensagens no WhatsApp.",
            Textos.resumo(listOf(Lembrete(1, "Dentista", em(12, 26, 9, 30))), listOf(m, m))
        )
        assertEquals("Nenhum lembrete para hoje.\nNenhuma mensagem desde ontem à noite.", Textos.resumo(emptyList(), emptyList()))
    }
}
