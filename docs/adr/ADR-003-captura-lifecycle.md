# ADR-003: Pipeline de captura de áudio, fila limitada e ciclo de vida de sessão

| Campo | Valor |
|---|---|
| Status | **Proposto** (validação física pendente — gate G1 bloqueado sem aparelho) |
| Data | 24/12/2026 |
| Responsável | B01-ADRs (Áudio / Sessão) |
| Base SHA | `24c6b3d` (`main`) |
| Referências | [SPEC §§2.2, 3.2, 3.3, 4.1, 4.2, 5.4, 10.2](../SPEC.md) · [qa/README.md](../qa/README.md) |

## Contexto

O fluxo central do Pausa requer gravação local previsível, sem perda silenciosa de áudio, com pausa manual que não contamine métricas de ritmo ou silêncio, cancelamento seguro e liberação garantida do microfone em qualquer saída (normal, cancelamento, erro ou interrupção do sistema). Recomposições do Compose ou rotação de tela nunca podem reiniciar ou duplicar a captura.

Em 24/12/2026 não há dispositivo Android físico conectado via `adb devices` (apenas AVDs `promptlens_api36` e `tradutorpj_api36`). Como o comportamento de `AudioRecord`, fontes `MIC` vs `UNPROCESSED`, rotas Bluetooth/fone e interrupções por chamada variam por hardware e OEM, o gate **G1** permanece dependente de teste em aparelho físico.

## Decisão

1. **Controlador único de sessão sob `Mutex`:**
   - Somente o `SessionController` pode iniciar, pausar, retomar, finalizar ou descartar a captura.
   - Toda transição da máquina de estados é serializada e idempotente sob **`Mutex`**:
     - `IDLE -> PREPARING -> COUNTDOWN -> RECORDING <-> USER_PAUSED`
     - `RECORDING/USER_PAUSED -> FINALIZING -> ANALYZING -> REVIEW -> SAVED`
     - `PREPARING/COUNTDOWN -> IDLE` (cancelamento limpo)
     - `RECORDING/ANALYZING -> INTERRUPTED|FAILED -> RECOVER_OR_DISCARD`
     - `REVIEW -> DISCARDED`
   - Apenas uma sessão pode estar ativa por vez. Recomposição e rotação não controlam hardware.

2. **Configuração de captura (`AudioRecord`):**
   - Formato: **PCM signed 16-bit, mono**.
   - Taxa preferencial: **16 kHz** quando suportada; **fallback para 48 kHz** com **resampler dotado de filtro antialias testado** para entrega em 16 kHz ao VAD/ASR.
   - Registrar taxa real capturada e origem da fonte de áudio na sessão/segmento.
   - Buffer interno `>= AudioRecord.getMinBufferSize(...)` e múltiplo do tamanho de frame.
   - Enquadramento em blocos de **20 ms** (320 amostras a 16 kHz), agrupados conforme a janela exigida pelo VAD.
   - Comparar em teste físico as fontes **`UNPROCESSED`** (onde suportada) e **`MIC`**. Evitar `VOICE_COMMUNICATION`/AGC quando medindo nível relativo, registrando rota e efeitos conhecidos do SO.

3. **Fila limitada e prioridade de escrita:**
   - Usar fila **limitada (bounded)** entre o produtor (`AudioRecord`) e os consumidores (writer em arquivo e pipeline VAD/visualização). Sem fila infinita.
   - **Prioridade estrita para o writer:** sob pressão/backpressure, descartar apenas atualizações visuais não essenciais (ex.: waveform a 10–15 Hz), contabilizar explicitamente frames perdidos e **invalidar métricas afetadas**.
   - Definir ownership claro dos `ShortArray` de cada `PcmFrame` (evitar compartilhamento de arrays mutáveis entre threads).
   - Liberar `AudioRecord` e fechar streams em bloco `finally`, mesmo quando a análise falha ou é cancelada.

