# Matriz de Rastreabilidade — AC01–AC14 e G1–G9

**Data:** 24/12/2026  
**Versão:** `0.1.0-alpha.1`  
**Revisão base (Git HEAD):** `9f2bc32` (`main`)  
**Fontes normativas:** [SPEC.md](../SPEC.md) §§10.2–10.4 · [qa/README.md](README.md) · [ROADMAP.md](../../ROADMAP.md) · [CONTRIBUTING.md](../../CONTRIBUTING.md) · [SBOM](../audit/sbom-0.1.0-alpha.1.md)

> [!IMPORTANT]
> Os **testes unitários automatizados** estão **`PASS` em todos os 11 módulos** (`:app` em `standard` e `offline`, `:core:domain`, `:core:metrics`, `:core:audio`, `:core:asr`, `:core:storage`, `:feature:onboarding`, `:feature:session`, `:feature:report`, `:feature:history`, `:feature:settings`), e a **auditoria independente Claude Opus 5.6 High** em `9f2bc32` foi **`APROVADO`**.  
> Tudo que depende de **aparelho físico**, **corpus PT-BR consentido**, **NDK/CMake**, **piloto com 20 pessoas** ou **assinatura humana de release** permanece explicitamente **`BLOCKED`** — nenhum item externo foi marcado como `PASS`.

## Legenda de estados

- `PASS`: reproduzido com evidência anexada.
- `FAIL`: divergência observada frente ao critério.
- `NOT_RUN`: ainda não executado (aguarda teste instrumentado/manual em dispositivo ou emulador).
- `BLOCKED`: impedido por dependência externa ausente (aparelho físico, corpus PT-BR consentido, NDK/CMake, piloto 20 pessoas ou assinatura humana).

## 1. Gates de qualidade do MVP (`G1–G9`)

| Gate | Critério / meta piloto (§10.2) | `Bxx` responsável | Tipo de teste | Estado atual | Comando / método de verificação | Evidência atual (`0.1.0-alpha.1`) |
|---|---|---|---|---|---|---|
| **G1** Captura | 10 sessões consecutivas de 180 s sem frames perdidos; duração ±100 ms; stop libera microfone ≤ 1 s | `B03` (reval. `B10`) | `instrumented` + `physical` | `BLOCKED` | `.\gradlew.bat :app:connectedDebugAndroidTest` + ensaio físico | Lógica de controlador/lifecycle validada em `:core:audio` (`SessionControllerTest`); **ensaio físico bloqueado** (sem aparelho conectado). |
| **G2** VAD | F1 frame ≥ 0,90 quieto; ≥ 0,80 moderado; MAE boundary de pausas ≥ 300 ms ≤ 150 ms | `B04` (reval. `B10`) | `unit` + `integrated` + `physical` | `BLOCKED` | `.\gradlew.bat :core:audio:testDebugUnitTest` + runner benchmark M0 | Heurística e regressões unitárias `PASS` em `:core:audio` (`EnergyVoiceDetectorTest`); **F1/MAE bloqueados** (sem corpus PT-BR consentido e sem aparelho físico). |
| **G3** ASR | WER verbatim ≤ 20% quieto, ≤ 30% ruído moderado no holdout; reportar por condição | `B05` (reval. `B10`) | `integrated` + `physical` | `BLOCKED` | Runner benchmark M0 em modo avião (`release`) | Sem `whisper.cpp`/pesos empacotados, sem NDK/CMake, sem corpus PT-BR consentido e sem aparelho físico. |
| **G4** Ritmo | MAE WPM global ≤ 10 palavras/min vs. anotação; P90 erro ≤ 20 | `B06` (reval. `B10`) | `unit` + `property` + `integrated` | `BLOCKED` | `.\gradlew.bat :core:metrics:test` + comparação com corpus holdout | Cálculo unitário `PASS` em `:core:metrics` (incl. `SpecFixture52Test`, `MetricsPropertyTest`, `MetricsEdgeCasesTest`) + auditoria `9f2bc32` `APROVADO`; **validação contra anotação bloqueada** sem corpus. |
| **G5** Muletas | Precisão ≥ 0,80 e recall ≥ 0,65 por termo/contexto; F1 agregado reportado | `B06` (reval. `B10`) | `unit` + `integrated` | `BLOCKED` | `.\gradlew.bat :core:metrics:test` + avaliação no corpus holdout | Regras unitárias `PASS` em `:core:metrics`; **precisão/recall bloqueados** sem corpus anotado. |
| **G6** Timestamps | Erro mediano de âncora ≤ 250 ms e P90 ≤ 750 ms para eventos anotados | `B05` (reval. `B10`) | `integrated` + `physical` | `BLOCKED` | Runner benchmark M0 medindo apenas ocorrências alinhadas + cobertura | Sem corpus PT-BR anotado, sem ASR nativo e sem aparelho físico. |
| **G7** Desempenho | 3 min de áudio: pós-sessão p95 ≤ 90 s (S25 Ultra) e ≤ 180 s (intermediário 6 GB); pico RSS ≤ 600 MB; meta bateria ≤ 3% | `B05` (reval. `B10`) | `physical` | `BLOCKED` | Execução `release` em modo avião medindo tempo p50/p95, RSS e bateria | Sem aparelho físico, sem NDK/CMake e sem modelo instalado. |
| **G8** UI | Fluxo completo sem crash/ANR em 50 iterações; toque ≥ 48 dp, fonte 200% sem clipping e TalkBack | `B09` (reval. `B10`) | `instrumented` + `physical` | `NOT_RUN` | `.\gradlew.bat :app:connectedDebugAndroidTest` + roteiro manual TalkBack/200% | Testes unitários de estado de UI `PASS` em `:feature:onboarding`, `:feature:session`, `:feature:report`, `:feature:history`, `:feature:settings`; falta execução instrumentada/visual e 50 iterações em aparelho. |
| **G9** Privacidade | 0 requisições externas em sessão offline; 0 áudio/transcrição em logcat; exclusão validada | `B07` / `B09` (reval. `B10`) | `integrated` + `instrumented` + `physical` | `NOT_RUN` | Inspeção de `logcat`, modo avião/proxy e teste de exclusão + reinício | Criptografia AES-GCM (`AesGcmChunkEncryptionTest`, `EncryptedPcmFileStoreTest`) e exportador JSON §6.2 (`JsonSessionExporterTest`) `PASS` em `:core:storage`; falta validação runtime de rede/logcat/exclusão em dispositivo. |

