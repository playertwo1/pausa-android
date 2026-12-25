# Third-Party Notices — Pausa Android `0.1.0-alpha.1`

**Data:** 24/12/2026  
**Revisão base:** `9f2bc32` (`main`)  
**Inventário completo de versões:** [sbom-0.1.0-alpha.1.md](sbom-0.1.0-alpha.1.md)

Este documento consolida os avisos de licença das bibliotecas de terceiros efetivamente declaradas e incluídas no build `0.1.0-alpha.1`.

> [!NOTE]
> Bibliotecas nativas (`whisper.cpp`, `onnxruntime-android`, `silero-vad`) e pesos de modelos **não estão empacotados** neste alpha. Quando forem integrados, seus respectivos avisos MIT/Apache-2.0 e `ThirdPartyNotices.txt` serão adicionados aqui e na tela **Sobre / Licenças (S12)**.

---

## 1. Bibliotecas sob `Apache-2.0` (Runtime, Build e Testes Android)

As seguintes famílias de bibliotecas são licenciadas sob a **Apache License, Version 2.0** (`https://www.apache.org/licenses/LICENSE-2.0`):

### Runtime e UI
- **Kotlin / Kotlinx** (Copyright JetBrains s.r.o. and Kotlin Programming Language contributors)
  - `org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1`
  - `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1`
  - `org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0`
- **AndroidX / Jetpack Compose** (Copyright The Android Open Source Project)
  - `androidx.compose:compose-bom:2025.04.00`
  - `androidx.compose.ui:ui` (BOM `2025.04.00`)
  - `androidx.compose.ui:ui-graphics` (BOM `2025.04.00`)
  - `androidx.compose.ui:ui-tooling-preview` (BOM `2025.04.00`)
  - `androidx.compose.material3:material3` (BOM `2025.04.00`)
  - `androidx.compose.material:material-icons-extended` (BOM `2025.04.00`)
  - `androidx.activity:activity-compose:1.10.1`
  - `androidx.navigation:navigation-compose:2.8.9`
  - `androidx.lifecycle:lifecycle-runtime-compose:2.8.7`
  - `androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7`
- **AndroidX Room** (Copyright The Android Open Source Project)
  - `androidx.room:room-runtime:2.7.0`
  - `androidx.room:room-ktx:2.7.0`
- **AndroidX DataStore** (Copyright The Android Open Source Project)
  - `androidx.datastore:datastore-preferences:1.1.4`

### Ferramentas de Build e Geração de Código (não distribuídas no APK)
- `com.android.application:8.9.1`, `com.android.library:8.9.1` (Google / AOSP)
- `org.jetbrains.kotlin.*:2.1.20` (JetBrains s.r.o.)
- `com.google.devtools.ksp:2.1.20-2.0.0` (Google)
- `androidx.room:room-compiler:2.7.0` (The Android Open Source Project)
- `androidx.compose.ui:ui-tooling` (BOM `2025.04.00`, debug apenas)

### Dependências de Teste sob `Apache-2.0` (não distribuídas no APK)
- `org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1` (JetBrains s.r.o.)
- `androidx.room:room-testing:2.7.0` (The Android Open Source Project)
- `androidx.compose.ui:ui-test-junit4` (BOM `2025.04.00`)
- `androidx.compose.ui:ui-test-manifest` (BOM `2025.04.00`)
- `androidx.test.ext:junit:1.2.1` (The Android Open Source Project)
- `androidx.test.espresso:espresso-core:3.6.1` (The Android Open Source Project)

### Resumo Apache-2.0
```text
Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

---

## 2. Bibliotecas sob `EPL-1.0` (Exclusivamente Teste — NÃO distribuídas no APK)

- **JUnit 4** (`junit:junit:4.13.2`) — Copyright JUnit Contributors
  - **Licença:** Eclipse Public License 1.0 (`EPL-1.0`) — `https://www.eclipse.org/legal/epl-v10.html`
  - **Escopo:** apenas `testImplementation` (execução local de testes unitários JVM). Não é empacotado em APK/AAB de debug ou release.

---

## 3. Componentes excluídos (não incluídos)

Nenhuma biblioteca GPLv3 ou com restrição comercial está presente no build (ver [excluded-components.md](excluded-components.md)).
