# Meu Assistente

Assistente por voz pessoal para Android, com widget de microfone. A chave que assina o app não fica aqui: ela entra pelos segredos do GitHub (veja o fim desta página).

## Instalar no POCO X7 Pro (HyperOS)
1. No celular, abra este repositório no navegador e entre na sua conta do GitHub.
2. Toque em **Releases** e baixe **MeuAssistente.apk** da versão mais recente.
3. Abra o arquivo. Se o celular pedir, permita instalar apps dessa fonte.
4. Abra **Meu Assistente** e toque em cada item da seção **Faltam ajustes**. Eles somem conforme ficam prontos.
   - Se o acesso às notificações aparecer bloqueado, tente ligá-lo uma vez, volte ao app e toque em **Apareceu "configuração restrita"?**.
   - **Bateria sem restrições** e **Início automático** evitam que o HyperOS feche o app e atrase lembretes e o resumo.
5. Toque em **Colocar o microfone na tela inicial**. Estique o widget para os lados para virar uma barra.

Os nomes dos menus podem mudar um pouco conforme a versão do HyperOS.

### Se o Play Protect bloquear
Ele barra apps baixados da internet que pedem acesso às notificações. Use **MeuAssistente-leve.apk**: faz ligações, alarmes, lembretes e o resumo, mas não avisa quem mandou mensagem. A completa instala por cima dela sem perder os lembretes.

## O que dizer
| Pedido | Exemplo |
|---|---|
| Ligar | "Ligar para Maria" |
| Alarme (próximas 24 horas) | "Alarme às 6 e meia", "me acorde às 7" |
| Lembrete | "Me lembre de pagar a luz amanhã às 9", "me lembre em 20 minutos de tirar o bolo" |
| Agenda | "O que tenho amanhã?", "agenda da semana", "marque dentista amanhã às 15h" |
| Gmail | "Tenho e-mail novo?" |
| Mensagens | "Quem me mandou mensagem?" |
| Resumo | "Resumo" (também chega sozinho às 7h) |

Se o nome falado não for exatamente o do contato, o app mostra as opções e espera você tocar.

## Privacidade
- Não envia nem responde mensagens. Não tem permissão de SMS nem de acessibilidade. A internet serve para baixar a atualização do próprio app e, se você ligar, para a inteligência e para ler o Gmail. Um teste automático confere isso a cada versão.
- Das notificações, usa só o nome de quem escreveu. Guarda nome, aplicativo e horário por 48 horas, apenas no celular.
- Agenda (opcional): lê e marca compromissos na agenda do próprio celular. Não muda nem apaga nada.
- Gmail (opcional): lê só remetente e assunto dos não lidos dos últimos 3 dias, direto do Google, sem marcar como lido e sem enviar nada. Usa uma *senha de app*, que fica cifrada no celular. Essa senha, em si, daria acesso à caixa inteira; por isso nunca a compartilhe, e cancele em `myaccount.google.com/apppasswords` se perder o celular.
- Nada da agenda nem do Gmail vai para a inteligência.
- A voz vira texto pelo reconhecimento do próprio celular (normalmente do Google), que pode usar a internet.

## Inteligência (opcional)
Com ela ligada, o que não é uma frase pronta vai para o Claude, da Anthropic: conversa livre, pesquisa na internet, rascunhos e ações como criar lembretes. Você cola a sua chave de `platform.claude.com` no app; ela fica cifrada no celular e **nunca** deve ser colocada neste repositório.
- É pago por uso na sua conta da Anthropic. O app mostra uma estimativa do gasto do mês.
- O texto do pedido e, quando ele precisar, seus lembretes e o nome de quem mandou mensagem vão para a Anthropic. A lista de contatos não vai.
- Ele não consegue enviar mensagens, e ligações sempre esperam o seu toque.

## Limites
- Se o WhatsApp esconder o nome na notificação, o app não consegue saber quem escreveu.
- No modo silencioso ou vibrar, e durante ligações, ele não fala; o nome continua no resumo.

## Atualizar
Ao abrir, o app procura uma versão nova em Releases e pergunta se você quer atualizar. Na primeira vez, o Android pede para permitir que o Meu Assistente instale apps.

Isso só funciona se o repositório for público, porque o app não carrega nenhuma senha do GitHub.

## Chave de assinatura
O GitHub só publica o APK quando existem dois segredos em **Settings > Secrets and variables > Actions**:
- `ASSINATURA_BASE64`: o arquivo da chave (`.p12`) convertido em base64
- `ASSINATURA_SENHA`: a senha da chave

Guarde uma cópia da chave em lugar seguro. Sem ela, uma versão nova só instala depois de desinstalar a antiga.

Letra: Gabarito, da Naipe Foundry, licença OFL em `licencas/`.
