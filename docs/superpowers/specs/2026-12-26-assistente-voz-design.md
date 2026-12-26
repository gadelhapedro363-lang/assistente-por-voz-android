# Assistente por voz (Android) - desenho da versão 1

**Para quê:** uso pessoal; resolver tarefas do dia falando, a partir de um widget de microfone.

## O que faz
- **Widget:** toque abre uma janela que ouve (Android não deixa o widget gravar).
- **Ligar:** nome único e exato liga direto; parecidos ou parciais, pergunta qual.
- **Alarmes:** criados no app Relógio do celular.
- **Lembretes:** guardados no app; notificação na hora; sobrevivem a reiniciar.
- **Mensagens:** fala "Mensagem de João" ao chegar; só o nome, nunca o conteúdo; pode desligar.
- **Resumo às 7h:** notificação com lembretes do dia e quem escreveu desde as 19h de ontem, com botão Ouvir.

## Regras que não podem ser quebradas
- Nunca enviar nem responder mensagens (WhatsApp ou outro). Sem permissão de SMS, sem acessibilidade, sem ações de resposta de notificação.
- Sem permissão de INTERNET. O conteúdo das mensagens não é lido nem guardado.

## Abordagens
- **A. Frases prontas (escolhida pelo usuário):** sem mensalidade, nada vai para IA; exige frases conhecidas.
- **B. IA:** fala livre, mas paga por uso e envia dados a terceiros. Fica para depois, com os rascunhos.

## Fora da versão 1
Gmail, rascunhos de publicações e anúncios, IA.

## Decisões de quem constrói
Kotlin, Android 8+ (minSdk 26), telas nativas sem bibliotecas; caixa de texto como alternativa à voz; não fala com o celular no silencioso nem em ligação; nomes guardados por 48h; APK publicado em Releases; chave de assinatura fixa, fora do repositório (segredos do GitHub), para permitir atualizar sem desinstalar.
