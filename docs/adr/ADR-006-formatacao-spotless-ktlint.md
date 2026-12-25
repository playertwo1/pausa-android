# ADR-006: Formatação Kotlin com Spotless + ktlint e hook `.githooks/pre-commit`

| Campo | Valor |
|---|---|
| Status | **Proposto** (aguarda revisão humana do workflow CI e merge) |
| Data | 25/12/2026 |
| Responsável | Qualidade / DX (Formatação e paridade de CI) |
| Base SHA | `df5c53b` (`main`) |
| Referências | [SPEC §12.2–12.3](../SPEC.md) · [ADR-001](ADR-001-arquitetura.md) · [libs.versions.toml](../../gradle/libs.versions.toml) |

## Contexto

O repositório já possui 12 módulos Gradle (`:app`, 6 `:core:*` e 5 `:feature:*`), wrapper Gradle `8.14.3` e workflow CI em `.github/workflows/ci.yml`, porém `gradle.properties` declarava apenas `kotlin.code.style=official` sem verificação em tempo de build ou no CI. Além disso, `AGENTS.md` e `CONTRIBUTING.md` ainda continham notas desatualizadas sobre ausência do wrapper e comandos sem flavors (`standard`/`offline`).

O ambiente de desenvolvimento principal inclui hosts Windows com JDK 17 e Gradle `8.14.3` ([`docs/adr/README.md`](README.md)), sem dependência garantida de Python ou Node.js. Portanto, o mecanismo de pré-commit deve depender exclusivamente do Gradle wrapper e do JDK.

## Decisão

1. **Versões pinadas no Version Catalog (`gradle/libs.versions.toml`):**
   - Plugin Spotless: `com.diffplug.spotless` versão **`7.0.4`** (licença Apache-2.0).
   - Motor ktlint: `com.pinterest.ktlint` versão **`1.5.0`** (licença MIT).
   - Sem versões dinâmicas (`+`, `latest` ou ranges).

2. **Configuração centralizada na raiz (`build.gradle.kts` e `.editorconfig`):**
   - Aplicar `alias(libs.plugins.spotless)` no `build.gradle.kts` raiz cobrindo `**/*.kt` (`kotlin`) e `**/*.kts` (`kotlinGradle`) em todos os 12 módulos, excluindo `**/build/**` e `**/.gradle/**`.
   - Definir `.editorconfig` na raiz com `ktlint_code_style = ktlint_official`, `max_line_length = 120`, `ktlint_function_naming_ignore_when_annotated_with = Composable` (para funções `@Composable` em PascalCase) e `ktlint_standard_max-line-length = disabled` (mantendo quebra automática em 120 colunas sem falhar em strings longas de copy PT-BR que não podem ser quebradas automaticamente).

3. **Gate estrito no CI (`.github/workflows/ci.yml`):**
   - Adicionar passo `./gradlew spotlessCheck` no job `lint` antes de `:app:lintStandardDebug :app:lintOfflineDebug`, preservando `permissions: contents: read` e ações fixadas por SHA.

4. **Hook versionado cross-platform (`.githooks/pre-commit`):**
   - Script POSIX (`#!/usr/bin/env sh`, LF garantido via `.gitattributes`) ativado por `git config core.hooksPath .githooks`.
   - Executa `gradlew.bat spotlessCheck` no Windows (Git Bash/MSYS/Cygwin) ou `./gradlew spotlessCheck` no Linux/macOS, instruindo o uso de `spotlessApply` em caso de falha.

5. **Paridade documental:**
   - Atualizar `AGENTS.md` e `CONTRIBUTING.md` com a lista dos 12 módulos, ativação do `.githooks` e comandos exatos do CI (`spotlessCheck`, lint dos flavors `standard`/`offline`, 12 alvos de testes unitários e `:app:assembleDebug`).

## Alternativas consideradas

| Alternativa | Prós | Contras | Motivo da não escolha |
|---|---|---|---|
| **pre-commit (Python) + ktlint CLI** | Ecossistema popular | Exige Python e instalação manual de binário ktlint em Windows | Viola o requisito de zero dependências extras além de JDK 17 + Gradle wrapper |
| **ktlint-gradle (`org.jlleitschuh.gradle.ktlint`)** | Focado em ktlint | Menos flexível para futuros formatos (`.kts`, XML, Markdown) e mais verboso em multi-módulo | Spotless centraliza `.kt` e `.kts` na raiz com uma única configuração e cache Gradle |
| **Detekt apenas** | Análise estática rica | Foco em code smells, não substitui formatação determinística `spotlessApply` | Pode ser avaliado em ADR futuro como complemento ao Spotless |

## Impacto nos critérios (AC / G)

- **AC14 (builds reprodutíveis e auditoria):** versões de Spotless (`7.0.4`) e ktlint (`1.5.0`) explicitamente pinadas no Version Catalog; ambas possuem licenças permissivas (Apache-2.0 e MIT) e atuam apenas em build-time (sem impacto no APK/AAB final).
- **Produtividade e qualidade:** elimina discussões manuais de estilo em PRs e garante paridade entre verificações locais e CI.

## Condição de revisão

- Revisar versões de Spotless e ktlint ao atualizar Kotlin (`2.1.x`) ou Gradle (`8.14.x` → `9.x`), registrando qualquer mudança de versão em novo ADR ou atualização deste documento antes de merge.
