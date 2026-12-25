# ADR-001: Arquitetura Android nativa, modularização e DI manual

| Campo | Valor |
|---|---|
| Status | **Aceito condicionalmente** (aguarda matriz de build real em B02 e instalação de NDK/CMake para módulos nativos) |
| Data | 24/12/2026 |
| Responsável | B01-ADRs (Design / Arquitetura) |
| Base SHA | `24c6b3d` (`main`) |
| Referências | [SPEC §§3, 3.1, 3.2, 12.1, 13](../SPEC.md) · [ROADMAP](../../ROADMAP.md) |

## Contexto

O Pausa é um treinador pessoal de comunicação verbal *local-first* e independente, sem login, backend ou LLM obrigatórios no MVP. A arquitetura precisa isolar regras de negócio e métricas determinísticas da plataforma Android, de bibliotecas de persistência e de bindings nativos (JNI), permitindo testes unitários rápidos na JVM, substituição controlada de motores de VAD/ASR e evolução incremental para V1.1–V1.5 sem acoplar funcionalidades ao núcleo.

Inventário real do ambiente verificado em 24/12/2026:
- Sistema operacional: Windows.
- JDK: Temurin `17.0.20.1`.
- Android SDK local: `platforms/android-36`, `build-tools/35.0.0` e `build-tools/36.0.0`.
- Gradle: `8.14.3` presente no cache local.
- `ndk` e `cmake`: **não instalados** localmente.
- Dispositivos físicos Android via `adb devices`: **nenhum** conectado (apenas AVDs `promptlens_api36` e `tradutorpj_api36`).

## Decisão

1. **Stack e versões alvo (fixadas via Version Catalog em B02, sem versões dinâmicas):**
   - Android nativo em **Kotlin `2.1.x`**.
   - **Android Gradle Plugin (AGP) `8.9.x`** com Gradle `8.14.3` e JDK 17.
   - **Jetpack Compose + Material 3** customizado (tokens AMOLED/mint conforme SPEC §7.1).
   - **Navigation Compose** para navegação entre telas (`Hoje`, `Histórico`, `Ajustes` e sessão imersiva).
   - **StateFlow** e **Kotlin Coroutines** para estado imutável e concorrência estruturada.
   - **Room** (com schemas exportados e migrações explícitas) para histórico, métricas e revisões.
   - **DataStore Preferences** para preferências locais (duração padrão, BPM, movimento reduzido, tema, retenção, modelo ativo).
   - **SDKs:** `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`.
   - **ABIs:** `arm64-v8a` prioritária para dispositivos físicos; `x86_64` para emulador apenas quando suportada pelo runtime nativo. Compatibilidade com páginas de memória de **16 KB** deve ser verificada nas bibliotecas nativas.

2. **Injeção de dependência:**
   - Adotar **DI manual leve (`AppContainer`)** no módulo `app` no MVP, eliminando overhead de processamento de anotações (KAPT/KSP para Hilt), reduzindo tempo de build e simplificando a composição de fakes em testes.

3. **Arquitetura multi-módulo:**
   - `app`: composição, navegação, `AppContainer` e flavors (ex.: offline vs download de modelo).
   - `core:domain`: entidades puras, regras de negócio, máquina de estados e interfaces/portas (`AudioSource`, `VoiceDetector`, `SpeechRecognizer`, `MetricsEngine`, `Coach`, `SessionRepository`). **Domínio puro: proibido depender de Android SDK, Room ou JNI.**
   - `core:audio`: captura (`AudioRecord`), resampling, enquadramento PCM 20 ms, VAD, nível RMS e player local.
   - `core:asr`: interface de adaptação ASR, adaptador nativo (`whisper.cpp` em B05) e implementação `fake` isolada para testes (nunca exposta como ASR real em release).
   - `core:metrics`: cálculos determinísticos e versionados (`M01`–`M06`), tokenizador PT-BR e regras do treinador.
   - `core:storage`: Room, gerenciamento de arquivos privados, criptografia via Android Keystore, DataStore e migrações.
   - `core:design`: tokens visuais, tema AMOLED/mint, componentes Compose e suporte de acessibilidade.
   - `feature:onboarding`, `feature:session`, `feature:report`, `feature:history`, `feature:settings`: features desacopladas consumindo `core:domain` e `core:design`.
   - Módulos futuros (fora do MVP): `feature:integrations` (V1.5), `wear` (V1.4), `benchmark` (runners/fixtures de validação).

