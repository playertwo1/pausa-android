# Orientação para agentes

Comece por [SPEC](docs/SPEC.md), [plano](ROADMAP.md) e [contribuição](CONTRIBUTING.md). O [prompt](CLAUDE-SWARM.md) inicia a execução futura quando solicitado. A árvore inicial contém somente documentação.

- Preserve SPEC e PNGs originais. Registre conflito, alternativas e efeito nos critérios em docs/adr antes de alterar contratos. Use §3 para portas e módulos, §6 para dados e §10 para aceite.
- Trabalhe por Bxx. Um autor por arquivo compartilhado. Nenhum agente altera outro projeto. Dados sintéticos no Git. Corpus privado fora da árvore e dos artefatos.
- Sem aprovação automática, merge, assinatura ou publicação. Revisão humana de workflows, migrações, chaves, autenticação e saídas externas.
- Comandos de build somente após B02, ver CONTRIBUTING.md. Testes unitários locais (alinhados ao CI): ./gradlew :core:domain:test :core:metrics:test :core:audio:testDebugUnitTest :core:asr:testDebugUnitTest :core:storage:testDebugUnitTest :core:design:testDebugUnitTest :feature:onboarding:testDebugUnitTest :feature:session:testDebugUnitTest :feature:report:testDebugUnitTest :feature:history:testDebugUnitTest :feature:settings:testDebugUnitTest :app:testStandardDebugUnitTest :app:testOfflineDebugUnitTest. Para lint local em paridade com o CI, execute ./gradlew :app:lintStandardDebug :app:lintOfflineDebug. Para validar localmente o Gradle wrapper em paridade com o CI, verifique o SHA-256 com sha256sum gradle/wrapper/gradle-wrapper.jar. Atualize o quadro a cada transição com unidade, dono, revisão base, bloqueios, evidência e próxima tarefa.
