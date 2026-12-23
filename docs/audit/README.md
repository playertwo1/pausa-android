# Auditoria de componentes · B01

O [catálogo e os links do §8](../SPEC.md) são o ponto de partida. Nenhum componente aprovado. Para cada candidato preencher uma ficha separada por runtime, checkpoint, conversão e asset.

1. Registrar origem oficial, mantenedor, tag, SHA, data, issues, licença, NOTICE e model card. Examinar scripts, exemplo Android, SECURITY, dependências transitivas, telemetria e permissões antes de executar fora do repositório.
2. Mapear ABI, CMake, SDK, 16 KB, memória, threads, cancelamento, erros, timestamps, CVEs, testes e SBOM. Rejeitar procedência incerta. Revisar ONNX Runtime para evitar empacotamento duplicado.
3. Comparar whisper.cpp, sherpa-onnx, Vosk small-pt e Silero pelo [protocolo](../benchmark/README.md). Whisper desktop é controle externo. Manter Praat e TarsosDSP fora do app proposto, openSMILE fora da distribuição sem autorização e MediaPipe para eventual V2.
4. Emitir decisão por versão com riscos residuais, custo e alternativa. Mudança de peso, runtime ou quantização reabre o benchmark e ADR-002.
