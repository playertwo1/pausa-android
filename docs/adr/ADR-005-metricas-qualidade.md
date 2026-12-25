# ADR-005: Motor de métricas determinísticas, versionamento e política de qualidade

| Campo | Valor |
|---|---|
| Status | **Proposto** (regras definidas; validação empírica G4/G5 bloqueada sem corpus e ASR físico) |
| Data | 24/12/2026 |
| Responsável | B01-ADRs (Domínio / Métricas / QA) |
| Base SHA | `24c6b3d` (`main`) |
| Referências | [SPEC §§5, 5.1, 5.2, 5.3, 5.5, 6.1, 10.2, 10.3](../SPEC.md) · [qa/README.md](../qa/README.md) |

## Contexto

O princípio central do Pausa é: *"o motor mede; o treinador interpreta; o usuário decide"*. Métricas de ritmo, pausa e uso de muletas não podem ser inventadas por LLM, nem apresentadas como nota universal de eloquência, inteligência, emoção ou dicção. Quando um dado não está disponível (ex.: modo acústico sem modelo, falha do ASR, ausência de fala ou denominador zero), a ausência precisa ser representada explicitamente — nunca convertida em zero.

## Decisão

1. **Métricas determinísticas `M01`–`M06` versionadas (`1.0.0`):**
   - Toda métrica persistida carrega `algorithmVersion = "1.0.0"`, `unit`, `coverage`, `state` (`MEASURED` / `ESTIMATED` / `UNAVAILABLE` / conforme contrato de domínio), `reason` (quando indisponível) e `paramsJson`.
   - **M01 — WPM global:** `60 × N_palavras / duração_ativa_s` (inclui silêncios naturais; exclui pausa manual; exige ASR válido).
   - **M02 — WPM falado:** `60 × N_palavras / união_intervalos_VAD_s` (separa articulação de ritmo global; não é nota de dicção).
   - **M03 — Proporção de fala:** `segundos_VAD / segundos_ativos × 100`.
   - **M04 — Pausas internas:** intervalos elegíveis entre regiões VAD com duração `>= 300 ms` (parâmetro versionado; silêncio interno `< 200 ms` pode ser unido inicialmente). Excluir silêncio inicial/final e pausas manuais. Reportar contagem, mediana, média e P90; se `n = 0`, duração média/mediana/P90 ficam `null` com motivo.
   - **M05 — Candidatos a muletas:** contagem por termo, por minuto ativo e por 100 palavras usando tokenizador Unicode PT-BR (normalização NFC, casefold, remoção controlada de pontuação periférica, preservando acentos, apóstrofos/hífens internos e hesitações). Lista versionada inicial: `né`, `tipo`, `então`, `assim`, `é`, `ah`, `hum`, `ã`, `sabe`, `tá`, `é que`, `assim ó`, com *longest-match* para termos compostos sem duplicação. Exibir candidatos separados de ocorrências revisadas.
   - **M06 — Nível RMS e clipping:** `20 × log10(max(epsilon, RMS(x / 32768)))` em dBFS relativo ao dispositivo (não é dB SPL) e percentual de amostras próximas ao limite (clipping).
   - Métricas fora do MVP (`M07` F0, `M08` WER leitura guiada, `M09` objetividade/estrutura) ficam `UNAVAILABLE` com motivo (`NOT_IMPLEMENTED`) quando referenciadas; `M10` (dicção) permanece fora de cálculo no MVP.

2. **Limiares mínimos e proteção contra ausência de dados:**
   - **Limiar de relatório comparável (v1.0.0):** mínimo de **15 s de fala** e **20 palavras** para métricas textuais.
   - Valores ausentes são armazenados e exportados como **`null` com `reason` explícito** (ex.: `NO_SPEECH`, `ASR_UNAVAILABLE`, `ASR_EMPTY_WITH_SPEECH`, `BELOW_MIN_THRESHOLD`, `ZERO_DENOMINATOR`, `FRAMES_DROPPED`, `NOT_IMPLEMENTED`). **Nunca preencher ausência com `0`.**
   - Arredondamento ocorre exclusivamente na camada de interface; cálculos mantêm precisão interna.

3. **Fixture determinística obrigatória (SPEC §5.2):**
   - Entrada de referência: `180 s` ativos, `120 s` de fala, `240` palavras, `6` candidatos a muletas, `3` pausas internas elegíveis de `0,5 / 1,0 / 1,5 s` (demais silêncios não elegíveis ou em bordas).
   - Saídas esperadas exatas:
     - `WPM global` = `80`
     - `WPM falado` = `120`
     - `Proporção de fala` = `66,7%` (valor bruto `2/3 × 100`)
     - `Candidatos / min` = `2`
     - `Candidatos / 100 palavras` = `2,5`
     - `Média / mediana das pausas` = `1,0 s`
   - Teste invariante associado: remover `30 s` de pausa manual do relógio de parede **não** altera os `180 s` ativos nem nenhuma métrica acima.

