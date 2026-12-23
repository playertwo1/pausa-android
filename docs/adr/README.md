# Registro inicial de decisões

As cinco propostas abaixo aguardam evidência e revisão em B01. Para aceitar, registrar data, responsável, SHA, alternativas, resultado, impacto e condição de revisão. [Fonte §§3–6 e 13](../SPEC.md).

|ADR|Proposta e alternativa|Evidência para decidir|
|---|---|---|
|001 · Arquitetura|Android nativo confirmado. Kotlin, Compose Material 3, StateFlow, Room e DataStore propostos. DI manual ou Hilt, minSdk 26 sugerido|Matriz SDK/AGP/Kotlin/NDK, custo de build e suporte ARM64. Domínio puro e features dependentes de portas|
|002 · ASR/VAD|whisper.cpp multilíngue e Silero ONNX frente a sherpa-onnx e Vosk small-pt|Licença separada por peso e runtime, G2–7, memória, tamanho e qualidade por condição|
|003 · Captura|Controlador único com mutex, AudioRecord PCM16 mono 16 kHz ou 48 kHz com resampling. Comparar MIC e UNPROCESSED|G1, rotação, interrupção e rota. UTC só no histórico, amostras para offsets, relógio monotônico para timer|
|004 · Retenção|Apagar áudio após revisão ou janela explícita de 24 h. Conservação opcional por 7/30/90 dias. Comparar player local e Media3 com arquivo protegido|Aprovação do dono, AC08/09/12, falha de chave, backup e limpeza|
|005 · Métricas|M01–06 versionadas. Limiar inicial 15 s de fala e 20 palavras para comparação textual. Meta pessoal, faixa ilustrativa 120–160|Fixture §5.2 e holdout. Separar modo, modelo, algoritmo e edição. Recalcular sem sobrescrever original|

## Contrato entre equipes

B03 fornece frames de 20 ms com dono definido e fila limitada. Priorizar escrita e invalidar métricas afetadas por perdas. Pausa manual fecha segmento e reinicia VAD. B04 fornece intervalos unidos por segmento. B05 retorna texto original, qualidade da âncora e offsets reconciliados, sem inventar tempos de palavras. B06 entrega valor anulável, motivo, cobertura, parâmetros, unidade e versão. B07 salva sessão e revisão em transação. B08 lê a revisão persistida, distingue candidato de confirmação e grava USER_EDITED. B09 compara séries compatíveis.

## Decisões do proprietário

Visibilidade pública confirmada em 23/12/2026. Antes de distribuir, definir licença, canal APK/AAB, orçamento de tamanho (meta sugerida ≤50 MB sem pesos), retenção e backup. Antes de M0 físico, escolher corpus autorizado e aparelho intermediário de 6 GB. Confirmar identidade visual, duração inicial de 180 s e metas piloto. A ausência de nota universal e de captura oculta permanece obrigatória pelos §§1 e 5.
