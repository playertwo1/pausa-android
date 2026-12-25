# Auditoria documental: `snakers4/silero-vad`

> **Estado atual:** `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` · `NOT_APPROVED_FOR_RELEASE`  
> **Papel no Pausa:** Candidato prioritário de VAD local (`core/audio`) para detecção de fala/silêncio em 16 kHz.  
> **Referências:** [SPEC §4.2, §8, §10](../SPEC.md) · [Protocolo M0](../benchmark/README.md) · [Índice de auditoria](README.md)

---

## 1. Origem oficial e rastreabilidade

| Campo | Valor / estado |
|---|---|
| Repositório oficial | [snakers4/silero-vad](https://github.com/snakers4/silero-vad) |
| Mantenedor | Silero Team (`snakers4`) |
| Licença | [LICENSE](https://github.com/snakers4/silero-vad/blob/master/LICENSE) |
| Tag / release fixada | **PENDENTE** — não clonado neste ambiente (confirmar v5/v6 e arquivo `silero_vad.onnx` exato) |
| Commit SHA exato | **PENDENTE** — exigir pin de SHA e SHA-256 do arquivo `.onnx` |
| Data da referência documental | 22/12/2026 (`docs/SPEC.md` §8) + checagem documental pública |
| Notice / Model card / SECURITY | **PENDENTE** — revisar model card, versão do modelo, estrutura de tensores (estado recorrente/contexto) e scripts do repositório |
| Build físico / benchmark M0 | **NÃO EXECUTADO** (`BLOCKED_NO_NDK_AND_DEVICE`) |

## 2. Licenças (Runtime vs. Pesos / Checkpoints)

| Camada | Licença indicada | Riscos e ações pendentes |
|---|---|---|
| **Código e utilitários (`silero-vad`)** | **MIT** | Permissiva; preservar aviso de copyright e texto MIT em `NOTICE`/SBOM. |
| **Modelo (`silero_vad.onnx`)** | **MIT** (conforme repositório oficial) | Confirmar no SHA/tag fixado que o artefato `.onnx` específico está sob a mesma licença MIT e registrar SHA-256 no manifesto. |
| **Runtime de execução (`ONNX Runtime`)** | **MIT** (+ `ThirdPartyNotices.txt`) | Silero VAD **não traz runtime próprio para Android**; depende de `microsoft/onnxruntime` (ou execução via `sherpa-onnx` se este for escolhido). Evitar duplicar `libonnxruntime.so`. Ver [onnxruntime.md](onnxruntime.md). |

## 3. ABI, CMake e SDK

| Item | Situação documental | Ação / gate futuro |
|---|---|---|
| **Formato do modelo** | ONNX (`silero_vad.onnx`), tamanho reduzido (ordem de poucos MB) | Validar compatibilidade com build reduzido/completo do ONNX Runtime (operadores LSTM/controle de fluxo). |
| **ABIs / CMake / SDK** | Herdadas do runtime ONNX escolhido | Priorizar `arm64-v8a` e `minSdk 26` proposto; Silero em si é apenas o grafo/pesos ONNX. |
| **Contrato de entrada (16 kHz)** | Taxa **16.000 Hz** mono float32; janela típica de **512 amostras (32 ms)** em versões recentes (+ buffer de contexto de 64 amostras conforme layout v5/v6) | O `AudioRecord` do Pausa opera com blocos de **20 ms (320 amostras a 16 kHz)** (`docs/SPEC.md` §4.1). O adaptador em `core/audio` **DEVE** agregar frames até o tamanho exato exigido pelo modelo fixado e rejeitar janelas fora da especificação. |

## 4. Suporte a páginas de memória de 16 KB

- **O modelo `.onnx`:** É um arquivo de dados (pesos/grafo), **não é um binário ELF** e não sofre restrição de página de 16 KB diretamente.
- **Dependência nativa:** A conformidade 16 KB é **100% determinada pelo runtime** que carrega `silero_vad.onnx` (ex.: `onnxruntime-android` ou `libonnxruntime.so` dentro de `sherpa-onnx`).
- **Estado atual:** **NÃO VERIFICADO** (`BLOCKED_NO_NDK_AND_DEVICE`).
- **Verificação obrigatória futura:** Validar alinhamento 16 KB do runtime ONNX selecionado (ver [onnxruntime.md](onnxruntime.md)).

## 5. Memória, threads, cancelamento, timestamps e erros

| Aspecto | Avaliação documental | Risco / requisito do Pausa |
|---|---|---|
| **Memória (RSS)** | Modelo pequeno e leve; overhead principal vem do runtime ONNX | Medir RSS isolado e combinado com o ASR escolhido (meta **G7**: ≤ 600 MB total). |
| **Threads** | Execução rápida por janela de 32 ms em 1 thread CPU na maioria dos dispositivos móveis | Fixar `intraOpNumThreads` baixo (ex.: 1–2) para não disputar CPU com UI/captura em tempo real. |
| **Estado recorrente (stateful)** | Mantém estado interno (LSTM/contexto) entre janelas consecutivas | **Obrigatório** chamar reset de estados no início de cada sessão e **após cada pausa manual** (`docs/SPEC.md` §4.2). |
| **Cancelamento** | Inferência por janela é curta; interrompível entre frames | Fechar sessão ONNX e liberar tensores/buffers em `finally`. |
| **Timestamps e pausas** | Precisão alinhada à janela (32 ms) | Aplicar histerese de entrada/saída calibrada no corpus. Silêncios interiores < 200 ms podem ser unidos; pausas elegíveis começam em **300 ms** (parâmetro versionado). Validar **G2** (F1 ≥ 0,90 quieto / ≥ 0,80 moderado; MAE fronteira ≤ 150 ms). |
| **Ruído e respiração** | Pode classificar respiração forte ou ruído impulsivo como fala se limiar for baixo | Avaliar no corpus PT-BR; fallback de energia serve apenas para indicador aproximado, nunca para declarar pausa precisa. |

## 6. Riscos de telemetria, rede e permissões

- **Modelo `.onnx`:** Sem capacidade própria de rede, telemetria ou acesso a permissões.
- **Execução:** 100% local via ONNX Runtime.
- **Proveniência:** Não baixar `silero_vad.onnx` em tempo de execução de URLs mutáveis (ex.: branch `master`). Fixar versão, copiar ou incluir em manifesto assinado com SHA-256 verificado.

## 7. Critério para aprovação futura (saída de `BLOCKED`)

Para mudar este candidato de `DOCUMENTAL_ONLY` / `NOT_APPROVED_FOR_RELEASE` para aprovação em **ADR-002**:

1. Fixar **tag + commit SHA exato** de `snakers4/silero-vad` e o **SHA-256** do arquivo `silero_vad.onnx` selecionado.
2. Confirmar assinatura exata de entradas/saídas ONNX (sample rate, window size, context size, tensores de estado recorrente).
3. Validar integração com o runtime ONNX escolhido (sem duplicação de `.so`) e compatibilidade **16 KB** desse runtime.
4. Implementar testes unitários/integrados cobrindo: silêncio, ruído extremo, respiração, fronteira 299/300 ms, união < 200 ms e reset pós-pausa manual.
5. Executar benchmark físico M0 ([protocolo](../benchmark/README.md)) e comprovar gate **G2** (F1 ≥ 0,90 quieto, ≥ 0,80 ruído moderado, MAE de fronteira ≤ 150 ms) e **AC06**.
6. Incluir licença MIT e versão/hash no SBOM em **B10**.