### Gates futuros (fora do MVP — não bloqueiam alpha)

| Gate | Fase | Critério (§10.2) | Estado |
|---|---|---|---|
| **G10** F0 | V1.2 | Erro mediano ≤ 1 semitom vs. referência em frames vozeados | `NOT_RUN` (fora do MVP) |
| **G11** Ao vivo | V1.2 | Provisório p95 ≤ 2 s e erro WPM em janela ≤ 15 | `NOT_RUN` (fora do MVP) |

## 2. Critérios de aceite E2E (`AC01–AC14`)

| AC | Critério (Dado / quando / então, §10.4) | `Bxx` responsável | Tipo de teste | Estado atual | Comando / método de verificação | Evidência atual (`0.1.0-alpha.1`) |
|---|---|---|---|---|---|---|
| **AC01** | Instalação sem login e sem rede → iniciar acústico → sessão salva com métricas textuais indisponíveis | `B02`, `B03`, `B07` | `unit` + `integrated` + `instrumented` | `PASS` (unit) / `NOT_RUN` (instr.) | `.\gradlew.bat :app:testStandardDebugUnitTest :app:testOfflineDebugUnitTest` + `:app:connectedDebugAndroidTest` | Domínio (`:core:domain`), onboarding (`:feature:onboarding`), storage (`:core:storage`) e fluxo orquestrado em `:app` (`SessionOrchestratorTest#ac01_acousticOnlyFlowSavesSessionWithUnavailableWpmNotZero`) `PASS`; falta E2E instrumentado. |
| **AC02** | Modelo válido + microfone concedido → gravação 180 s → relatório com duração, VAD, WPM se gates aceitos, qualidade e versão | `B08` (reval. `B10`) | `instrumented` + `physical` | `BLOCKED` | `.\gradlew.bat :app:connectedDebugAndroidTest` + ensaio físico 180 s | Requer **hardware físico com microfone** e modelo ASR válido (não empacotado neste alpha). |
| **AC03** | Pausa manual 30 s → retomar → timer ativo ignora tempo e nenhum falso silêncio é contado | `B03` (reval. `B06`/`B10`) | `unit` + `property` + `instrumented` | `PASS` (unit) / `NOT_RUN` (instr.) | `.\gradlew.bat :core:audio:testDebugUnitTest :core:metrics:test` | Regressão AC03 corrigida em `d8699cb` e coberta em `:core:audio` (`SessionControllerTest`) e `:core:metrics` (`SpecFixture52Test`); auditoria `9f2bc32` `APROVADO`. Falta E2E instrumentado. |
| **AC04** | Microfone negado/chamada/sair → captura não continua escondida; sessão interrompida oferece recuperação | `B03` (reval. `B10`) | `unit` + `instrumented` + `physical` | `BLOCKED` | `.\gradlew.bat :core:audio:testDebugUnitTest` + simulação física de chamada | Regressão unitária de interrupção/lifecycle corrigida em `d8699cb` e `PASS` em `:core:audio`; **validação final de chamada/microfone exige aparelho físico**. |
| **AC05** | Modelo com hash divergente → não carrega; download descartado e retry explícito | `B05` (reval. `B10`) | `unit` + `integrated` | `PASS` (unit) | `.\gradlew.bat :core:asr:testDebugUnitTest` | Verificação de manifesto e SHA-256 `PASS` em `:core:asr` (`LocalModelRepositoryTest`, `TranscriptReconcilerTest`, `AudioWindowSegmenterTest`). Falta integração com modelo real quando NDK estiver disponível. |
| **AC06** | Silêncio ou ruído extremo → não gerar fala ou recomendação artificial | `B04` / `B08` (reval. `B10`) | `unit` + `integrated` + `physical` | `PASS` (unit) / `BLOCKED` (físico) | `.\gradlew.bat :core:audio:testDebugUnitTest :core:metrics:test :app:testStandardDebugUnitTest :app:testOfflineDebugUnitTest` | Regressões de ruído estacionário, `VAD_NOT_VALIDATED`, `NOISY` (zerando `speechMs`/intervalos e `WPM_SPOKEN`), `M03 UNAVAILABLE` e fluxo integrado em `:app` (`SessionOrchestratorTest#ac06_noisySessionSkipsAsrZerosSpeechAndPreservesNoisyOnRevision`) `PASS` após `d8699cb` e `9f2bc32` (auditoria `APROVADO`). Validação acústica física pendente. |
| **AC07** | Filler candidato selecionado → player busca trecho com margem; usuário confirma/rejeita e métricas recalculadas | `B08` (reval. `B10`) | `unit` + `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :feature:report:testDebugUnitTest` + E2E instrumentado | Helpers de relatório/revisão `PASS` em `:feature:report` (`ReportHelpersTest`); falta E2E instrumentado com player. |
| **AC08** | Apagar sessão → registros, áudio, cache e jobs removidos; reinício não ressuscita histórico | `B07` / `B09` (reval. `B10`) | `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:connectedDebugAndroidTest` | Persistência/retenção/AES-GCM `PASS` em `:core:storage` (`RetentionCalculatorTest`, `EncryptedPcmFileStoreTest`); falta teste instrumentado com reinício. |
| **AC09** | Exportar resumo → preview e autorização; sem áudio/transcript padrão; schema válido e nenhuma rede automática | `B09` (reval. `B10`) | `unit` + `integrated` + `instrumented` | `PASS` (unit) / `NOT_RUN` (SAF) | `.\gradlew.bat :core:storage:testDebugUnitTest :app:testStandardDebugUnitTest :app:testOfflineDebugUnitTest` | Schema JSON §6.2 `PASS` em `:core:storage` (`JsonSessionExporterTest`) e fluxo de exportação em `:app` (`SessionOrchestratorTest#ac09_exportJsonExcludesTranscriptByDefaultAndClearsPreviewOnToggle`) `PASS`; falta teste offline SAF em dispositivo. |
| **AC10** | 3 sessões comparáveis → baseline mediana e tendência; mudar modelo → série separada ou reanálise explícita | `B09` (reval. `B10`) | `unit` + `property` + `instrumented` | `PASS` (unit) / `NOT_RUN` (instr.) | `.\gradlew.bat :core:metrics:test :feature:history:testDebugUnitTest` | Baseline/séries comparáveis `PASS` em `:core:metrics` e `:feature:history` (`HistoryModelsTest`); falta E2E instrumentado. |
| **AC11** | Pulso 45 BPM → intervalos nominais 1333,33 ms, reduz movimento respeitado; stop interrompe pulso | `B03` (reval. `B10`) | `unit` + `instrumented` | `PASS` (unit) / `NOT_RUN` (instr.) | `.\gradlew.bat :core:audio:testDebugUnitTest` | Cadência e stop do metrônomo `PASS` em `:core:audio` (`MetronomeClockTest`); falta verificação visual em dispositivo/emulador. |
| **AC12** | Falha na análise → áudio continua conforme retenção escolhida ou descartável; relatório acústico não rotula erro como zero | `B08` (reval. `B10`) | `unit` + `integrated` + `instrumented` | `PASS` (unit) / `NOT_RUN` (instr.) | `.\gradlew.bat :core:metrics:test :feature:report:testDebugUnitTest` | Tratamento de `UNAVAILABLE`/falha sem mascarar erro como zero `PASS` em `:core:metrics`, `:feature:report` e auditado em `9f2bc32` (`APROVADO`). |
| **AC13** | Sem integrações/relógio → todas as funções MVP passam | `B09` (reval. `B10`) | `integrated` + `instrumented` | `NOT_RUN` | `.\gradlew.bat :app:assembleStandardDebug :app:assembleOfflineDebug :app:lintStandardDebug :app:lintOfflineDebug` | Build/arquitetura multi-módulo sem integrações externas implementada; validação final E2E pendente. |
| **AC14** | APK release instalável e assinado pelo proprietário; build, lint, testes verdes, SBOM, changelog, licença verificada e gates anexados | `B10` + proprietário | `physical` + auditoria humana | `BLOCKED` | `.\gradlew.bat :app:assembleRelease` + assinatura humana | SBOM, notices, changelog e matriz QA criados em `0.1.0-alpha.1`; **bloqueado por assinatura humana do proprietário, gates físicos e piloto**. |

