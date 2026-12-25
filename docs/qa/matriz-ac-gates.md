# Matriz de Rastreabilidade — AC01–AC14 e G1–G9

**Data:** 2026-12-24  
**Revisão base (Git HEAD):** `24c6b3d` (`main`)  
**Fontes normativas:** [SPEC.md](../SPEC.md) §§10.2–10.4 · [qa/README.md](README.md) · [ROADMAP.md](../../ROADMAP.md) · [CONTRIBUTING.md](../../CONTRIBUTING.md)

> [!NOTE]
> Como o repositório está em `B01` (documentação inicial, sem wrapper Gradle nem código Android), todos os testes automatizados estão em **`NOT_RUN`**. Os itens que dependem de hardware físico, corpus PT-BR consentido ou assinatura humana estão explicitamente em **`BLOCKED`**.

## Legenda de estados

- `PASS`: reproduzido com evidência anexada.
- `FAIL`: divergência observada frente ao critério.
- `NOT_RUN`: ainda não executado (aguarda implementação/build do `Bxx`).
- `BLOCKED`: impedido por dependência externa ausente (hardware físico, corpus consentido, NDK/CMake ou assinatura humana).

## 1. Gates de qualidade do MVP (`G1–G9`)

| Gate | Critério / meta piloto (§10.2) | `Bxx` responsável | Tipo de teste | Estado atual | Comando / método de verificação | Evidência (atualizar até B10) |
|---|---|---|---|---|---|---|
| **G1** Captura | 10 sessões consecutivas de 180 s sem frames perdidos; duração ±100 ms; stop libera microfone ≤ 1 s | `B03` (reval. `B10`) | `instrumented` + `physical` | `BLOCKED` (sem aparelho físico conectado; sem build B03) | `.\gradlew.bat :app:connectedDebugAndroidTest` + ensaio físico em S25 Ultra e intermediário 6 GB | _Pendente_ |
| **G2** VAD | F1 frame ≥ 0,90 quieto; ≥ 0,80 moderado; MAE boundary de pausas ≥ 300 ms ≤ 150 ms | `B04` (reval. `B10`) | `unit` + `integrated` + `physical` | `BLOCKED` (sem corpus PT-BR consentido e sem aparelho físico) | `.\gradlew.bat :app:testDebugUnitTest` + runner benchmark M0 em corpus holdout | _Pendente_ |
| **G3** ASR | WER verbatim ≤ 20% quieto, ≤ 30% ruído moderado no holdout; reportar por condição | `B05` (reval. `B10`) | `integrated` + `physical` | `BLOCKED` (sem corpus PT-BR consentido, sem NDK/CMake e sem aparelho físico) | Runner benchmark M0 em modo avião (`release`) nos aparelhos alvo | _Pendente_ |
| **G4** Ritmo | MAE WPM global ≤ 10 palavras/min vs. anotação; P90 erro ≤ 20 | `B06` (reval. `B10`) | `unit` + `property` + `integrated` | `BLOCKED` (cálculo unitário `NOT_RUN`; validação contra anotação bloqueada sem corpus) | `.\gradlew.bat :app:testDebugUnitTest` (incl. fixture §5.2) + comparação com corpus holdout | _Pendente_ |
| **G5** Muletas | Precisão ≥ 0,80 e recall ≥ 0,65 por termo/contexto; F1 agregado reportado | `B06` (reval. `B10`) | `unit` + `integrated` | `BLOCKED` (regras unitárias `NOT_RUN`; precisão/recall bloqueados sem corpus anotado) | `.\gradlew.bat :app:testDebugUnitTest` + avaliação no corpus holdout | _Pendente_ |
| **G6** Timestamps | Erro mediano de âncora ≤ 250 ms e P90 ≤ 750 ms para eventos anotados | `B05` (reval. `B10`) | `integrated` + `physical` | `BLOCKED` (sem corpus PT-BR anotado e sem aparelho físico) | Runner benchmark M0 medindo apenas ocorrências alinhadas + cobertura | _Pendente_ |
| **G7** Desempenho | 3 min de áudio: pós-sessão p95 ≤ 90 s (S25 Ultra) e ≤ 180 s (intermediário 6 GB); pico RSS ≤ 600 MB; meta bateria ≤ 3% | `B05` (reval. `B10`) | `physical` | `BLOCKED` (sem aparelho físico, sem NDK/CMake e sem modelo instalado) | Execução `release` em modo avião medindo tempo p50/p95, RSS, temperatura e bateria | _Pendente_ |
| **G8** UI | Fluxo completo sem crash/ANR em 50 iterações; toque ≥ 48 dp, fonte 200% sem clipping e TalkBack | `B09` (reval. `B10`) | `instrumented` + `physical` | `NOT_RUN` (aguarda UI B02–B09) | `.\gradlew.bat :app:connectedDebugAndroidTest` + roteiro manual TalkBack/200% | _Pendente_ |
| **G9** Privacidade | 0 requisições externas em sessão offline; 0 áudio/transcrição em logcat; exclusão validada | `B07` / `B09` (reval. `B10`) | `integrated` + `instrumented` + `physical` | `NOT_RUN` (aguarda implementação B02/B05/B07/B09) | Inspeção de `logcat`, modo avião/proxy, backup e teste de exclusão + reinício | _Pendente_ |

