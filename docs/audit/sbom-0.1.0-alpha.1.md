# SBOM — Pausa Android `0.1.0-alpha.1`

**Data:** 24/12/2026  
**Revisão base:** `e764eed` (`main` — inclui módulo `:app` integrado; testes e auditoria Opus 5.6 High sobre `9f2bc32`)  
**Escopo:** `:app` (flavors `standard` e `offline`), `:core:domain`, `:core:metrics`, `:core:audio`, `:core:asr`, `:core:storage`, `:feature:onboarding`, `:feature:session`, `:feature:report`, `:feature:history`, `:feature:settings`  
**Fonte única de versões:** [gradle/libs.versions.toml](../../gradle/libs.versions.toml) (sem versões dinâmicas `+`, `latest` ou ranges)  
**Toolchain:** Gradle `8.14.3` · AGP `8.9.1` · Kotlin `2.1.20` · KSP `2.1.20-2.0.0` · `minSdk 26` · `compileSdk 36` · `targetSdk 36`

> [!WARNING]
> **Dependências nativas ausentes neste alpha:** `whisper.cpp`, `onnxruntime-android`, `silero-vad` e pesos de modelos ASR/VAD **NÃO estão empacotados** na versão `0.1.0-alpha.1` devido à ausência de `NDK`/`CMake` e de benchmark em hardware físico. Quando forem integrados em revisão futura, este SBOM deverá ser regenerado com tags, commit SHAs, SHA-256 dos pesos e verificação ELF de 16 KB.
>
> **Binários nativos `.so` transitivos do AndroidX presentes nos APKs:** Os APKs debug `standard` e `offline` do módulo `:app` empacotam `libdatastore_shared_counter.so` (via `androidx.datastore:datastore-preferences`) e `libandroidx.graphics.path.so` (via `androidx.graphics:graphics-path`, transitivo do Compose) para `arm64-v8a`, `armeabi-v7a`, `x86` e `x86_64`. O alinhamento de 16 KB desses binários é gerenciado pelas releases oficiais do AndroidX e deve ser confirmado via `zipalign`/`llvm-readelf` antes de release.

## 1. Bibliotecas pinadas (`gradle/libs.versions.toml`)

| Grupo | Artefato | Versão exata | Licença SPDX | Escopo | Status 16 KB |
|---|---|---|---|---|---|
| `org.jetbrains.kotlinx` | `kotlinx-coroutines-core` | `1.10.1` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `org.jetbrains.kotlinx` | `kotlinx-coroutines-android` | `1.10.1` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `org.jetbrains.kotlinx` | `kotlinx-serialization-json` | `1.8.0` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.compose` | `compose-bom` | `2025.04.00` | `Apache-2.0` | runtime (BOM) | N/A (BOM; sem `.so` próprio) |
| `androidx.compose.ui` | `ui` | BOM `2025.04.00` | `Apache-2.0` | runtime | Verificar transitivos no APK final |
| `androidx.compose.ui` | `ui-graphics` | BOM `2025.04.00` | `Apache-2.0` | runtime | Transitivo `androidx.graphics:graphics-path` empacota `libandroidx.graphics.path.so` (alinhamento 16 KB gerenciado pelo AndroidX; confirmar via `zipalign`/`llvm-readelf` antes de release) |
| `androidx.compose.ui` | `ui-tooling` | BOM `2025.04.00` | `Apache-2.0` | build/debug | Não empacotado em release |
| `androidx.compose.ui` | `ui-tooling-preview` | BOM `2025.04.00` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.compose.material3` | `material3` | BOM `2025.04.00` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.compose.material` | `material-icons-extended` | BOM `2025.04.00` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.compose.ui` | `ui-test-junit4` | BOM `2025.04.00` | `Apache-2.0` | test (androidTest) | Não empacotado no APK |
| `androidx.compose.ui` | `ui-test-manifest` | BOM `2025.04.00` | `Apache-2.0` | test (debug) | Não empacotado em release |
| `androidx.activity` | `activity-compose` | `1.10.1` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.navigation` | `navigation-compose` | `2.8.9` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.lifecycle` | `lifecycle-runtime-compose` | `2.8.7` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.lifecycle` | `lifecycle-viewmodel-compose` | `2.8.7` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.room` | `room-runtime` | `2.7.0` | `Apache-2.0` | runtime | Verificar transitivos no APK final |
| `androidx.room` | `room-ktx` | `2.7.0` | `Apache-2.0` | runtime | N/A (JVM/DEX puro) |
| `androidx.room` | `room-compiler` | `2.7.0` | `Apache-2.0` | build (KSP) | Não empacotado no APK |
| `androidx.room` | `room-testing` | `2.7.0` | `Apache-2.0` | test | Não empacotado no APK |
| `androidx.datastore` | `datastore-preferences` | `1.1.4` | `Apache-2.0` | runtime | Empacota `libdatastore_shared_counter.so` (alinhamento 16 KB gerenciado pelo AndroidX; confirmar via `zipalign`/`llvm-readelf` antes de release) |
| `junit` | `junit` | `4.13.2` | `EPL-1.0` | test | Não empacotado no APK |
| `org.jetbrains.kotlinx` | `kotlinx-coroutines-test` | `1.10.1` | `Apache-2.0` | test | Não empacotado no APK |
| `androidx.test.ext` | `junit` | `1.2.1` | `Apache-2.0` | test (androidTest) | Não empacotado no APK |
| `androidx.test.espresso` | `espresso-core` | `3.6.1` | `Apache-2.0` | test (androidTest) | Não empacotado no APK |

