# Plano de entrega

[Especificação §§2, 10–14](docs/SPEC.md) · [Gates e cenários completos](docs/qa/README.md) · [Telas](docs/TELAS.md)

Todas as unidades estão planejadas. P0 protege viabilidade, dados e captura. P1 completa a experiência obrigatória do MVP. P2 fica fora desta execução. Estimativas da fonte para uma pessoa com agentes, sujeitas ao M0. As branches sugeridas estão no §11.1.

|Marco e prioridade|Unidade e dependência|Responsável e entrega|Critério de saída|
|---|---|---|---|
|M0 · 1–2 sem · P0|B01 inicial|Pesquisa e QA separam licenças, corpus, benchmark físico e cinco ADRs|Relatório reproduzível A/B/C e VAD, limitações por condição, decisão por recurso. Sem aparelho registrar BLOCKED|
|M1 · 1–2 sem · P0|B02 após início de B01|Plataforma prepara catálogo, CI, Compose, portas de domínio, esquema preliminar Room e S01–03 (P01)|Build debug e lint, fake isolado, primeira visita sem login, modelo opcional. Sem aprovar runtime antecipadamente|
|M1 · P0|B03 ← B02|Áudio e UI integram S04–06 e S14, contagem cancelável, PCM, pausa e pulso (P02–04)|G1, AC03/04/11, liberar microfone também no erro. Exercitar AC01 até o contrato de persistência|
|M2 · 2–3 sem · P0|B04 ← B01+B03|Acústica implementa VAD, nível e qualidade (P03/06)|G2 e AC06, testar silêncio, ruído, 299/300 ms e interrupções|
|M2 · P0|B05 ← B01+B03|Reconhecimento instala modelo, valida integridade, cancela JNI e reconcilia segmentos (P01/05)|G3/6/7 e AC05, prova offline, falha de hash e cobertura temporal|
|M1/M2 · P0|B07 ← B02+B03|Dados assume arquivos, Room, revisão, migração, chaves, limpeza (P08)|AC01 completo e AC08 no armazenamento, reinício durante exclusão e perda de chave|
|M2 · P0|B06 ← B04+B05|Domínio calcula M01–06, disponibilidade e sugestão ancorada (P06/07)|G4/5, fixture §5.2, texto ausente ou revisado, sem duplicar sobreposição|
|M3 · 2 sem · P1|B08 ← B06+B07|Relatório S07–09, player, revisão e repetir (P05–07)|AC02/06/07/12, cancelamento, sem áudio e sem modelo, correção recalcula revisão|
|M3 · P1|B09 ← B08|Produto entrega S10–13, tendências, ajustes e JSON (P08)|AC08–10/13, validar G8/9, sem série incompatível nem envio implícito|
|Alpha · 1–2 sem · P0|B10 ← B09|QA e proprietário repetem fluxo, piloto e auditoria de distribuição|AC01–14, G1–9 com decisão documentada por métrica, SBOM, changelog, assinatura humana e evidência física|

## Ordem de integração

Iniciar B01. Em paralelo separar revisão de dependências, anotação e bancada. B02 pode antecipar contratos reversíveis. Após B03 abrir B04, B05 e B07 em paralelo conforme dependências. B06 pode correr com B07. Unir em B08, depois B09 e B10. Um integrador controla catálogo, manifesto e navegação. Congelar interfaces por revisão antes de distribuir tarefas.

A matriz resolve duas sobreposições do §11. M1 desenha Room, B07 conclui persistência e comprova AC01. A revisão técnica do motor ocorre em M2 e a experiência de revisão fecha em B08. Não declarar o aceite antecipadamente. Se uma métrica falhar, aplicar a restrição do §10, registrar impacto e repetir os cenários afetados. Falha de captura ou privacidade impede release.

## Depois do MVP · P2

