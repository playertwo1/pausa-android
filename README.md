# Pausa

Em um ensaio curto, pratique uma explicação, escute um trecho e repita com uma mudança concreta. O primeiro público inclui estudantes e profissionais que apresentam ideias ou negociam. Exemplo de treino em 60 segundos — explicar uma proposta fictícia sem citar clientes.

**Status:** `0.1.0-alpha.1` (build local debug; validação física e assinatura pendentes) · Android nativo · PT-BR.  
A publicação pública foi autorizada em 23/12/2026. Licença de distribuição pendente.

[Especificação integral](docs/SPEC.md) · [Roadmap](ROADMAP.md) · [Design](design.md) · [Contribuição](CONTRIBUTING.md) · [Prompt Claude Code](CLAUDE-SWARM.md)

## Comandos de build e verificação (Windows)

```powershell
# Builds debug dos flavors standard e offline
.\gradlew.bat :app:assembleStandardDebug :app:assembleOfflineDebug

# Lint por flavor
.\gradlew.bat :app:lintStandardDebug
.\gradlew.bat :app:lintOfflineDebug

# Testes unitários por módulo (inclui :app nos flavors standard e offline)
.\gradlew.bat :app:testStandardDebugUnitTest :app:testOfflineDebugUnitTest :core:domain:test :core:metrics:test :core:audio:testDebugUnitTest :core:asr:testDebugUnitTest :core:storage:testDebugUnitTest :feature:onboarding:testDebugUnitTest :feature:session:testDebugUnitTest :feature:report:testDebugUnitTest :feature:history:testDebugUnitTest :feature:settings:testDebugUnitTest
```

## O que está definido

- P01–P08 cobrem preparação, fala livre, pulso silencioso, análise local, revisão e evolução. Sem login, backend, LLM, relógio ou rede obrigatória. Sem gravação oculta, diagnóstico ou nota de eloquência.
- Sem modelo, o ensaio acústico continua. O relatório explica quais medidas faltam. A qualidade da evidência determina o que pode aparecer.
- Uma ação por sessão. No piloto, observar tempo até o primeiro feedback, repetição com meta e três treinos semanais. Acompanhar quatro sessões equivalentes sem inferir causalidade.

## Documentação, auditoria e QA

[ADRs](docs/adr/README.md) · [Auditoria](docs/audit/README.md) · [SBOM 0.1.0-alpha.1](docs/audit/sbom-0.1.0-alpha.1.md) · [Third-Party Notices](docs/audit/third-party-notices.md) · [Matriz QA (AC01–14 / G1–G9)](docs/qa/matriz-ac-gates.md) · [Threat Model](docs/security/threat-model.md) · [Benchmark](docs/benchmark/README.md) · [Agentes](AGENTS.md) · [Mudanças](CHANGELOG.md)

A especificação v1.0 e os 20 PNGs em docs/referencias foram extraídos do pacote original. O Markdown avulso é idêntico ao do ZIP, SHA-256 `ae408a836cbc81cf048fa915fa8e9bc7e0688ff815d7d2367397a72d1e822c54`. Os links externos do §8 são fontes fornecidas para auditoria futura. Não houve validação independente dos upstreams.

[![Mapa das 19 telas conceituais](docs/referencias/PRANCHA_GERAL.png)](docs/TELAS.md)
