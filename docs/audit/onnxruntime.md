# Auditoria documental: `microsoft/onnxruntime`

> **Estado atual:** `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` · `NOT_APPROVED_FOR_RELEASE`  
> **Papel no Pausa:** Runtime de inferência para `silero-vad` (`core/audio`) e eventual suporte a `sherpa-onnx` (`core/asr`).  
> **Referências:** [SPEC §4.2, §8, §10](../SPEC.md) · [Silero VAD](silero-vad.md) · [sherpa-onnx](sherpa-onnx.md) · [Índice de auditoria](README.md)

---

## 1. Origem oficial e rastreabilidade

| Campo | Valor / estado |
|---|---|
| Repositório oficial | [microsoft/onnxruntime](https://github.com/microsoft/onnxruntime) |
| Artefato Android oficial | `com.microsoft.onnxruntime:onnxruntime-android` (Maven Central) |
| Mantenedor | Microsoft Corporation |
| Versão / tag fixada | **PENDENTE** — não resolvido nem baixado neste ambiente |
| Commit SHA exato | **PENDENTE** — exigir pin de versão exata no catálogo Gradle (sem versão dinâmica) |
| Data da referência documental | 22/12/2026 (`docs/SPEC.md` §8) + checagem documental pública |
| Notice / Third-party / SECURITY | **PENDENTE** — inspecionar `LICENSE`, `ThirdPartyNotices.txt` e CVEs da release escolhida antes de empacotar |
| Build físico / benchmark M0 | **NÃO EXECUTADO** (`BLOCKED_NO_NDK_AND_DEVICE`) |

## 2. Licenças (Runtime vs. Dependências transitivas)

| Camada | Licença indicada | Riscos e ações pendentes |
|---|---|---|
| **Core / AAR Android (`onnxruntime-android`)** | **MIT** | Permissiva; permite uso comercial/distribuição mantendo avisos de copyright. |
| **Componentes de terceiros embutidos no AAR** | **Mistas (permissivas em geral)** | Revisar obrigatoriamente `ThirdPartyNotices.txt` da release exata para compor o SBOM e tela "Sobre/licenças" (S12) em **B10**. |
| **Pesos / modelos** | N/A | O runtime não inclui modelos. Licenças dos grafos `.onnx` são auditadas separadamente (ex.: [silero-vad.md](silero-vad.md), [sherpa-onnx.md](sherpa-onnx.md)). |

> [!IMPORTANT]
> **Risco de empacotamento duplicado (diretriz de `docs/audit/README.md`):**  
> Se o app utilizar `silero-vad` com `onnxruntime-android` **E** também `sherpa-onnx` (que frequentemente embarca sua própria `libonnxruntime.so`), há risco grave de:
> 1. **Aumento desnecessário do APK** (estourando a meta ≤ 50 MB sem pesos).
> 2. **Conflito de símbolos / carregamento JNI** em runtime (`dlopen` carregando versão incorreta da `.so`).
>
> **Ação obrigatória em ADR-002:** se `sherpa-onnx` for selecionado, avaliar executar Silero VAD pelo próprio runtime/API do `sherpa-onnx` ou alinhar exatamente uma única `libonnxruntime.so` compartilhada. Se `whisper.cpp` for selecionado para ASR, usar **apenas uma** instância reduzida do `onnxruntime-android` dedicada ao Silero VAD.

## 3. ABI, CMake e SDK

| Item | Situação documental | Ação / gate futuro |
|---|---|---|
| **ABIs alvo** | AAR oficial inclui múltiplas ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) | Aplicar `abiFilters` para manter apenas `arm64-v8a` (e `x86_64` apenas em flavor/emulador se necessário) e reduzir tamanho do APK. |
| **Build reduzido (ops mínimos)** | `docs/SPEC.md` §8 recomenda selecionar runtime reduzido conforme operadores exigidos | Avaliar se build customizado (apenas ops de Silero VAD) compensa o custo de manutenção vs AAR padrão `onnxruntime-android` filtrado por ABI. |
| **minSdk / targetSdk** | `minSdk 26` proposto (`docs/SPEC.md` §3) | Validar API level mínimo exigido pela versão exata do AAR na matriz de B02. |