|Versão|Dependência e resultado esperado|
|---|---|
|1.1 · P09–10 · S15–16|Após alpha validado, separar leitura/improviso e importação SAF. Texto licenciado, M08 como diferença textual, rejeitar arquivo inválido, acima de 10 min ou 100 MB|
|1.2 · P11–12|Validar separadamente G10 para F0 e G11 para janela ao vivo. Preservar análise final se falhar|
|1.3 · P13 · S17|Cenários fictícios com rubrica e evidência. LLM opcional só com consentimento e resposta validada|
|1.4 · P14 · S19|Testar Watch 6, desconexão, expiração, bateria e duplicação de comandos. Início confirmado no telefone|
|1.5 · P15 · S18|Uma decisão por conector após examinar contratos reais. Demonstrar escopo, revogação e independência|
|2 · P16|Pesquisa não comprometida. Exigir evidência de valor e novo modelo de ameaças antes de câmera|

## Faixas aprovadas em 25/12/2026

Originadas do estudo de [phonicsapp_android](https://github.com/alfredang/phonicsapp_android), do qual se aproveitam ideias de produto, não código. A ordem do §12 da SPEC continua valendo: as faixas da V1.1 em diante não compensam métrica sem validação.

|Unidade e prioridade|Faixa e dependência|Entrega|Critério de saída|
|---|---|---|---|
|B11 · MVP · P0|A. Meta de verdade ← B08+B09|Escolher, guardar, avaliar e repetir com a mesma meta, também sem transcrição ([ADR-006](docs/adr/ADR-006-meta-de-treino.md))|Meta persiste após reinício, sessão antiga mantém seu alvo, medida ausente aparece como não avaliada, auditoria aprovada|
|B12 · V1.1 · P2|B. Exercícios em PT-BR ← M0 validado + B11|Catálogo S15 com texto autoral, foco e duração: leitura, improviso, trava-línguas e mensagens de trabalho|Séries do histórico separadas por tipo de exercício, migração Room testada, autoria registrada por texto|
|B13 · V1.1 · P2|D. Dica que vira treino ← B11+B12|A dica abre o exercício adequado com um guia curto|Uma ação por sessão, dica sem exercício compatível mantém o comportamento atual|
|B14 · V1.1 · P2|C. Ouvir, repetir, comparar ← B12|Tentativas 1 e 2 lado a lado e voz de exemplo opcional, só com vozes do aparelho que não exigem rede|Consentimento para manter o áudio da primeira tentativa, exclusão remove as duas, funciona sem voz instalada|
|B15 · V1.2 · P2|E. Intenção e ênfase ← B14|A mesma frase para afirmar, perguntar, tranquilizar e convencer, com autoavaliação|Nenhuma nota ou detecção de emoção|
|B16 · piloto · P0|F. Piloto e Play Store, em paralelo ← B10|AAB, `versionCode` automático, checklist da loja e comentário do usuário pela folha de compartilhamento|Assinatura e envio feitos por pessoa, política de privacidade e segurança dos dados revisadas|

Os textos da B12 podem ser escritos antes da validação do motor. O código espera o M0 em aparelho físico.

### Fora destas faixas, e por quê

|Item do projeto de referência|Motivo|
|---|---|
|Código e textos|O repositório não declara licença|
|Fonemas, regras e pares mínimos do inglês|Não correspondem ao português brasileiro|
|253 áudios em inglês (CC BY-SA)|Idioma errado e crédito genérico, sem autoria por arquivo|
|Emoção como nota ou detecção|Contraria a SPEC: sem avaliação de emoção|
|Nota de pronúncia|Dicção não é medida no MVP e não há base validada em PT-BR|
|Comentários por número de WhatsApp|Expõe dado pessoal; a folha de compartilhamento deixa a escolha com o usuário|
|Publicação automática a cada push|O projeto exige revisão humana antes de assinar e publicar|
|Tema claro, cinco abas e backup ligado|Contrariam a identidade AMOLED, a navegação e a privacidade já decididas|

## Quadro

|Unidade|Dono|Revisão base|Estado|Bloqueios|Evidência|Próxima tarefa|
|---|---|---|---|---|---|---|
|B11|Agente Claude Code|`df5c53b`|Concluída|Alvos aguardam confirmação do proprietário|Testes unitários, lint e roteiro em emulador API 36 ([matriz](docs/qa/matriz-ac-gates.md))|Confirmar alvos e fazer ensaio em aparelho físico|
|B12–B16|A definir|—|Planejadas|B12: M0 em aparelho físico|—|Escrever textos autorais da B12|