## 3. Resumo de suíte unitária e auditoria (`0.1.0-alpha.1`)

### Testes unitários automatizados (`PASS` nos 11 módulos)
- `:app` (`:app:testStandardDebugUnitTest`, `:app:testOfflineDebugUnitTest`) — `SessionOrchestratorTest` (3/3 `PASS` em `standard` e `offline`: `AC01`, `AC06`, `AC09`)
- `:core:domain` — `DomainInvariantsTest`, `SessionStateMachineTest`
- `:core:metrics` — `SpecFixture52Test` (fixture §5.2), `MetricsPropertyTest`, `MetricsEdgeCasesTest`
- `:core:audio` — `AudioLevelMeterTest`, `EnergyVoiceDetectorTest` (regressão AC06), `MetronomeClockTest` (AC11), `PcmResamplerTest`, `SessionControllerTest` (regressões AC03/AC04)
- `:core:asr` — `AudioWindowSegmenterTest`, `LocalModelRepositoryTest` (AC05), `TranscriptReconcilerTest`
- `:core:storage` — `AesGcmChunkEncryptionTest`, `DataStorePreferencesRepositoryTest`, `EncryptedPcmFileStoreTest`, `JsonSessionExporterTest` (schema JSON §6.2), `RetentionCalculatorTest`
- `:feature:onboarding` — `OnboardingStateTest`
- `:feature:session` — `SessionUiStateTest`
- `:feature:report` — `ReportHelpersTest`
- `:feature:history` — `HistoryModelsTest`
- `:feature:settings` — `SettingsModelsTest`

