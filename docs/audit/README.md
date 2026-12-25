# Auditoria de componentes · B01

> **Estado geral da auditoria:** `NOT_APPROVED_FOR_RELEASE` · `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE`  
> Nenhum componente está compilado, benchmarkado ou aprovado para release. A verificação de commit SHA, alinhamento ELF de 16 KB e desempenho em build físico permanece pendente até a disponibilidade de NDK, aparelho Android físico e corpus autorizado.

O [catálogo e os links do §8](../SPEC.md) são o ponto de partida. Para cada candidato, a ficha abaixo separa origem oficial, licença de runtime vs. licença de pesos/checkpoints, ABI/CMake/SDK, requisitos de páginas de 16 KB, memória/threads/cancelamento/timestamps, riscos de telemetria/rede, estado atual e critério para aprovação futura.

## Fichas de candidatos nativos

| Componente | Papel | Licença (runtime) | Estado | Ficha |
|---|---|---|---|---|
| `ggml-org/whisper.cpp` | Candidato A · ASR local via NDK/JNI | MIT | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` | [whisper-cpp.md](whisper-cpp.md) |
| `k2-fsa/sherpa-onnx` | Candidato B · ASR/VAD local via ONNX | Apache-2.0 | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` | [sherpa-onnx.md](sherpa-onnx.md) |
| `snakers4/silero-vad` | Prioritário · VAD local 16 kHz (ONNX) | MIT | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` | [silero-vad.md](silero-vad.md) |
| `alphacep/vosk-api` | Candidato C · Baseline leve (`small-pt`) | Apache-2.0 (`small-pt` Apache-2.0; modelo PT maior GPLv3 bloqueado) | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` | [vosk-api.md](vosk-api.md) |
| `microsoft/onnxruntime` | Runtime ONNX para Silero / alternativa | MIT (+ `ThirdPartyNotices.txt`) | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` | [onnxruntime.md](onnxruntime.md) |

## Consolidação e exclusões

- [excluded-components.md](excluded-components.md) — por que `TarsosDSP` (GPLv3), `Praat` (GPLv3+), `openSMILE` (dual/restrição comercial), `MediaPipe` (adiado V2) e `openai/whisper` (Python/bancada) ficam fora do app MVP.
- [matriz-licencas-16kb.md](matriz-licencas-16kb.md) — tabela comparativa de bibliotecas Android/JVM e candidatas nativas, compatibilidade de 16 KB, risco de duplicação de `libonnxruntime.so` e ações pendentes para o SBOM em **B10**.

## Regras de auditoria (gate de saída)

1. Registrar origem oficial, mantenedor, tag, **SHA exato**, data, issues, licença, `NOTICE` e model card. Examinar scripts, exemplo Android, `SECURITY`, dependências transitivas, telemetria e permissões antes de executar fora do repositório.
2. Mapear ABI, CMake, SDK, **páginas de memória de 16 KB**, memória, threads, cancelamento, erros, timestamps, CVEs, testes e SBOM. Rejeitar procedência incerta. Revisar ONNX Runtime para evitar empacotamento duplicado.
3. Comparar `whisper.cpp`, `sherpa-onnx`, Vosk `small-pt` e Silero pelo [protocolo M0](../benchmark/README.md). Whisper desktop é controle externo. Manter Praat e TarsosDSP fora do app proposto, openSMILE fora da distribuição sem autorização e MediaPipe para eventual V2.
4. Emitir decisão por versão em ADR-002 com riscos residuais, custo e alternativa. Mudança de peso, runtime ou quantização reabre o benchmark e ADR-002.
