# Auditoria documental: `ggml-org/whisper.cpp`

> **Estado atual:** `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` · `NOT_APPROVED_FOR_RELEASE`  
> **Papel no Pausa:** Candidato A — spike prioritário de ASR local offline via NDK/JNI (`core/asr`).  
> **Referências:** [SPEC §4.3, §8, §10](../SPEC.md) · [Protocolo M0](../benchmark/README.md) · [Índice de auditoria](README.md)

---

## 1. Origem oficial e rastreabilidade

| Campo | Valor / estado |
|---|---|
| Repositório oficial | [ggml-org/whisper.cpp](https://github.com/ggml-org/whisper.cpp) |
| Mantenedor | organização `ggml-org` (Georgi Gerganov e contribuidores) |
| Licença | [LICENSE](https://github.com/ggml-org/whisper.cpp/blob/master/LICENSE) |
| Exemplo Android | [examples/whisper.android](https://github.com/ggml-org/whisper.cpp/tree/master/examples/whisper.android) |
| Tag / release fixada | **PENDENTE** — não clonado neste ambiente |
| Commit SHA exato | **PENDENTE** — exigir pin de SHA em clone externo auditado |
| Data da referência documental | 22/12/2026 (`docs/SPEC.md` §8) + checagem documental pública |
| Notice / Third-party / SECURITY | **PENDENTE** — inspecionar `LICENSE`, `NOTICE`, `SECURITY`, scripts CMake/Gradle e dependências transitivas antes de executar qualquer script |
| Build físico / benchmark M0 | **NÃO EXECUTADO** (`BLOCKED_NO_NDK_AND_DEVICE`) |

## 2. Licenças (Runtime vs. Pesos / Checkpoints)

| Camada | Licença indicada | Riscos e ações pendentes |
|---|---|---|
| **Runtime (`whisper.cpp` / `ggml`)** | **MIT** | Permissiva; exige manter aviso de copyright e texto da licença nos avisos de terceiros do app (`NOTICE`/SBOM em B10). |
| **Pesos / checkpoints (`ggml-*.bin` multilíngues `tiny`/`base`/etc.)** | **Verificar por checkpoint e conversão** | Os modelos Whisper multilíngues vêm de `openai/whisper` (revisar model card e licença do checkpoint específico antes de distribuir ou listar no manifesto). Modelos convertidos/quantizados por terceiros exigem confirmação de proveniência e SHA-256. **Não baixar de espelhos sem comprovação de origem.** |
| **Restrição de idioma** | N/A | **PROIBIDO** usar variantes `.en`. Usar somente modelos multilíngues com idioma `pt` e tarefa `transcribe` (nunca `translate`). |

## 3. ABI, CMake e SDK

| Item | Situação documental | Ação / gate futuro |
|---|---|---|
| **ABIs alvo** | `arm64-v8a` prioritário; `x86_64` apenas para emulador se compilado e suportado | Evitar empacotar ABI não testada ou quebrada. Validar tamanho do APK sem pesos (meta ≤ 50 MB). |
| **Build system** | CMake via Android NDK (`add_subdirectory` ou build isolado de `libwhisper.so` / `libggml.so`) | Fixar versão exata do CMake e do NDK no catálogo Gradle após B02; não usar flags/versões dinâmicas. |
| **minSdk / targetSdk** | `minSdk 26` proposto (`docs/SPEC.md` §3); `compileSdk`/`targetSdk` conforme SDK estável vigente | Validar compatibilidade da toolchain AGP/Kotlin/Compose/NDK na matriz de B02. |
| **Backends opcionais (OpenCL/Vulkan/NNAPI)** | Fora do escopo inicial | Não habilitar aceleração GPU/NPU sem benchmark comparável e auditoria de drivers/licenças. |

## 4. Suporte a páginas de memória de 16 KB

- **Requisito:** Apps com bibliotecas nativas (`.so`) em dispositivos ARM64 com Android 15+ (API 35+) e Google Play exigem alinhamento de segmentos ELF em **16 KB (`0x4000`)**.
- **Situação do upstream:** `whisper.cpp` gera bibliotecas compartilhadas (`libwhisper.so`, `libggml.so`). A compatibilidade depende da toolchain e flags de linkagem usadas na compilação:
  - **NDK r28+** aplica alinhamento de 16 KB por padrão para bibliotecas compartilhadas.
  - Em NDKs anteriores, é necessário forçar `-Wl,-z,max-page-size=16384` via `ANDROID_LDFLAGS` / CMake.
- **Estado atual:** **NÃO VERIFICADO** (sem NDK nem `.so` compilado neste ambiente).
- **Verificação obrigatória futura:** Executar `llvm-readelf -l` (ou ferramenta oficial Android de verificação 16 KB / `zipalign -c -P 16`) em todos os `.so` empacotados no APK/AAB e testar carregamento em ambiente 16 KB.

## 5. Memória, threads, cancelamento, timestamps e erros

| Aspecto | Avaliação documental | Risco / requisito do Pausa |
|---|---|---|
| **Memória (RSS)** | Depende do tamanho do modelo (`tiny` vs `base`), quantização (ex.: `q5_1`, `q8_0`) e comprimento do bloco de áudio | Meta piloto G7: pico RSS ≤ **600 MB** no processamento de 3 min. Medir em S25 Ultra e intermediário de 6 GB. |
| **Threads** | Configurável em runtime via parâmetros de inferência | Definir limite seguro para evitar contenção térmica/UI e jank; registrar contagem exata no benchmark. |
| **Cancelamento** | API nativa suporta abort callback | Obrigatório cancelar inferência ao acionar "Cancelar" em S07 ou destruir sessão (`core/asr`), liberando buffers em `finally`. |
| **Timestamps** | Suporte a timestamps de segmento; timestamps por palavra exigem validação específica (não assumir exatidão) | Reconciliar offsets absolutos entre janelas de 20–30 s com overlap (~1 s). Rotular como aproximado quando aplicável (G6: erro mediano ≤ 250 ms, P90 ≤ 750 ms). |
| **Erros e alucinação** | Pode repetir frases em silêncio ou ruído longo | Mitigar com VAD prévio (Silero), sem induzir muletas no prompt padrão, e filtrar repetições sem fabricar texto. |
| **Streaming** | **Não assumir streaming real** | Uso MVP é offline pós-sessão. |

## 6. Riscos de telemetria, rede e permissões

- **Runtime C++:** Em princípio não requer rede nem coleta telemetria própria para inferência local.
- **Exemplo Android / scripts:** **PENDENTE DE AUDITORIA** — revisar `examples/whisper.android`, scripts de download de modelos e `AndroidManifest.xml` para confirmar ausência de analytics, permissões desnecessárias ou código de rede oculto.
- **Flavor offline:** Nenhuma permissão `INTERNET` deve vazar para o flavor offline do Pausa. Download de modelos deve ser exclusivo de código próprio do Pausa, via HTTPS allowlist + manifesto assinado + SHA-256 + `rename` atômico.

## 7. Critério para aprovação futura (saída de `BLOCKED`)

Para mudar este candidato de `DOCUMENTAL_ONLY` / `NOT_APPROVED_FOR_RELEASE` para aprovação em **ADR-002**:

1. Clonar `ggml-org/whisper.cpp` em diretório externo de pesquisa e fixar **tag + commit SHA exato**.
2. Inspecionar `LICENSE`, `NOTICE`, `SECURITY`, `CMakeLists.txt`, exemplo Android e scripts auxiliares.
3. Registrar model card, origem oficial, licença e SHA-256 de cada checkpoint PT-BR candidato (sem usar espelhos não verificados).
4. Compilar exemplo Android/módulo JNI em modo release com NDK r28+ e comprovar alinhamento ELF **16 KB** em todos os `.so` (`arm64-v8a`).
5. Executar benchmark físico M0 ([protocolo](../benchmark/README.md)) em S25 Ultra e aparelho intermediário de 6 GB RAM, em modo avião, atendendo aos gates **G3** (WER verbatim ≤ 20% quieto / ≤ 30% moderado), **G6** (timestamps) e **G7** (latência p95 ≤ 90 s / ≤ 180 s, RSS ≤ 600 MB).
6. Gerar entrada completa no SBOM e avisos de terceiros em **B10**.
