# Registro de decisões arquiteturais (ADRs)

Os cinco ADRs obrigatórios da fase **B01-ADRs** foram redigidos em **24/12/2026** sobre a base `main` em `24c6b3d`. O ADR-006 foi acrescentado em 25/12/2026 pela B11, o ADR-007 para formatação com Spotless/ktlint e o ADR-008 em 25/12/2026 para atualização de CI/CD. [Fonte normativa: SPEC §§3–6, 9, 12.1, 12.2 e 13](../SPEC.md).

## Ambiente inventariado em 24/12/2026

- **Host:** Windows
- **JDK:** `17.0.20.1` (Temurin)
- **Android SDK local:** `platforms/android-36`, `build-tools/35.0.0`, `build-tools/36.0.0`
- **Gradle local (cache):** `8.14.3`
- **NDK / CMake:** **não instalados** localmente
- **Dispositivos físicos (`adb devices`):** **nenhum** conectado (apenas AVDs `promptlens_api36` e `tradutorpj_api36`)

## Índice de ADRs

| ADR | Título | Status | Resumo | Bloqueios / pendências |
|---|---|---|---|---|
| [ADR-001](ADR-001-arquitetura.md) | Arquitetura Android nativa, modularização e DI manual | **Aceito condicionalmente** | Kotlin `2.1.x`, AGP `8.9.x`, Compose M3, Navigation Compose, StateFlow/Coroutines, Room, DataStore, DI manual (`AppContainer`), `minSdk 26` / `compileSdk 36` / `targetSdk 36`, multi-módulo com `core:domain` puro | Validar matriz de build em B02; instalar NDK/CMake para nativos; confirmar licença e orçamento de tamanho (≤50 MB sem pesos) |
| [ADR-002](ADR-002-asr-vad-licencas.md) | Seleção de ASR/VAD local, licenças e política de benchmark | **Bloqueado em hardware** | `whisper.cpp` multilíngue (MIT) + `Silero VAD ONNX` (MIT) como prioritários vs `sherpa-onnx` (Apache-2.0) e `Vosk small-pt`; licença separada para runtime e pesos; sem números inventados | **G2–G7 = `BLOCKED`**: faltam NDK/CMake, aparelhos físicos (S25 Ultra + intermediário 6 GB) e corpus PT-BR consentido |
| [ADR-003](ADR-003-captura-lifecycle.md) | Pipeline de captura, fila limitada e ciclo de vida | **Proposto** | `SessionController` único com `Mutex`, `AudioRecord` PCM16 mono 16 kHz (fallback 48 kHz + resampler antialias), comparação `MIC` vs `UNPROCESSED`, fila limitada priorizando writer, pausa fecha `CaptureSegment` e reseta VAD, relógio monotônico/amostras/UTC, sem gravação em background no MVP | **G1** pendente de teste em aparelho físico; confirmar duração padrão (180 s) e BPM padrão (45) |
| [ADR-004](ADR-004-retencao-criptografia.md) | Retenção mínima, criptografia e exclusão coordenada | **Proposto** | Exclusão após revisão/24 h por padrão (opt-in 7/30/90 dias), AES-GCM por chunk com Android Keystore (chave não exportável), `allowBackup=false` e `dataExtractionRules`, `PENDING_DELETE` + varredura na inicialização, player local via streaming descriptografado em memória/chunk | Aprovação do dono para retenção/backup e revisão jurídica/LGPD antes de distribuição pública |
| [ADR-005](ADR-005-metricas-qualidade.md) | Motor de métricas determinísticas, versionamento e qualidade | **Proposto** | `M01`–`M06` versionadas (`1.0.0`), limiar 15 s fala e 20 palavras, fixture §5.2, valores `null` com motivo (nunca zero), revisões `USER_EDITED` sem sobrescrever original, separação de séries por modo/modelo/versão | **G4/G5** bloqueados sem corpus/ASR físico; confirmar heurística 120–160 WPM e lista inicial de muletas |
| [ADR-006](ADR-006-meta-de-treino.md) | Meta de treino escolhida, persistida e avaliada | **Proposto** | Porta `GoalRepository` sobre a tabela já existente (sem migração), alvo gravado não muda, nenhuma meta ativa por padrão, avaliação única para treinador e relatório, exclusão total inclui metas | Confirmar alvos 0,70 s, 1,5/min e 120–160 WPM; rever após G2/G4/G5 e piloto |
| [ADR-007](ADR-007-formatacao-spotless-ktlint.md) | Formatação Kotlin com Spotless + ktlint e hook `.githooks/pre-commit` | **Proposto** | Spotless `7.0.4` + ktlint `1.5.0` pinados no Version Catalog, `.editorconfig` na raiz, `spotlessCheck` no CI `lint`, hook `.githooks/pre-commit` sem Python e paridade em `AGENTS.md`/`CONTRIBUTING.md` | Aguarda revisão humana do workflow `.github/workflows/ci.yml` antes de merge |
| [ADR-008](ADR-008-atualizacao-acoes-ci-node24.md) | Atualização das GitHub Actions para Node.js 24, validação do Gradle wrapper e Dependabot | **Aceito** | Todas as ações em `ci.yml` e `release.yml` fixadas por SHA em versões Node.js 24 (MIT), incluindo `gradle/actions` `v5.0.2` (`setup-gradle` e `wrapper-validation`) em vez de `v6.x` (termos proprietários), registro da mudança padrão `problem-matcher: false` em `setup-java` `v6.3.0`, e `.github/dependabot.yml` semanal agrupado sem auto-merge | Revisão humana obrigatória em todo PR do Dependabot e reavaliação de licença antes de adotar `gradle/actions` `v6.x` |

## Contrato entre equipes

B03 fornece frames de 20 ms com dono definido e fila limitada. Priorizar escrita e invalidar métricas afetadas por perdas. Pausa manual fecha segmento e reinicia VAD. B04 fornece intervalos unidos por segmento. B05 retorna texto original, qualidade da âncora e offsets reconciliados, sem inventar tempos de palavras. B06 entrega valor anulável, motivo, cobertura, parâmetros, unidade e versão. B07 salva sessão e revisão em transação. B08 lê a revisão persistida, distingue candidato de confirmação e grava `USER_EDITED`. B09 compara séries compatíveis.

## Decisões do proprietário

Visibilidade pública confirmada em 23/12/2026. Antes de distribuir, definir licença, canal APK/AAB, orçamento de tamanho (meta sugerida ≤50 MB sem pesos), retenção e backup. Antes de M0 físico, provisionar NDK/CMake, escolher corpus autorizado e aparelho intermediário de 6 GB. Confirmar identidade visual, duração inicial de 180 s e metas piloto. A ausência de nota universal e de captura oculta permanece obrigatória pelos §§1 e 5 da SPEC.
