# Matriz consolidada: Licenças, 16 KB e SBOM · B01

> **Estado geral:** `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` · `NOT_APPROVED_FOR_RELEASE`  
> **Nota:** A árvore atual contém apenas documentação (`B01`). Nenhuma dependência foi adicionada ao Gradle, compilada ou verificada em hardware físico. As versões exatas serão fixadas no catálogo de B02 sem versões dinâmicas.  
> **Referências:** [SPEC §3, §8, §10](../SPEC.md) · [Índice de auditoria](README.md) · [Excluídos](excluded-components.md)

---

## 1. Bibliotecas Android e JVM propostas (`docs/SPEC.md` §3)

| Componente | Camada / uso no Pausa | Licença típica (confirmar no POM em B02/B10) | Código nativo (`.so`) / impacto 16 KB | Estado B01 | Ações pendentes para B02 / SBOM (B10) |
|---|---|---|---|---|---|
| **Kotlin (stdlib / plugin)** | Linguagem principal | Apache-2.0 | Não (bytecode JVM/DEX) | `DOCUMENTAL_ONLY` | Fixar versão exata na matriz AGP/Kotlin/Compose em B02; incluir no SBOM em B10. |
| **Jetpack Compose + Material 3** | UI declarativa (`core/design`, `feature/*`) | Apache-2.0 | Verificar transitivos (em geral puro DEX/AAR; checar se algum artifact `androidx` traz `.so`) | `DOCUMENTAL_ONLY` | Fixar BOM/versão exata em B02; conferir APK final com analisador de 16 KB em B10. |
| **Navigation Compose** | Navegação entre telas (`app/`) | Apache-2.0 | Não | `DOCUMENTAL_ONLY` | Fixar versão exata compatível com Compose em B02; registrar no SBOM. |
| **AndroidX Lifecycle / ViewModel** | Estado e ciclo de vida | Apache-2.0 | Não | `DOCUMENTAL_ONLY` | Fixar versão exata em B02; registrar no SBOM. |
| **kotlinx.coroutines / StateFlow** | Concorrência estruturada e fluxo de estado | Apache-2.0 | Não | `DOCUMENTAL_ONLY` | Fixar versão exata em B02; registrar no SBOM. |
| **Room** | Persistência SQLite (`core/storage`) | Apache-2.0 | **Verificar** se algum artifact SQLite/Room empacota `.so` auxiliar; SQLite padrão do SO não exige `.so` próprio | `DOCUMENTAL_ONLY` | Fixar versão exata em B02; validar schema exportado e migrações em B07; inspecionar `.so` no APK em B10. |
| **DataStore Preferences** | Preferências locais (`core/storage`) | Apache-2.0 | Não (conferir transitivo protobuf lite — bytecode puro) | `DOCUMENTAL_ONLY` | Fixar versão exata em B02; verificar transitivos no SBOM em B10. |
| **Media3 (player opcional)** | Reprodução de trechos (alternativa ao player local, **ADR-004**) | Apache-2.0 | Em geral não no player básico; verificar extensões se usadas | `PENDING_ADR_004` | Decidir Media3 vs player local compatível com criptografia em ADR-004; não incluir decoders nativos extras sem auditoria 16 KB. |
| **Hilt (DI opcional)** | Injeção de dependência (**ADR-001**) | Apache-2.0 | Não | `PENDING_ADR_001` | Decidir Hilt vs DI manual leve em ADR-001; se adotado, fixar versão exata e registrar no SBOM. |
| **JUnit (4/5)** | Testes unitários (escopo `test`) | EPL-1.0 / EPL-2.0 | Não — **não empacotado no APK release** | `DOCUMENTAL_ONLY` | Garantir escopo `testImplementation` apenas; listar separadamente no SBOM de dev/build. |
| **MockK ou Truth** | Fakes/assertions de teste (escopo `test`) | Apache-2.0 | Não — **não empacotado no APK release** | `DOCUMENTAL_ONLY` | Escolher no catálogo de B02; manter apenas em `testImplementation` / `androidTestImplementation`. |

> [!TIP]
> **Dependências de teste:** `JUnit`, `MockK`/`Truth` nunca devem entrar no classpath de `implementation` de release. O SBOM de **B10** deve distinguir claramente dependências de runtime (distribuídas no APK/AAB) de dependências de teste/build.

---

## 2. Candidatas nativas e modelos (M0 / B01)

