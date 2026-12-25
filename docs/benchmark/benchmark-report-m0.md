# Relatório de Benchmark M0 — Pausa Android

**Status geral:** `BLOCKED` (sem medições físicas)  
**Data:** 2026-12-24  
**Revisão base (Git HEAD):** `24c6b3d` (`main`)  
**Fontes normativas:** [SPEC.md](../SPEC.md) §§4, 5 e 10 · [benchmark/README.md](README.md) · [qa/README.md](../qa/README.md)  
**Template de manifesto:** [corpus-manifest-template.json](corpus-manifest-template.json)

> [!IMPORTANT]
> Este relatório não contém números medidos. Todos os benchmarks físicos de ASR (candidatos A/B/C) e VAD estão explicitamente marcados como **`BLOCKED`** até que existam hardware físico conectado, toolchain nativa (NDK/CMake), build do app/spike (B02/B05) e corpus PT-BR consentido com dupla anotação.

## 1. Inventário real do ambiente de bancada

Verificado diretamente nesta estação em `2026-12-24`:

| Item | Estado observado | Observação |
|---|---|---|
| Sistema operacional | Windows (`Microsoft Windows NT 10.0.26300.0`) | PowerShell 5.1 |
| JDK | OpenJDK `17.0.20.1` (`Temurin-17.0.20.1+1`, 64-bit) | Compatível com AGP moderno |
| Android SDK | `C:\Users\fael\AppData\Local\Android\Sdk` | `ANDROID_HOME` **não** definido no ambiente |
| SDK Platforms | `android-36`, `android-37.0` | Instaladas |
| Build-Tools | `35.0.0`, `36.0.0` | Instaladas |
| NDK | **Ausente** | Nenhuma versão instalada em `Sdk\ndk` |
| CMake | **Ausente** | Nenhuma versão instalada em `Sdk\cmake` |
| `adb` no `PATH` | **Ausente** | Presente em `Sdk\platform-tools\adb.exe` |
| Dispositivos conectados | **Nenhum** (`List of devices attached` vazio) | Sem S25 Ultra, intermediário 6 GB ou emulador ativo |
| Wrapper Gradle no repo | **Ausente** | Previsto para `B02` |

## 2. Estado dos benchmarks M0 (registro de bloqueios)

| Candidato / Alvo | Dispositivo alvo | Corpus | Estado | Motivo do bloqueio |
|---|---|---|---|---|
| **A — `whisper.cpp`** (tiny/base quantizado, `pt`, transcribe) | Galaxy S25 Ultra | PT-BR consentido (holdout) | `BLOCKED` | Sem aparelho físico conectado, sem NDK/CMake, sem corpus consentido e sem build nativo (B05) |
| **A — `whisper.cpp`** (tiny/base quantizado, `pt`, transcribe) | Intermediário 6 GB RAM | PT-BR consentido (holdout) | `BLOCKED` | Sem aparelho físico conectado, sem NDK/CMake, sem corpus consentido e sem build nativo (B05) |
| **B — `sherpa-onnx`** (offline PT-BR / Whisper offline) | Galaxy S25 Ultra | PT-BR consentido (holdout) | `BLOCKED` | Sem aparelho físico conectado, sem corpus consentido e sem validação de checkpoint/licença |
| **B — `sherpa-onnx`** (offline PT-BR / Whisper offline) | Intermediário 6 GB RAM | PT-BR consentido (holdout) | `BLOCKED` | Sem aparelho físico conectado, sem corpus consentido e sem validação de checkpoint/licença |
| **C — `vosk-api`** (`small-pt` baseline leve) | Galaxy S25 Ultra | PT-BR consentido (holdout) | `BLOCKED` | Sem aparelho físico conectado e sem corpus consentido |
| **C — `vosk-api`** (`small-pt` baseline leve) | Intermediário 6 GB RAM | PT-BR consentido (holdout) | `BLOCKED` | Sem aparelho físico conectado e sem corpus consentido |
| **VAD — `silero-vad` ONNX** | Galaxy S25 Ultra | PT-BR consentido (holdout) | `BLOCKED` | Sem aparelho físico conectado, sem corpus consentido e sem integração B04 |
| **VAD — `silero-vad` ONNX** | Intermediário 6 GB RAM | PT-BR consentido (holdout) | `BLOCKED` | Sem aparelho físico conectado, sem corpus consentido e sem integração B04 |