4. **Pausa manual e segmentação (`CaptureSegment`):**
   - Pausa manual **fecha o `CaptureSegment` atual** e **reseta o estado do VAD**.
   - Retomar cria um novo `CaptureSegment` com novo offset no relógio de mídia.
   - Tempo pausado **não** entra em `durationActiveMs` e **não** é contado como pausa de fala; proibir cálculo de pausa de fala atravessando fronteiras entre segmentos.

5. **Disciplina de relógios:**
   - **Relógio monotônico** (`SystemClock.elapsedRealtimeNanos` / equivalente injetável): timer ativo, contagem regressiva e cadência do metrônomo silencioso (sem drift e sem enfileirar pulsos atrasados).
   - **Índice de amostras (`startSample` / `numSamples`):** alinhamento e reconciliação de offsets absolutos de áudio, VAD e transcrição.
   - **UTC epoch millis:** exclusivamente para carimbo de histórico/auditoria (`createdAtUtcMs`, exportações).

6. **Política de primeiro plano no MVP:**
   - **Sem gravação em segundo plano no MVP.** Sair do primeiro plano encerra a captura com sinalização explícita e opção de recuperação (sessão incompleta).
   - Interrupções por chamada, revogação de permissão, microfone ocupado ou troca de rota marcam a sessão como `INTERRUPTED` — **nunca retomar o microfone silenciosamente**.
   - Continuidade futura em segundo plano exigirá Foreground Service visível do tipo `microphone`, permissões específicas e teste dedicado (fora do MVP).

## Alternativas consideradas

| Alternativa | Prós | Contras | Decisão |
|---|---|---|---|
| **Gravação via `MediaRecorder` (AAC/MP4)** | Menor tamanho em disco e API simples | Não fornece PCM 16 kHz em tempo real para VAD/nível nem controle preciso de `startSample` | Descartada para captura primária |
| **Fila ilimitada em memória** | Nunca descarta sob pico curto | Risco real de OOM em sessões de 3–5 min ou sob contenção de I/O | Descartada; viola SPEC §4.1 |
| **Foreground Service de microfone já no MVP** | Permite continuar gravando com tela apagada | Aumenta complexidade de permissões Android 14+, risco de privacidade e escopo antes de validar o motor | Adiada; MVP opera exclusivamente em primeiro plano |
| **Timer baseado em `System.currentTimeMillis()`** | Simples | Vulnerável a ajustes de fuso/NTP, causando drift e durações negativas ou incorretas | Descartada; usar relógio monotônico |

## Impacto nos critérios (AC / G)

- **G1 (Captura) — pendente em hardware:** 10 sessões consecutivas de 180 s sem frames perdidos; duração ±100 ms; `stop` libera microfone ≤1 s.
- **AC03:** pausa manual de 30 s não altera `durationActiveMs` e não cria falso silêncio ao fechar `CaptureSegment` e resetar VAD.
- **AC04:** negação/revogação de permissão, chamada ou saída do primeiro plano encerram captura sem execução oculta e oferecem recuperação.
- **AC11:** metrônomo a 45 BPM com intervalo nominal de `1333,33 ms` controlado por relógio monotônico; `stop` interrompe imediatamente o pulso.
- **AC12:** liberação do microfone em `finally` mesmo se a análise posterior falhar.

## Condição de revisão

- Revisar a escolha padrão entre **`UNPROCESSED`** e **`MIC`** e validar o resampler antialias 48→16 kHz assim que testes físicos em S25 Ultra e intermediário 6 GB forem executados (G1).
- Reavaliar a necessidade de Foreground Service de microfone somente em versão futura pós-MVP, mediante novo requisito explícito e revisão de privacidade.

## Decisões pendentes do proprietário

- Confirmar a **duração padrão inicial de 180 s** (opções MVP: 60 / 180 / 300 s) e a cadência padrão do metrônomo silencioso (`45 BPM`, faixa `30–90 BPM`).
- Confirmar o **aparelho intermediário de 6 GB RAM** e o uso do S25 Ultra para execução dos cenários físicos de G1 (incluindo fone Bluetooth, tela desligada e interrupção por chamada).