### Auditoria independente
- **Revisor:** Claude Opus 5.6 High
- **Commit auditado:** `9f2bc32` (`fix(audit): zerar speechMs/intervalos e WPM_SPOKEN em NOISY, respeitar M03 UNAVAILABLE no card/dialogo`)
- **Parecer:** **`APROVADO`**

## 3.1 Evidência da B11 (25/12/2026, sobre `df5c53b`)

| Verificação | Tipo | Estado | Evidência |
|---|---|---|---|
| Avaliação da meta, treinador, orquestração e textos de tela | `unit` | `PASS` | `GoalEvaluationTest`, `CoachGoalTest`, `SessionOrchestratorTest`, `OnboardingStateTest`, `SessionUiStateTest`, `ReportHelpersTest` |
| Uma meta ativa, alvo imutável, linha equivalente reaproveitada (inclusive alvo nulo) e exclusão | `integrated` (SQLite via Robolectric) | `PASS` | `RoomGoalRepositoryTest` |
| Card, diálogo e resultado da meta não se contradizem no arredondamento; revisão de sessão acústica preserva a meta de pausa | `unit` | `PASS` | `ReportHelpersTest`, `SessionOrchestratorTest`, `CoachGoalTest` |
| Texto digitado ou editado é examinado em busca de muletas; decisões anteriores são mantidas | `unit` | `PASS` | `FillerReconcilerTest`, `saveRevision_detectsFillersInTypedTextInsteadOfReportingZero` |
| Escolher, trocar, retirar e reativar; uma meta ativa; linha equivalente reaproveitada; reinício e rotação | emulador API 36, roteiro manual | `PASS` | Leitura de `training_goals` após cada passo |
| Sessão sem fala com meta de pausa | emulador API 36 | `PASS` | Relatório mostra "Não avaliada", `goalId` gravado na sessão |
| Meta abaixo (695 ms) e dentro (820 ms) do alvo; sessão antiga mantém a meta; "Repetir com esta meta" | emulador API 36 | `PASS` com dado sintético | Valores inseridos no banco do emulador, que estava sem áudio; **não** comprovam a medida de pausas (G2 segue `BLOCKED`) |
| "Apagar todas as sessões" também apaga as metas | `unit` + emulador API 36 | `PASS` | `deleteAllSessions_alsoRemovesGoals`; `training_goals` com 0 linhas e "Nenhuma meta escolhida" após reinício |
| Revisar sessão sem transcrição: salvar vazio bloqueado; com 5 palavras, a meta de pausa segue "0,69 s, abaixo" no card e no resultado | emulador API 36 | `PASS` com dado sintético | Intervalos de fala inseridos no banco do emulador |
| Meta de muletas com texto digitado em sessão acústica: 2 ocorrências listadas e "Acima da meta: 5,0 por minuto (estimativa)" | emulador API 36 | `PASS` com dado sintético | Intervalos de fala inseridos no banco do emulador |
| Diálogo de meta com fonte em 200%: texto sem corte, rolagem e "Cancelar" visível | emulador API 36 | `PASS` | Inspeção visual |
| Suíte completa, APKs debug `standard`/`offline` e lint | `unit` + build | `PASS` | 358 execuções de teste sem falha (variantes debug e release); lint com 0 erros |