> **Nota sobre Wear OS:** Galaxy Watch 6 (`SM-R940`) pertence à fase futura V1.4 e não bloqueia o MVP.

## 3. Protocolo de execução reproduzível (quando desbloqueado)

1. **Corpus e separação:**
   - 20 adultos voluntários consentidos, 5 regiões brasileiras quando viável, 2 sessões de 180 s por pessoa (40 sessões, 120 min), balanceando leitura e improviso, silêncio e ruído moderado.
   - Separar `dev` e `holdout` por falante (`speakerId`) antes de qualquer ajuste. **Proibido ajustar parâmetros no `holdout`.**
   - Dupla anotação verbatim (incluindo hesitações), pausas ≥ 300 ms e separação entre muleta candidata e uso semântico legítimo, com adjudicação.
   - Áudio real permanece fora do Git; apenas o manifesto anonimizado e agregados revisados são versionados.
2. **Condições de execução:**
   - Mesmo áudio para os candidatos A, B e C, idioma `pt`, tarefa `transcribe` (nunca `translate`), sem induzir lista de muletas no prompt padrão.
   - Executar builds `release` em **modo avião** nos dois aparelhos alvo (S25 Ultra e intermediário 6 GB RAM).
   - Fixar em cada execução: SHA do código, peso/quantização, threads, SO, rota de microfone, carga fria vs. quente, número de repetições, bateria (meta piloto ≤ 3% por sessão+análise de 3 min), temperatura, armazenamento, pico RSS (meta ≤ 600 MB) e latência p50/p95 (G7: ≤ 90 s no S25 Ultra e ≤ 180 s no intermediário).
3. **Métricas por condição (com bootstrap por falante):**
   - WER verbatim e normalizado (G3: ≤ 20% quieto, ≤ 30% ruído moderado no holdout).
   - F1 de fala e MAE de fronteira VAD (G2: F1 ≥ 0,90 quieto, ≥ 0,80 moderado; MAE boundary ≤ 150 ms).
   - MAE/P90 de WPM global (G4: MAE ≤ 10 palavras/min, P90 ≤ 20).
   - Precisão e recall de muletas por termo e contexto + F1 agregado (G5: P ≥ 0,80, R ≥ 0,65).
   - Erro de âncora de timestamps e cobertura (G6: mediana ≤ 250 ms, P90 ≤ 750 ms).

### Registro tabular por execução (modelo para preenchimento futuro)

| Data | SHA | Dispositivo / SO | Corpus (split) | Modelo / quant. / threads | Condição | Carga | n rep. | Resultado | Incerteza (IC) | Gate | Decisão | Evidência redigida |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| — | `24c6b3d` | S25 Ultra | — | A / B / C / VAD | — | — | — | `BLOCKED` | — | G2–G7 | Aguardar hardware e corpus | — |
| — | `24c6b3d` | Intermediário 6 GB | — | A / B / C / VAD | — | — | — | `BLOCKED` | — | G2–G7 | Aguardar hardware e corpus | — |

## 4. Especificação da fixture determinística (§5.2) para automação em B06

Esta fixture valida exclusivamente a **aritmética determinística** do motor de métricas (`core/metrics`), sem validar reconhecimento de fala nem VAD real.

### 4.1 Cenário nominal

