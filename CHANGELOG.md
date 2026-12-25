# Histórico

## Não lançado

### B11 — Meta de verdade
- Escolher, trocar ou retirar a meta em Hoje e em Configurar sessão: pausar entre ideias, manter o ritmo na faixa ou usar menos muletas. Nenhuma vem ativa.
- O relatório mostra a meta daquela sessão e o resultado, ou o motivo de não ter sido avaliada. "Repetir com esta meta" restaura tema e meta.
- O treinador passa a usar a meta escolhida, inclusive no modo só acústico (`ruleVersion` `1.1.0`).
- "Apagar todas as sessões" também apaga as metas.
- Revisar uma sessão sem transcrição não cria mais texto vazio, e texto curto não invalida a meta de pausa.
- Editar a transcrição refaz a detecção de muletas e mantém o que você já confirmou ou rejeitou.
- Sem migração: a tabela já existia no esquema v1. Decisões e alvos provisórios no [ADR-006](docs/adr/ADR-006-meta-de-treino.md).
- Roadmap com as faixas B11–B16.

## 0.1.0-alpha.1 · 24/12/2026

Primeiro build local debug do **Pausa Android** cobrindo as entregas **B01–B10** (validação física e assinatura de release ainda pendentes).

### Entregas (B01–B10)
- **B01 — Documentação e arquitetura:** SPEC preservada, ADRs 001–005, threat model, matriz de licenças/16 KB e plano de QA.
- **B02 — Fundação Gradle e Onboarding:** Gradle `8.14.3` com catálogo de versões pinadas ([gradle/libs.versions.toml](gradle/libs.versions.toml)), arquitetura multi-módulo (`:app`, `:core:domain`, `:core:metrics`, `:core:audio`, `:core:asr`, `:core:storage`, `:core:design`, `:feature:onboarding`, `:feature:session`, `:feature:report`, `:feature:history`, `:feature:settings`), flavors `standard` e `offline`, e telas `S01–S03`.
- **B03/B04 — Áudio, VAD e Sessão:** captura PCM, metrônomo silencioso, VAD heurístico, controlador de sessão, player e telas `S04–S06`, `S14`.
- **B05 — ASR local (contratos e validação):** manifesto local, verificação SHA-256 (`AC05`), segmentação de janelas, reconciliação de transcrições e ponte JNI (sem binário nativo empacotado neste alpha).
- **B06 — Métricas e treinador:** cálculo M01–M06, fixture normativa §5.2, regras de muletas, qualidade e baseline em `:core:metrics`.
- **B07 — Armazenamento e exportação:** Room (13 entidades), criptografia AES-GCM em chunks, DataStore Preferences e exportador JSON v1 (§6.2).
- **B08 — Relatório e revisão:** telas `S07–S09`, player de trecho, confirmação/rejeição de candidatos e recálculo de métricas.
- **B09 — Histórico e configurações:** telas `S10–S11` (`:feature:history`) e `S12–S13` (`:feature:settings`).
- **B10 — Documentação de encerramento:** [SBOM](docs/audit/sbom-0.1.0-alpha.1.md), [Third-Party Notices](docs/audit/third-party-notices.md), [Matriz QA atualizada](docs/qa/matriz-ac-gates.md), `CHANGELOG.md` e `README.md`.

### Qualidade, testes e auditoria
- **Testes unitários `PASS` em todos os 10 módulos:** `:core:domain`, `:core:metrics` (incl. fixture §5.2), `:core:audio` (incl. regressões AC03/AC04/AC06), `:core:asr` (incl. AC05), `:core:storage` (incl. AES-GCM e JSON §6.2), `:feature:onboarding`, `:feature:session`, `:feature:report`, `:feature:history` e `:feature:settings`.
- **Correções de auditoria:** `d8699cb` (AC03 pausa manual/offset, AC06 ruído estacionário/`VAD_NOT_VALIDATED`, AC04 interrupt/lifecycle, UI/CI) e `9f2bc32` (zerar `speechMs`/intervalos e `WPM_SPOKEN` em `NOISY`, respeitar `M03 UNAVAILABLE` no card/diálogo).
- **Auditoria independente:** Claude Opus 5.6 High — commit `9f2bc32` **`APROVADO`**.

### Bloqueios pendentes antes de distribuição pública
- **Hardware físico ausente:** `G1`, `G2`, `G3`, `G6`, `G7`, `AC02` completo em hardware e validação final de chamada/microfone de `AC04`.
- **Corpus PT-BR consentido ausente:** necessário para métricas estatísticas reais de `G2–G6`.
- **NDK/CMake ausente:** `whisper.cpp`, `onnxruntime-android`, `silero-vad` e pesos ainda não estão empacotados neste alpha.
- **Piloto com 20 pessoas** ainda não executado.
- **Assinatura humana de release (`AC14`)** pendente (chave do proprietário e revisão final de gates e licenças).

## 23/12/2026 · Planejamento inicial

Especificação 1.0 de 22/12, inventário de 19 telas, dois estudos de estados, plano B01–B10, decisões propostas, protocolo de validação e instruções de implementação. Nenhuma versão do aplicativo lançada.
