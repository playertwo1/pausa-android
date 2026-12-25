# Auditoria documental: `k2-fsa/sherpa-onnx`

> **Estado atual:** `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` · `NOT_APPROVED_FOR_RELEASE`  
> **Papel no Pausa:** Candidato B — alternativa de ASR e VAD offline via ONNX Runtime (`core/asr`).  
> **Referências:** [SPEC §4.3, §8, §10](../SPEC.md) · [Protocolo M0](../benchmark/README.md) · [Índice de auditoria](README.md)

---

## 1. Origem oficial e rastreabilidade

| Campo | Valor / estado |
|---|---|
| Repositório oficial | [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) |
| Documentação oficial | [k2-fsa.github.io/sherpa/onnx](https://k2-fsa.github.io/sherpa/onnx/) |
| Artefato / POM | [pom.xml](https://github.com/k2-fsa/sherpa-onnx/blob/master/pom.xml) |
| Issue de referência (Whisper offline) | [k2-fsa/sherpa-onnx#715](https://github.com/k2-fsa/sherpa-onnx/issues/715) |
| Mantenedor | organização `k2-fsa` |
| Tag / release fixada | **PENDENTE** — não clonado neste ambiente |
| Commit SHA exato | **PENDENTE** — exigir pin de SHA em clone externo auditado |
| Data da referência documental | 22/12/2026 (`docs/SPEC.md` §8) + checagem documental pública |
| Notice / Third-party / SECURITY | **PENDENTE** — auditar dependências transitivas, binários pré-compilados em AAR e scripts de exportação antes de executar |
| Build físico / benchmark M0 | **NÃO EXECUTADO** (`BLOCKED_NO_NDK_AND_DEVICE`) |

## 2. Licenças (Runtime vs. Pesos / Checkpoints)

| Camada | Licença indicada | Riscos e ações pendentes |
|---|---|---|
| **Framework / runtime (`sherpa-onnx`)** | **Apache-2.0** | Permissiva; exige preservar avisos de copyright, `LICENSE` e `NOTICE` quando aplicável. |
| **Dependência nativa (`ONNX Runtime`)** | **MIT** (+ `ThirdPartyNotices.txt`) | **Atenção crítica:** evitar empacotamento duplicado de `libonnxruntime.so` caso Silero VAD e `sherpa-onnx` coexistam no app. Ver ficha [onnxruntime.md](onnxruntime.md). |
| **Pesos / checkpoints (Whisper ONNX exportado ou outros modelos PT-BR)** | **Variável por checkpoint** | A licença Apache-2.0 do framework **não cobre automaticamente os pesos**. Cada checkpoint (ex.: Whisper `tiny`/`base` convertido para ONNX ou modelos comunitários PT-BR) exige auditoria individual de origem, model card, licença de uso comercial e SHA-256. |

## 3. ABI, CMake e SDK

| Item | Situação documental | Ação / gate futuro |
|---|---|---|
| **ABIs alvo** | Suporte Android documentado (`arm64-v8a`, outras dependendo da release/AAR) | Priorizar `arm64-v8a`; `x86_64` apenas para emulador se suportado e dentro do orçamento de tamanho. |
| **Build system** | CMake/NDK ou AAR/bindings Kotlin/Java oficiais | Verificar se o AAR empacota `libonnxruntime.so` próprio e como reconciliar com Silero VAD para evitar conflito de símbolos ou duplicação de dezenas de MB. |
| **minSdk / targetSdk** | `minSdk 26` proposto (`docs/SPEC.md` §3) | Validar API level mínimo do AAR/build escolhido e compatibilidade com AGP/Kotlin/Compose em B02. |

## 4. Suporte a páginas de memória de 16 KB

- **Requisito:** Todos os `.so` empacotados (`libsherpa-onnx-jni.so`, `libonnxruntime.so` e transitivos) devem ter alinhamento ELF de **16 KB (`0x4000`)** para Android 15+ / Google Play.
- **Situação do upstream:** Releases mais recentes do `sherpa-onnx` adicionaram suporte explícito a páginas de 16 KB no Android (relacionado à issue pública `#2520` do repositório, com atualização do ONNX Runtime embarcado). Versões antigas apresentavam falhas de carregamento (`dlopen failed`) em dispositivos/emuladores 16 KB.
- **Estado atual:** **NÃO VERIFICADO** (sem AAR baixado, NDK ou aparelho físico neste ambiente).
- **Verificação obrigatória futura:** Fixar release pós-suporte 16 KB, inspecionar cada `.so` do APK/AAB com `llvm-readelf -l` e `zipalign -c -P 16`, e testar em dispositivo/emulador 16 KB.

## 5. Memória, threads, cancelamento, timestamps e erros

| Aspecto | Avaliação documental | Risco / requisito do Pausa |
|---|---|---|
| **Memória (RSS)** | Modelos Whisper ONNX quantizados (`int8`) ainda exigem encoder + decoder em memória além do overhead do ONNX Runtime | Medir pico RSS contra meta **G7** (≤ 600 MB) em sessão de 3 min. |
| **Threads** | Configurável via `numThreads` na API de configuração | Ajustar e documentar impacto térmico e latência p50/p95 no benchmark. |
| **Cancelamento** | Precisa ser verificado na API JNI/Kotlin para decodificação offline de segmentos longos | O Pausa exige cancelamento confiável em S07 (`core/asr`). Se a chamada nativa bloquear sem abort, o candidato sofre penalidade ou precisa de segmentação curta. |
| **Timestamps** | Depende da arquitetura do modelo (Whisper offline não necessariamente entrega timestamps de palavra confiáveis sem configuração/suporte específico) | Não inventar tempos por palavra; verificar cobertura e precisão contra gate **G6**. |
| **Streaming** | **Streaming é capacidade do modelo, não do framework por si** | Não assumir streaming PT-BR sem checkpoint PT-BR licenciado e validado. |
| **Erros** | Validar tratamento de áudio vazio, silencioso, clipping e falha de carregamento do modelo | Garantir que falhas retornem estado explícito (`UNAVAILABLE`/erro), nunca zero ou crash nativo. |

## 6. Riscos de telemetria, rede e permissões

- **Runtime local:** Projetado para execução 100% offline após presença do modelo local.
- **Dependências e scripts:** **PENDENTE DE AUDITORIA** — revisar `pom.xml`, scripts de exportação em Python (`sherpa-onnx/scripts/whisper`), exemplos Android e permissões do AAR antes de integrar.
- **Política de rede do Pausa:** O app não deve delegar download de modelos ao framework nem incluir permissão `INTERNET` no flavor offline.

## 7. Critério para aprovação futura (saída de `BLOCKED`)

Para mudar este candidato de `DOCUMENTAL_ONLY` / `NOT_APPROVED_FOR_RELEASE` para aprovação em **ADR-002**:

1. Clonar `k2-fsa/sherpa-onnx` externamente e fixar **tag + commit SHA exato** (release com suporte declarado a 16 KB).
2. Confirmar ausência de conflito/duplicação de `libonnxruntime.so` caso Silero VAD seja usado simultaneamente.
3. Auditar licença, model card, proveniência e SHA-256 de cada checkpoint PT-BR avaliado (separado do Apache-2.0 do framework).
4. Compilar/testar integração Android em release e comprovar alinhamento ELF **16 KB** em todos os `.so` empacotados.
5. Verificar comportamento real de **cancelamento JNI**, timestamps e tratamento de erro.
6. Executar benchmark físico M0 ([protocolo](../benchmark/README.md)) comparando com `whisper.cpp` e `vosk-api` nos gates **G3**, **G6** e **G7**.
7. Registrar todas as dependências transitivas e licenças no SBOM em **B10**.
