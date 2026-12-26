# Assistente por voz - Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** APK pessoal com widget de microfone que entende frases prontas em português.
**Architecture:** lógica pura em Kotlin (testada com JUnit) e uma camada Android fina (testada com Robolectric).
**Tech Stack:** Kotlin, Gradle/AGP, JUnit4, Robolectric, GitHub Actions.
**Spec:** docs/superpowers/specs/2026-12-26-assistente-voz-design.md

## Global Constraints
- minSdk 26; pacote `br.assistente.voz`; textos em português.
- Proibido: permissões INTERNET, SEND_SMS e acessibilidade; `RemoteInput`; ler o texto das notificações.

## Review Focus
- Hora por extenso ou em dígitos ("seis e meia", "6:30", "18h30"): mesmo resultado (Task 1).
- Hora que já passou hoje: lembrete vai para amanhã (Task 1).
- Dois contatos parecidos: perguntar, nunca chutar (Task 1).
- Notificações de resumo de grupo ou do próprio usuário: ignorar (Task 2).
- Celular reiniciado: lembretes e resumo continuam (Task 2).

### Task 1: Lógica
Files: `Interprete.kt`, `Contatos.kt`, `Textos.kt` + testes.
- [x] `Interprete.interpretar(texto: String, agora: LocalDateTime): Comando` (Ligar, Alarme, Lembrete, LembreteSemHora, QuemMandou, Resumo, Desconhecido)
- [x] `Contatos.procurar(nome, lista): Resultado` (Unico, Varios, Nenhum)
- [x] `Textos.limparRemetente(titulo)`, `Textos.resumo(lembretes, mensagens)`
### Task 2: Android
Files: `Dados.kt`, `Agenda.kt`, `Receptores.kt`, `OuvinteNotificacoes.kt`, `Voz.kt`, `VozActivity.kt`, `MainActivity.kt`, `WidgetMicrofone.kt`, manifesto + testes Robolectric.
- [x] Teste do manifesto e do código-fonte provando as proibições
- [x] Telas, agendamento, ouvinte e widget
### Task 3: Entrega
- [x] `.github/workflows/apk.yml`: testes, APK assinado, publicação em Releases
- [x] `README.md` com instalação passo a passo