| Entrada | Valor exato | Observação |
|---|---|---|
| Duração de parede (`wallDurationMs`) | `210_000` ms (210 s) | Inclui pausa manual |
| Pausa manual (`manualPauseMs`) | `30_000` ms (30 s) | Deve ser excluída do cálculo e não gerar pausa de fala |
| Duração ativa (`durationActiveMs`) | `180_000` ms (180 s) | `210_000 - 30_000` |
| Duração falada (`speechMs`, união VAD) | `120_000` ms (120 s) | União sem sobreposição |
| Total de palavras (`N`) | `240` | Tokenização Unicode PT-BR NFC |
| Candidatos a muleta | `6` | Contados sem duplicação multiword |
| Pausas internas elegíveis (≥ 300 ms) | `[500, 1000, 1500]` ms | 3 pausas; silêncios < 300 ms e bordas inicial/final são excluídos |

### 4.2 Saídas esperadas exatas

| Métrica | Fórmula | Valor esperado | Estado esperado |
|---|---|---|---|
| **M01** WPM global | `60 × 240 / 180` | `80.0` palavras/min | `ESTIMATED` |
| **M02** WPM falado | `60 × 240 / 120` | `120.0` palavras/min | `ESTIMATED` |
| **M03** Proporção de fala | `(120 / 180) × 100` | `66.7%` (valor exato `200/3`; arredondar só na UI) | `ESTIMATED` |
| **M04** Pausas — contagem | `count(elegíveis)` | `3` | `ESTIMATED` |
| **M04** Pausas — média | `(0.5 + 1.0 + 1.5) / 3` | `1.0` s (`1000` ms) | `ESTIMATED` |
| **M04** Pausas — mediana | `median([0.5, 1.0, 1.5])` | `1.0` s (`1000` ms) | `ESTIMATED` |
| **M05** Candidatos / min ativo | `6 / (180 / 60)` | `2.0` candidatos/min | `ESTIMATED` |
| **M05** Candidatos / 100 palavras | `(6 / 240) × 100` | `2.5` candidatos/100 palavras | `ESTIMATED` |

### 4.3 Casos de borda obrigatórios para B06

1. **Remoção da pausa manual:** alterar `wallDurationMs` / `manualPauseMs` mantendo os mesmos `180 s` ativos não deve alterar nenhuma métrica M01–M05.
2. **Fronteira de elegibilidade:** silêncio interno de `299 ms` **não** é pausa elegível; `300 ms` **é** elegível.
3. **Bordas inicial e final:** silêncio antes do primeiro intervalo VAD e após o último **não** entra em M04.
4. **Silêncio total (`speechMs = 0`, `N = 0`):** estado "não detectamos fala"; não retornar WPM `0` nem recomendar ritmo zero.
5. **Fala sem palavras (`speechMs > 0`, `N = 0`):** provável falha de ASR; M01/M02/M05 = `null` (`UNAVAILABLE`), nunca `0`.
6. **Intervalos VAD sobrepostos:** união de intervalos nunca duplica tempo de fala (`speechMs <= durationActiveMs`).
7. **Sem pausas elegíveis (`n = 0`):** contagem `0`, média/mediana/P90 = `null` (`UNAVAILABLE`).
8. **Texto revisado (`USER_EDITED`):** recálculo preserva texto original e distingue origem na revisão.

## 5. Critérios para desbloquear M0

- [ ] Definir `ANDROID_HOME` e adicionar `Sdk\platform-tools` ao `PATH` nesta estação.
- [ ] Instalar NDK e CMake compatíveis após decisão de matriz em `B02` (para compilar `whisper.cpp` via JNI).
- [ ] Conectar Galaxy S25 Ultra e intermediário 6 GB RAM autorizados via USB/ADB e registrar `ro.product.model` + versão do Android.
- [ ] Concluir coleta mínima do corpus PT-BR consentido com dupla anotação (fora do Git) e preencher cópia privada do manifesto.
- [ ] Executar spikes A/B/C e Silero VAD em `release`, preenchendo a seção 3 com evidências redigidas.