| Componente | Ficha | Licença Runtime | Licença Pesos / Checkpoints | Código nativo (`.so`) | Compatibilidade 16 KB | Risco de duplicação / bloqueio | Estado B01 |
|---|---|---|---|---|---|---|---|
| **whisper.cpp** | [whisper-cpp.md](whisper-cpp.md) | MIT | Verificar por checkpoint (`openai/whisper`, somente multilíngues `pt`) | Sim (`libwhisper.so`, `libggml.so`) | **Depende do build** (NDK r28+ ou `-Wl,-z,max-page-size=16384`); **NÃO VERIFICADO** | Baixo risco de duplicação; exige validação de SHA, NDK, RSS e G3/G6/G7 | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` |
| **sherpa-onnx** | [sherpa-onnx.md](sherpa-onnx.md) | Apache-2.0 | Variável por checkpoint PT-BR (auditar caso a caso) | Sim (`libsherpa-onnx-jni.so`, `libonnxruntime.so`) | **Upstream adicionou suporte** em releases recentes; **NÃO VERIFICADO** | **ALTO:** pode duplicar `libonnxruntime.so` se coexistir com `onnxruntime-android` | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` |
| **silero-vad** | [silero-vad.md](silero-vad.md) | MIT (código) | MIT (confirmar no tag/SHA do `.onnx`) | Não diretamente (arquivo `.onnx`) | **Herdada do runtime ONNX**; **NÃO VERIFICADO** | Requer runtime ONNX único; janela 512 amostras (32 ms) vs frame 20 ms | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` |
| **vosk-api** (`small-pt`) | [vosk-api.md](vosk-api.md) | Apache-2.0 | `small-pt`: Apache-2.0; modelo PT maior: **GPLv3 (bloqueado)** | Sim (`libvosk.so`) | **RISCO ALTO:** releases antigas usavam 4 KB; **NÃO VERIFICADO** | Risco alto de WER elevado (`small-pt`) e falta de build 16 KB oficial | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` |
| **onnxruntime-android** | [onnxruntime.md](onnxruntime.md) | MIT (+ `ThirdPartyNotices.txt`) | N/A (runtime sem pesos) | Sim (`libonnxruntime.so`, `libonnxruntime4j_jni.so`) | **Upstream adicionou suporte** em releases recentes; **NÃO VERIFICADO** | **ALTO:** risco de duplicação com `sherpa-onnx`; filtrar ABIs | `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` |

---

## 3. Componentes excluídos (referência rápida)

Ver análise completa em [excluded-components.md](excluded-components.md):

- **TarsosDSP** — GPLv3 (`EXCLUDED_COPYLEFT`)
- **Praat** — GPLv3+ (`EXCLUDED_COPYLEFT_BENCH_ONLY`)
- **openSMILE** — dual / restrição comercial (`EXCLUDED_COMMERCIAL_RESTRICTION`)
- **MediaPipe** — Apache-2.0, adiado para V2 (`DEFERRED_V2`)
- **openai/whisper (Python)** — apenas controle externo de bancada (`BENCHMARK_ONLY`)

---

## 4. Ações pendentes obrigatórias para SBOM e liberação (B10)

1. **Pin de versões e SHAs:**
   - Após B02, congelar todas as versões Android/JVM no Gradle Version Catalog (`gradle/libs.versions.toml`) sem versões dinâmicas (`+`, ranges).
   - Para todo componente nativo e modelo adotado em ADR-002, registrar repositório oficial, tag, **commit SHA exato**, e **SHA-256** dos pesos/AARs.
2. **Inspeção real de 16 KB (bloqueante para Google Play / Android 15+):**
   - Executar verificação de alinhamento ELF em **todos** os `.so` presentes no APK/AAB final (`llvm-readelf -l` e `zipalign -c -P 16`).
   - Validar execução em dispositivo/emulador com kernel de 16 KB.
   - Garantir ausência de `libonnxruntime.so` duplicada ou com versões conflitantes.
3. **Geração de SBOM reproduzível:**
   - Gerar SBOM (ex.: CycloneDX ou SPDX) diretamente do build Gradle de release em **B10**.
   - Incluir dependências transitivas nativas (`ThirdPartyNotices.txt` de ONNX Runtime, `NOTICE` de Apache-2.0, copyright MIT de `whisper.cpp`/`silero-vad`).
   - Separar claramente licenças de **runtime** vs. licenças de **pesos/checkpoints** e dependências de **teste**.
4. **Varredura de vulnerabilidades (CVEs) e rede:**
   - Executar scan de CVEs nas dependências fixadas antes da release alpha.
   - Confirmar ausência de permissão `INTERNET` no `AndroidManifest.xml` mergeado do flavor offline e ausência de SDKs de analytics/telemetria.
5. **Tela "Sobre / Licenças" (S12):**
   - Exibir atribuições completas e atualizadas de todas as bibliotecas e modelos efetivamente distribuídos.
6. **Decisão do proprietário:**
   - Confirmar licença final do Pausa, canal de distribuição (APK/AAB) e revisar manualmente o SBOM e relatórios de gate antes de qualquer assinatura ou publicação.