## 4. Suporte a páginas de memória de 16 KB

- **Requisito:** `libonnxruntime.so` e `libonnxruntime4j_jni.so` devem ter alinhamento ELF de **16 KB (`0x4000`)** para Android 15+ / Google Play.
- **Situação do upstream:** Releases antigas de `onnxruntime-android` foram compiladas com alinhamento de 4 KB, causando falhas de carregamento (`UnsatisfiedLinkError`) e rejeição na Play Console. Versões mais recentes do `microsoft/onnxruntime` incorporaram suporte nativo a páginas de memória de **16 KB**.
- **Estado atual:** **NÃO VERIFICADO** (sem AAR inspecionado nem NDK neste ambiente).
- **Verificação obrigatória futura:** Fixar versão exata pós-suporte 16 KB, extrair o AAR/APK e executar `llvm-readelf -l` (e `zipalign -c -P 16`) em `libonnxruntime.so` e `libonnxruntime4j_jni.so`.

## 5. Memória, threads, cancelamento, timestamps e erros

| Aspecto | Avaliação documental | Risco / requisito do Pausa |
|---|---|---|
| **Memória (RSS)** | Overhead do ambiente (`OrtEnvironment` + `OrtSession`) + arenas de memória | Configurar arenas/opções de sessão adequadas para áudio curto; reutilizar uma única instância de `OrtEnvironment`. |
| **Threads** | Controlável via `SessionOptions.setIntraOpNumThreads` / `setInterOpNumThreads` | Fixar valores baixos para Silero VAD (evitar disputa com UI/AudioRecord). |
| **Cancelamento** | `OrtSession.run` em si é síncrono por bloco; `RunOptions` permite interrupção cooperativa em execuções longas | Como Silero opera em blocos de 32 ms, cancelar entre frames e fechar `OrtSession`/`OnnxTensor` em `finally`. |
| **Erros** | Lança `OrtException` (Java/Kotlin) em caso de shape/tipo/op inválido | Capturar e converter em erro tipado no domínio (`core/audio`), nunca propagar stacktrace bruto para a UI (S14). |
| **Timestamps** | Não aplicável diretamente (responsabilidade do adaptador do modelo). | — |

## 6. Riscos de telemetria, rede e permissões

- **Runtime Android:** `onnxruntime-android` executa inferência localmente no dispositivo, sem exigir permissão `INTERNET` e sem telemetria obrigatória de áudio/conteúdo.
- **Auditoria pendente:** Inspecionar `AndroidManifest.xml` do AAR, regras ProGuard/R8 e dependências transitivas na versão fixada.

## 7. Critério para aprovação futura (saída de `BLOCKED`)

Para mudar este componente de `DOCUMENTAL_ONLY` / `NOT_APPROVED_FOR_RELEASE` para aprovação em **ADR-002**:

1. Fixar **versão exata** de `com.microsoft.onnxruntime:onnxruntime-android` no catálogo Gradle (sem `+` ou ranges).
2. Inspecionar `LICENSE`, `ThirdPartyNotices.txt` e scan de CVEs da versão escolhida.
3. Confirmar **ausência de duplicação** de `libonnxruntime.so` com `sherpa-onnx` (caso ambos estejam presentes).
4. Comprovar **alinhamento ELF 16 KB** em `libonnxruntime.so` e `libonnxruntime4j_jni.so` com `llvm-readelf -l` e `zipalign -c -P 16`.
5. Medir impacto real de tamanho no APK/AAB (meta ≤ 50 MB sem pesos) e RSS em aparelho físico.
6. Integrar versão, hashes e notices de terceiros no SBOM em **B10**.
