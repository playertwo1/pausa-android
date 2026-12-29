# ADR-008: Atualização das GitHub Actions para Node.js 24, validação do Gradle wrapper e Dependabot

| Campo | Valor |
|---|---|
| Status | **Aceito** (implementado em 25/12/2026; sujeito a revisão humana no PR conforme `AGENTS.md`) |
| Data | 25/12/2026 |
| Responsável | CI/CD / Infraestrutura |
| Base SHA | `a1e5848` (`main`) |
| Referências | [SPEC §§9, 12.2](../SPEC.md) · [CONTRIBUTING.md](../../CONTRIBUTING.md) · [AGENTS.md](../../AGENTS.md) |

## Contexto

Duas lacunas de confiabilidade e cadeia de suprimentos foram identificadas nos workflows `.github/workflows/ci.yml` e `.github/workflows/release.yml`:

1. **Runtime Node.js 20 obsoleto e ausência de monitoramento de atualizações:** todas as ações fixadas em `ci.yml` e `release.yml` apontavam para SHAs de versões em Node.js 20 (`actions/checkout` v4.2.2, `actions/setup-java` v4.7.1, `gradle/actions/setup-gradle` v4.4.1, `actions/upload-artifact` v4.6.2, `actions/download-artifact` v4.3.0 e `actions/attest-build-provenance` v2.4.0). O GitHub Actions passou a emitir anotações de aviso forçando a execução em Node.js 24 (ex.: execução `51848987348`), e o repositório não possuía `.github/dependabot.yml` para propor atualizações revisáveis.
2. **Execução de `./gradlew` sem verificação criptográfica de `gradle-wrapper.jar`:** os jobs de CI e release executavam `./gradlew` diretamente (com `gradlew` invocando `java -jar gradle/wrapper/gradle-wrapper.jar`) sem validar o checksum do JAR contra os hashes oficiais da Gradle. O passo `Gradle wrapper (validação)` executava apenas `./gradlew --version`, e `distributionSha256Sum` em `gradle/wrapper/gradle-wrapper.properties` só é conferido depois que `gradle-wrapper.jar` já foi executado.

## Decisão

### 1. Atualização de todas as ações fixadas para Node.js 24 (licença MIT)

Todas as referências `uses:` em `.github/workflows/ci.yml` e `.github/workflows/release.yml` permanecem fixadas por commit SHA completo de 40 caracteres, verificadas via GitHub API em **25/12/2026**, com `runs.using: node24` e licença **MIT**:

| Ação | Tag oficial | Commit SHA (40 chars) | Runtime | Licença | Observações |
|---|---|---|---|---|---|
| `actions/checkout` | `v7.0.1` | `3d3c42e5aac5ba805825da76410c181273ba90b1` | `node24` | MIT | Mantém `persist-credentials: false` |
| `actions/setup-java` | `v6.3.0` | `d1374f8ac74474200d16ef8ecee22c7ae7a51880` | `node24` | MIT | Mantém `distribution: temurin` e `java-version: "17"`. Em `v6.3.0`, `problem-matcher` passou a ter padrão `false`; adicionar `problem-matcher: true` apenas se o time desejar anotações inline de compilação |
| `gradle/actions/setup-gradle` | `v5.0.2` | `0723195856401067f7a2779048b490ace7a47d7c` | `node24` | MIT | Escolhida em vez de `v6.x` para manter conformidade de licença (ver seção abaixo) |
| `gradle/actions/wrapper-validation` | `v5.0.2` | `0723195856401067f7a2779048b490ace7a47d7c` | `node24` | MIT | Nova ação adicionada antes de qualquer execução de `./gradlew` |
| `actions/upload-artifact` | `v7.0.2` | `cf430e030ddbb5b0abf93d22962f4752f3646cd9` | `node24` | MIT | Mantém `name`, `path`, `if-no-files-found` e `retention-days` |
| `actions/download-artifact` | `v8.0.2` | `9000827ccba6bdab643e8b6fd33ac0654aef8333` | `node24` | MIT | Usada em `release.yml` (`attest-release`) |
| `actions/attest-build-provenance` | `v4.2.2` | `4d101475d8b20a2381f78447822ac1eab6504dd8` | `composite` → `node24` | MIT | Delega para `actions/attest@508db95dd578ae2727ebd6217d5ba78e4fbda05d` (`v4.2.1`, `node24`) |

### 2. Decisão de licença para `gradle/actions`: `v5.0.2` (MIT) em vez de `v6.x`