4. **Direção de dependências:**
   - `feature:*` → `core:domain` (e `core:design`).
   - `core:audio`, `core:asr`, `core:metrics`, `core:storage` → implementam portas definidas em `core:domain`.
   - UI consome estado imutável (`StateFlow`) e emite eventos de intenção; persistência é fonte de verdade após finalização da sessão.

## Alternativas consideradas

| Alternativa | Prós | Contras | Motivo da não escolha / status |
|---|---|---|---|
| **Hilt (Dagger)** | Padrão amplo em apps grandes, injeção de `ViewModel` integrada | Overhead de KAPT/KSP, maior tempo de build e complexidade desnecessária para o escopo inicial do MVP | Descartada para o MVP; revisável se o grafo de dependências crescer significativamente |
| **Koin** | Sem codegen, sintaxe concisa | Resolução em runtime (falhas mais tardias) e dependência externa extra | DI manual com `AppContainer` garante verificação em tempo de compilação com zero dependências |
| **Módulo único (`app`)** | Setup inicial mais rápido | Alto risco de vazar Android/Room/JNI para o domínio e métricas; dificulta isolamento de testes e fakes | Descartada; viola SPEC §3.1 |
| **Kotlin Multiplatform (KMP)** | Compartilhamento futuro de domínio/métricas com iOS | Custo adicional de tooling e build sem demanda atual de plataforma iOS | Fora do escopo; o domínio puro em Kotlin preserva portabilidade futura |
| **minSdk 24 ou 28** | 24 amplia alcance marginal; 28 simplifica algumas APIs | 24 adiciona workarounds de API/segurança; 28 exclui dispositivos antigos ainda em uso | `minSdk 26` equilibra suporte moderno de áudio/Keystore e compatibilidade |

## Impacto nos critérios (AC / G)

- **AC01, AC02, AC13:** habilita execução offline, isolamento de `core:asr` fake em testes e independência de integrações/relógio.
- **AC14:** versões fixadas no Version Catalog, separação de módulos e `core:domain` puro favorecem builds reprodutíveis, SBOM claro e auditoria de licenças.
- **G8 (UI):** `core:design` centraliza tokens, contraste, áreas mínimas de toque (≥48 dp), fonte 200% e TalkBack.
- **Risco de build nativo:** ausência local de `ndk` e `cmake` não bloqueia B02 (fundação Kotlin/Compose/Room), mas bloqueia compilação JNI de `core:asr` e `core:audio` nativo até instalação.

## Condição de revisão

- Revisar a matriz exata **Kotlin `2.1.x` / AGP `8.9.x` / Compose BOM / Gradle `8.14.3` / NDK** durante **B02** ao gerar o Gradle Wrapper e executar `:app:assembleDebug :app:lintDebug :app:testDebugUnitTest`.
- Revisar a escolha de **DI manual vs Hilt** se o número de `ViewModel`s ou escopos de ciclo de vida tornar o `AppContainer` verboso ou propenso a erro.
- Revisar a estratégia de **ABI `x86_64` e páginas de 16 KB** assim que `ndk` e `cmake` forem instalados e os artefatos nativos forem gerados.

## Decisões pendentes do proprietário

- Confirmar **licença final** e política de distribuição do repositório (público confirmado em 23/12/2026) antes de distribuir APK/AAB.
- Confirmar **orçamento de tamanho do APK sem pesos** (meta sugerida: ≤50 MB) e **canal de distribuição** (APK direto vs AAB/Play).
- Confirmar se `minSdk 26` atende à base de dispositivos alvo do piloto.
- Provisionar **NDK e CMake** no ambiente de build antes da execução nativa de B04/B05.