## 2. Plugins de build (`gradle/libs.versions.toml`)

| ID do plugin | Versão exata | Licença SPDX | Escopo | Status 16 KB |
|---|---|---|---|---|
| `com.android.application` | `8.9.1` | `Apache-2.0` | build | N/A (ferramenta de build) |
| `com.android.library` | `8.9.1` | `Apache-2.0` | build | N/A (ferramenta de build) |
| `org.jetbrains.kotlin.android` | `2.1.20` | `Apache-2.0` | build | N/A (ferramenta de build) |
| `org.jetbrains.kotlin.jvm` | `2.1.20` | `Apache-2.0` | build | N/A (ferramenta de build) |
| `org.jetbrains.kotlin.plugin.compose` | `2.1.20` | `Apache-2.0` | build | N/A (ferramenta de build) |
| `org.jetbrains.kotlin.plugin.serialization` | `2.1.20` | `Apache-2.0` | build | N/A (ferramenta de build) |
| `com.google.devtools.ksp` | `2.1.20-2.0.0` | `Apache-2.0` | build | N/A (ferramenta de build) |

## 3. Binários nativos transitivos presentes nos APKs (`:app`)

| Biblioteca nativa (`.so`) | Origem | ABIs nos APKs debug (`standard`/`offline`) | Alinhamento 16 KB |
|---|---|---|---|
| `libdatastore_shared_counter.so` | `androidx.datastore:datastore-preferences` (`1.1.4`) | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` | Gerenciado pela release oficial AndroidX; confirmar via `zipalign`/`llvm-readelf` antes de release |
| `libandroidx.graphics.path.so` | `androidx.graphics:graphics-path` (transitivo do Compose / `ui-graphics`) | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` | Gerenciado pela release oficial AndroidX; confirmar via `zipalign`/`llvm-readelf` antes de release |

## 4. Componentes nativos e pesos (NÃO incluídos em `0.1.0-alpha.1`)

| Componente | Motivo da ausência | Status neste alpha |
|---|---|---|
| `whisper.cpp` (`libwhisper.so`, `libggml.so`) | Ausência de NDK/CMake local e de benchmark em aparelho físico | `NOT_PACKAGED` (`BLOCKED`) |
| `onnxruntime-android` (`libonnxruntime.so`) | Ausência de NDK/benchmark físico e validação de 16 KB | `NOT_PACKAGED` (`BLOCKED`) |
| `silero-vad` (modelo `.onnx`) | Depende de runtime ONNX e corpus PT-BR consentido (`G2`) | `NOT_PACKAGED` (`BLOCKED`) |
| Pesos ASR PT-BR | Depende de seleção final via benchmark (`G3`/`G6`/`G7`) | `NOT_PACKAGED` (`BLOCKED`) |

## 5. Pendências antes de release pública (`AC14`)

- Confirmar ausência de bibliotecas nativas `.so` não alinhadas a 16 KB nos artefatos finais (`zipalign -c -P 16` e `llvm-readelf -l`).
- Executar varredura de CVEs nas dependências transitivas resolvidas pelo build de release.
- Atualizar este SBOM e [third-party-notices.md](third-party-notices.md) caso bibliotecas nativas ou modelos sejam adicionados em versões futuras.
- Consultar [matriz-licencas-16kb.md](matriz-licencas-16kb.md) e [excluded-components.md](excluded-components.md) para componentes excluídos (GPLv3 / restrição comercial).