### Gates futuros (fora do MVP — não bloqueiam alpha)

| Gate | Fase | Critério (§10.2) | Estado |
|---|---|---|---|
| **G10** F0 | V1.2 | Erro mediano ≤ 1 semitom vs. referência em frames vozeados | `NOT_RUN` (fora do MVP) |
| **G11** Ao vivo | V1.2 | Provisório p95 ≤ 2 s e erro WPM em janela ≤ 15 | `NOT_RUN` (fora do MVP) |

## 2. Critérios de aceite E2E (`AC01–AC14`)

| AC | Critério (Dado / quando / então, §10.4) | `Bxx` responsável | Tipo de teste | Estado atual | Comando / método de verificação | Evidência (atualizar até B10) |
|---|---|---|---|---|---|---|
| **AC01** | Instalação sem login e sem rede → iniciar acústico → sessão salva com métricas textuais indisponíveis | `B02` (UI), `B03` (fluxo), `B07` (persistência) | `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:testDebugUnitTest` + `.\gradlew.bat :app:connectedDebugAndroidTest` | _Pendente_ |
| **AC02** | Modelo válido + microfone concedido → gravação 180 s → relatório com duração, VAD, WPM se gates aceitos, qualidade e versão | `B08` (reval. `B10`) | `instrumented` + `physical` | `BLOCKED` (exige hardware físico com microfone e modelo validado) | `.\gradlew.bat :app:connectedDebugAndroidTest` + ensaio físico 180 s em modo avião | _Pendente_ |
| **AC03** | Pausa manual 30 s → retomar → timer ativo ignora tempo e nenhum falso silêncio é contado | `B03` (reval. `B06`/`B10`) | `unit` + `property` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:testDebugUnitTest` (incl. fixture §5.2) + teste instrumentado | _Pendente_ |
| **AC04** | Microfone negado/chamada/sair → captura não continua escondida; sessão interrompida oferece recuperação | `B03` (reval. `B10`) | `instrumented` + `physical` | `BLOCKED` (validação final de chamada/microfone exige aparelho físico) | `.\gradlew.bat :app:connectedDebugAndroidTest` + simulação física de interrupção | _Pendente_ |
| **AC05** | Modelo com hash divergente → não carrega; download descartado e retry explícito | `B05` (reval. `B10`) | `unit` + `integrated` | `NOT_RUN` | `.\gradlew.bat :app:testDebugUnitTest` (fixtures corrompidas) + teste integrado | _Pendente_ |
| **AC06** | Silêncio ou ruído extremo → não gerar fala ou recomendação artificial | `B04` / `B08` (reval. `B10`) | `unit` + `integrated` + `physical` | `NOT_RUN` (validação acústica física pendente) | `.\gradlew.bat :app:testDebugUnitTest` + teste integrado com WAV silêncio/ruído | _Pendente_ |
| **AC07** | Filler candidato selecionado → player busca trecho com margem; usuário confirma/rejeita e métricas recalculadas | `B08` (reval. `B10`) | `unit` + `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:testDebugUnitTest` + `.\gradlew.bat :app:connectedDebugAndroidTest` | _Pendente_ |
| **AC08** | Apagar sessão → registros, áudio, cache e jobs removidos; reinício não ressuscita histórico | `B07` / `B09` (reval. `B10`) | `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:connectedDebugAndroidTest` (incluindo interrupção e reinício) | _Pendente_ |
| **AC09** | Exportar resumo → preview e autorização; sem áudio/transcript padrão; schema válido e nenhuma rede automática | `B09` (reval. `B10`) | `unit` + `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:testDebugUnitTest` (schema JSON v1) + teste offline SAF | _Pendente_ |
| **AC10** | 3 sessões comparáveis → baseline mediana e tendência; mudar modelo → série separada ou reanálise explícita | `B09` (reval. `B10`) | `unit` + `property` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:testDebugUnitTest` + `.\gradlew.bat :app:connectedDebugAndroidTest` | _Pendente_ |
| **AC11** | Pulso 45 BPM → intervalos nominais 1333,33 ms, reduz movimento respeitado; stop interrompe pulso | `B03` (reval. `B10`) | `unit` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:testDebugUnitTest` + verificação visual em dispositivo/emulador | _Pendente_ |
| **AC12** | Falha na análise → áudio continua conforme retenção escolhida ou descartável; relatório acústico não rotula erro como zero | `B08` (reval. `B10`) | `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:testDebugUnitTest` + teste integrado com fake ASR em falha | _Pendente_ |
| **AC13** | Sem integrações/relógio → todas as funções MVP passam | `B09` (reval. `B10`) | `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest` | _Pendente_ |
| **AC14** | APK release instalável e assinado pelo proprietário; build, lint, testes verdes, SBOM, changelog, licença verificada e gates anexados | `B10` + proprietário | `physical` + auditoria humana | `BLOCKED` (exige assinatura humana do proprietário, build B02–B09 e gates anexados) | `.\gradlew.bat :app:assembleRelease` + assinatura humana + checklist SBOM/16 KB/ABIs | _Pendente_ |

## 3. Modelo de registro por execução (para `B02–B10`)

Cada evidência anexada deve conter:

- **ID (AC/G):**
- **Unidade (`Bxx`):**
- **SHA base:**
- **Dispositivo e SO:**
- **Versão do modelo:**
- **Pré-condição:**
- **Passos executados:**
- **Esperado:**
- **Observado:**
- **Evidência redigida (sem áudio/texto pessoal):**
- **Responsável:**
- **Estado:** (`PASS` / `FAIL` / `NOT_RUN` / `BLOCKED`)

## 4. Resumo de bloqueios atuais

1. **Hardware físico ausente:** nenhum dispositivo conectado (`adb devices -l` vazio). Bloqueia `G1`, `G2`, `G3`, `G6`, `G7`, `AC02` e parte física de `AC04`.
2. **Corpus PT-BR consentido ausente:** necessário com dupla anotação (dev/holdout por falante) para `G2`, `G3`, `G4`, `G5` e `G6`.
3. **Toolchain nativa ausente:** `NDK` e `CMake` não instalados no SDK local. Necessário antes de `B05` (`whisper.cpp` JNI).
4. **Assinatura humana pendente:** `AC14` requer chave de assinatura mantida pelo proprietário (Rafael), SBOM, changelog e verificação de licenças/16 KB.
