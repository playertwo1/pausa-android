# Contribuição

Escolha uma linha liberada do [roadmap](ROADMAP.md) e a branch do §11.1. Antes de editar, identifique baseline, dependências, não objetivos, AC, dados sintéticos e arquivos sob sua responsabilidade. Combine a versão das portas entre produtores e consumidores. Registre decisões e alterações de versão em `docs/adr/`.

## Configuração inicial dos hooks Git

Ative os hooks versionados do repositório uma única vez por clone (funciona em Windows e Linux usando apenas JDK 17 e o Gradle wrapper, sem Python nem runtimes extras):

```bash
git config core.hooksPath .githooks
```

O hook `.githooks/pre-commit` executa `spotlessCheck` antes de cada commit e bloqueia arquivos `.kt`/`.kts` fora do padrão `.editorconfig`. Para corrigir automaticamente, execute `spotlessApply`.

## Verificação local (paridade com o CI)

Todos os comandos abaixo espelham os jobs de `.github/workflows/ci.yml` (`lint`, `unit-test` e `build-debug`).

### Windows (PowerShell)

```powershell
git status -sb
.\gradlew.bat --version

# Formatação Kotlin e scripts Gradle (verificar / corrigir)
.\gradlew.bat spotlessCheck
.\gradlew.bat spotlessApply

# Android Lint (flavors standard e offline)
.\gradlew.bat :app:lintStandardDebug :app:lintOfflineDebug

# Testes unitários (todos os 13 alvos do CI)
.\gradlew.bat :core:domain:test :core:metrics:test :core:audio:testDebugUnitTest :core:asr:testDebugUnitTest :core:storage:testDebugUnitTest :core:design:testDebugUnitTest :feature:onboarding:testDebugUnitTest :feature:session:testDebugUnitTest :feature:report:testDebugUnitTest :feature:history:testDebugUnitTest :feature:settings:testDebugUnitTest :app:testStandardDebugUnitTest :app:testOfflineDebugUnitTest

# Build APK debug (flavors standard e offline)
.\gradlew.bat :app:assembleDebug
```

### Linux / macOS

```bash
git status -sb
./gradlew --version

# Formatação Kotlin e scripts Gradle (verificar / corrigir)
./gradlew spotlessCheck
./gradlew spotlessApply

# Android Lint (flavors standard e offline)
./gradlew :app:lintStandardDebug :app:lintOfflineDebug

# Testes unitários (todos os 13 alvos do CI)
./gradlew :core:domain:test :core:metrics:test :core:audio:testDebugUnitTest :core:asr:testDebugUnitTest :core:storage:testDebugUnitTest :core:design:testDebugUnitTest :feature:onboarding:testDebugUnitTest :feature:session:testDebugUnitTest :feature:report:testDebugUnitTest :feature:history:testDebugUnitTest :feature:settings:testDebugUnitTest :app:testStandardDebugUnitTest :app:testOfflineDebugUnitTest

# Build APK debug (flavors standard e offline)
./gradlew :app:assembleDebug
```

## Gates manuais em dispositivo/emulador e release

```powershell
adb devices -l
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:assembleRelease
```

Em alvo de teste autorizado e isolado, instalar o APK debug correspondente ao flavor (`app/build/outputs/apk/standard/debug/app-standard-debug.apk` ou `app/build/outputs/apk/offline/debug/app-offline-debug.apk`) com `adb -s SERIAL install -r <caminho-do-apk>` após confirmar pacote e assinatura. Não desinstalar para contornar conflito. Emulador cobre UI. Microfone, temperatura e desempenho requerem hardware.

## Revisão e entrega

Uma proposta por Bxx. Informar base e SHA, P/AC/G, alterações, comandos e resultados, regressões, imagens sem conteúdo pessoal, riscos e reversão. Revisor independente reproduz pontos críticos. Corrigir e repetir na árvore integrada. O CI (`.github/workflows/ci.yml`) usa ações fixadas por SHA, privilégios mínimos (`contents: read`), Spotless + Android Lint, testes unitários e build debug. Bloquear mudança com vulnerabilidade crítica sem tratamento, licença desconhecida ou teste obrigatório falhando.

Atualizar documentação e changelog. AC14 exige proprietário, assinatura, instalação, versões monotônicas, SHA-256, SBOM, avisos, ABIs e páginas de 16 KB. Registrar autorização antes de publicação.