4. **Revisões `USER_EDITED` sem sobrescrever original:**
   - Toda correção de transcrição ou confirmação/rejeição/adição manual de muleta gera nova revisão (`TranscriptRevision` / `FillerEvent` com origem **`USER_EDITED`**) e dispara recálculo das métricas associadas a essa nova revisão.
   - A revisão automática original é **preservada intacta** para auditabilidade e comparação.

5. **Separação de séries e comparabilidade:**
   - Tendências e baseline (mediana das primeiras **3 sessões qualificadas**) nunca misturam:
     - modos diferentes (ex.: fala livre vs leitura futura);
     - modelos ASR diferentes (`modelId`);
     - versões de algoritmo diferentes (`metricsVersion`);
     - revisões automáticas vs `USER_EDITED` sem etiqueta explícita.
   - Quando a versão de algoritmo ou modelo muda, oferecer **reanálise explícita** (se áudio ainda estiver disponível e com consentimento) ou **separação de série** em `S11`.
   - Faixa de **120–160 WPM** é tratada apenas como **heurística ilustrativa configurável** para treino, nunca como norma clínica ou universal. **Sem nota global 0–100 no MVP.**

6. **Treinador por regras:**
   - Prioridade: qualidade insuficiente > meta pessoal > maior desvio consistente.
   - Emite no máximo **uma ação concreta por sessão**, ancorada em evidência observável; quando timestamps forem aproximados, declara explicitamente *"neste trecho aproximado"*.

## Alternativas consideradas

| Alternativa | Prós | Contras | Decisão |
|---|---|---|---|
| **Nota universal 0–100 de oratória** | Apelo visual simples | Sem base científica, ignora contexto/estilo pessoal e viola SPEC §1.1 e §5.3 | **Rejeitada** |
| **Usar LLM para calcular/ajustar métricas** | Flexível | Não determinístico, risco de alucinação numérica, custo/privacidade e viola SPEC §5 | **Rejeitada** |
| **Converter métricas ausentes em `0`** | Evita tratamento de `null` na UI | Induz interpretação falsa (ex.: "0 WPM" ou "0 muletas" quando não houve transcrição) | **Rejeitada** |
| **Sobrescrever transcrição/métricas originais na edição** | Menor uso de banco | Perde rastreabilidade, impossibilita auditar precisão real do ASR e distorce séries históricas | **Rejeitada** |

## Impacto nos critérios (AC / G)

- **AC01, AC06, AC12:** métricas textuais retornam `null` com motivo explícito quando sem modelo, sem fala ou após falha de análise.
- **AC02:** entrega `M01`–`M06` com `algorithmVersion`, unidade, cobertura e estado de qualidade.
- **AC03:** invariante de pausa manual validado na fixture §5.2.
- **AC07:** confirmar/rejeitar/adicionar muleta cria revisão `USER_EDITED` e recalcula métricas sem apagar original.
- **AC10:** baseline por mediana de 3 sessões compatíveis e separação de séries ao mudar modelo/algoritmo.
- **G4 (Ritmo) e G5 (Muletas) — `BLOCKED`:** aguardam benchmark em corpus PT-BR consentido com ASR físico para verificar MAE WPM global ≤10 (P90 ≤20), precisão ≥0,80 e recall ≥0,65.

## Condição de revisão

- Revisar os limiares (`15 s` fala, `20` palavras, pausa mínima `300 ms`, união interna `< 200 ms`, lista de muletas e heurística `120–160 WPM`) após medição nos dados reais de **G4/G5** e no piloto alpha (20 falantes).
- Qualquer mudança de fórmula, tokenizador, lista de muletas ou limiar exige incremento de **`metricsVersion`** (SemVer) e atualização da fixture e dos testes property-based em `core:metrics`.

## Decisões pendentes do proprietário

- Confirmar a **faixa ilustrativa inicial de 120–160 WPM** e metas piloto para o onboarding.
- Aprovar (ou ajustar após corpus) a **lista inicial versionada de muletas PT-BR** (`né`, `tipo`, `então`, `assim`, `é`, `ah`, `hum`, `ã`, `sabe`, `tá`, `é que`, `assim ó`).
- Definir se, caso **G5** falhe no holdout, o MVP prefere ocultar sugestões automáticas de muletas ou manter apenas marcação manual sobre o transcript.