**Auditoria independente (Claude Opus 5.6 High, 25/12/2026):** duas reprovações corrigidas e **`APROVADO`** na terceira, sem achado bloqueante ou importante. Dos quatro achados menores, o toque duplo em "Salvar revisão" foi corrigido e os limites do alinhamento foram registrados no ADR-006. Classificar só parte das muletas ainda retira o rótulo "(estimativa)", regra anterior à B11. Esses ajustes vieram depois do parecer: foram verificados pela suíte, sem nova auditoria.

Não houve ensaio em aparelho físico nem com TalkBack ligado.

## 4. Bloqueios explícitos antes de distribuição pública

1. **Hardware físico ausente:** bloqueia `G1`, `G2`, `G3`, `G6`, `G7`, `AC02` completo em hardware e validação final de chamada/microfone de `AC04`.
2. **Corpus PT-BR consentido ausente:** bloqueia métricas estatísticas reais de `G2`, `G3`, `G4`, `G5` e `G6`.
3. **Toolchain nativa ausente (`NDK`/`CMake`):** impede empacotamento e benchmark de `whisper.cpp` / `onnxruntime-android` / pesos ASR e VAD.
4. **Piloto com 20 pessoas não realizado:** pendente após validação em aparelhos físicos e integração dos modelos locais.
5. **Assinatura humana de release pendente (`AC14`):** requer chave de assinatura do proprietário e revisão humana final dos gates e licenças.