A partir de `gradle/actions` `v6.0.0` (incluindo `v6.5.0`, commit `e8fca55a592a1b6a1217db26eec54c8faaf5aceb`), o projeto introduziu termos proprietários (`gradle-actions-caching` Terms of Use) para o recurso de cache. Como `CONTRIBUTING.md` bloqueia dependências com licenças não aprovadas, fixamos tanto `gradle/actions/setup-gradle` quanto `gradle/actions/wrapper-validation` em **`v5.0.2`** (`0723195856401067f7a2779048b490ace7a47d7c`), cujo arquivo `LICENSE` é integralmente **MIT** e cujas ações já executam nativamente em **Node.js 24**.

### 3. Validação do Gradle wrapper antes de `./gradlew` e segredos de assinatura

- Adicionada a etapa `gradle/actions/wrapper-validation@0723195856401067f7a2779048b490ace7a47d7c` imediatamente após `actions/checkout` nos três jobs de `.github/workflows/ci.yml` (`lint`, `unit-test`, `build-debug`) e nos dois jobs Gradle de `.github/workflows/release.yml` (`verify`, `build-release`).
- Em `build-release`, a validação ocorre antes de `actions/setup-java`, `gradle/actions/setup-gradle` e da decodificação do keystore (`ANDROID_KEYSTORE_BASE64`), interrompendo o job antes que segredos de assinatura sejam usados caso `gradle-wrapper.jar` seja adulterado.
- Removido o passo redundante `./gradlew --version` (`Gradle wrapper (validação)`) em `ci.yml` (`lint`) e `release.yml` (`verify`).
- Hash SHA-256 atual de `gradle/wrapper/gradle-wrapper.jar` (Gradle `8.14.3`): `7d3a4ac4de1c32b59bc6a4eb8ecb8e612ccd0cf1ae1e99f66902da64df296172`. Comando local correspondente adicionado a `AGENTS.md`.

### 4. Configuração do Dependabot sem auto-merge

Adicionado `.github/dependabot.yml` monitorando o ecossistema `github-actions` no diretório `/` em agenda semanal (`interval: "weekly"`) com atualizações agrupadas (`groups.github-actions`). **Auto-merge não é habilitado**, preservando a regra de revisão humana obrigatória para alterações de workflow e verificação de licença/SHA (`AGENTS.md`, `CONTRIBUTING.md`). O arquivo `.github/dependabot.yml` também ignora versões `>= 6.0.0` de `gradle/actions*` até que a condição de revisão definida abaixo seja atendida.

## Alternativas consideradas

| Alternativa | Prós | Contras | Decisão |
|---|---|---|---|
| Adotar `gradle/actions` `v6.5.0` (`e8fca55a...`) | Última major com melhorias de cache | Introduz `gradle-actions-caching` Terms of Use proprietários sem aprovação do proprietário | **Rejeitada**: usar `v5.0.2` (MIT, Node.js 24) |
| Manter `gradle/actions` `v4.4.1` (`ac638b01...`) | Nenhuma mudança de major | Mantém runtime Node.js 20 obsoleto e avisos de depreciação no CI | **Rejeitada** |
| Validar `gradle-wrapper.jar` com `sha256sum` fixo em shell | Sem dependência externa em runtime | Exige atualização manual de hash a cada upgrade do wrapper e não consulta o catálogo oficial Gradle | **Rejeitada** no CI (mantido apenas como verificação local em `AGENTS.md`) |
| Habilitar auto-merge nos PRs do Dependabot | Menos trabalho manual | Viola a revisão humana obrigatória de workflows em `AGENTS.md` e `CONTRIBUTING.md` | **Rejeitada** |

## Impacto nos critérios

- **SPEC §9 (cadeia de suprimentos):** fecha a lacuna de execução não verificada de `gradle-wrapper.jar` e mantém fixação por SHA em 100% das ações.
- **SPEC §12.2 / AC14:** mantém inalterados os jobs de lint, testes unitários, build debug, assinatura release, limpeza do keystore, `SHA256SUMS.txt` e atestação SLSA, com `permissions: contents: read` no nível de workflow.
- **CONTRIBUTING.md:** preserva conformidade de licença (apenas ações MIT) e revisão humana obrigatória.

## Condição de revisão

Reavaliar `gradle/actions` `v6.x` apenas se o proprietário aprovar expressamente os termos `gradle-actions-caching` ou se o projeto optar por `cache-disabled: true` em uma futura atualização. Revisar cada PR semanal do Dependabot verificando licença, tag e commit SHA antes do merge.
