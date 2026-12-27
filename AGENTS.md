# Orientação para agentes

Comece por [SPEC](docs/SPEC.md), [plano](ROADMAP.md) e [contribuição](CONTRIBUTING.md). O [prompt](CLAUDE-SWARM.md) documenta a orquestração quando solicitada.

## Limites e convenções

- Preserve `docs/SPEC.md` e PNGs originais em `docs/referencias/`. Registre conflito, alternativas e efeito nos critérios em `docs/adr/` antes de alterar contratos ou versões pinadas em `gradle/libs.versions.toml`. Use §3 para portas e módulos, §6 para dados e §10 para aceite.
- Trabalhe por Bxx. Um autor por arquivo compartilhado. Nenhum agente altera outro projeto. Dados sintéticos no Git. Corpus privado e áudios pessoais ficam fora da árvore e dos artefatos.
- Sem aprovação automática, merge, assinatura ou publicação. Revisão humana obrigatória para workflows (`.github/workflows/`), migrações, chaves, autenticação e saídas externas.
- Atualize o quadro a cada transição com unidade, dono, revisão base, bloqueios, evidência e próxima tarefa.
- Estilo Kotlin oficial (`kotlin.code.style=official`) enforçado por Spotless + ktlint conforme `.editorconfig`.

## Módulos Gradle (12)

Conforme `settings.gradle.kts`:
- Aplicação: `:app` (flavors `standard` e `offline`)
- Domínio e métricas (JVM puro): `:core:domain`, `:core:metrics`
- Infraestrutura Android: `:core:audio`, `:core:asr`, `:core:storage`, `:core:design`
- Features (Compose): `:feature:onboarding`, `:feature:session`, `:feature:report`, `:feature:history`, `:feature:settings`

## Comandos locais (paridade com CI)

No Windows, substitua `./gradlew` por `.\gradlew.bat`.

```bash
# Ativar hooks de pré-commit versionados (uma vez por clone)
git config core.hooksPath .githooks

# Validar wrapper (integridade do JAR em paridade com o CI e versão)
sha256sum gradle/wrapper/gradle-wrapper.jar
./gradlew --version

# Formatação Kotlin e scripts Gradle (.kt / .kts) — verificar e corrigir
./gradlew spotlessCheck
./gradlew spotlessApply

# Android Lint (flavors standard e offline)
./gradlew :app:lintStandardDebug :app:lintOfflineDebug

# Testes unitários (todos os 13 alvos executados no CI)
./gradlew :core:domain:test :core:metrics:test :core:audio:testDebugUnitTest :core:asr:testDebugUnitTest :core:storage:testDebugUnitTest :core:design:testDebugUnitTest :feature:onboarding:testDebugUnitTest :feature:session:testDebugUnitTest :feature:report:testDebugUnitTest :feature:history:testDebugUnitTest :feature:settings:testDebugUnitTest :app:testStandardDebugUnitTest :app:testOfflineDebugUnitTest

# Build APK debug (gera standard e offline)
./gradlew :app:assembleDebug
```
