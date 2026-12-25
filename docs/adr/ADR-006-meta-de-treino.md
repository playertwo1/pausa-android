# ADR-006: Meta de treino escolhida, persistida e avaliada

| Campo | Valor |
|---|---|
| Status | **Proposto** (implementado na B11; alvos iniciais aguardam confirmação do proprietário) |
| Data | 25/12/2026 |
| Responsável | B11 (Domínio / Dados / Produto) |
| Base SHA | `df5c53b` (`main`) |
| Referências | [SPEC §§2.1, 5.3, 5.5, 6.1, 7.2](../SPEC.md) · [ADR-005](ADR-005-metricas-qualidade.md) |

## Contexto

A SPEC pede uma meta em S03 e S04, repetir com a mesma meta (§2.1), uma meta ativa por modo (§6.1) e prioridade da meta sobre o maior desvio (§5.5). Até `df5c53b`, "Meta atual" era um texto fixo: a tabela `training_goals` existia sem uso e o treinador recebia sempre `goal = null`. Além disso, o treinador respondia "sem transcrição" antes de olhar a meta, então uma meta de pausa nunca seria avaliada no modo acústico, o único disponível hoje.

## Decisão

1. **Nova porta `GoalRepository`** em `:core:domain`: `observeActive`, `get`, `activate`, `clearActive` e `deleteAll`. A tabela já fazia parte do esquema Room v1, portanto **não há migração**.
2. **O alvo de uma meta gravada não muda.** Escolher outro alvo cria outra linha; escolher um alvo igual reativa a linha existente. A sessão guarda `goalId`, e o relatório antigo continua mostrando o alvo que valia naquele dia.
3. **Nenhuma meta vem ativa.** A primeira visita mostra "Nenhuma meta escolhida".
4. **Uma só função de avaliação** (`TrainingGoal.evaluate`) serve ao treinador e ao relatório S08. Resultados: dentro, abaixo, acima ou não avaliada com motivo (qualidade, falta de transcrição, poucas palavras, medida indisponível). Medida ausente nunca vira zero. No relatório, o card e o diálogo da métrica da meta usam o mesmo arredondamento do resultado.
5. **A meta é avaliada depois da qualidade e antes da regra "sem transcrição".** Quem está dentro da própria meta de ritmo não recebe o alerta da faixa ilustrativa. `ruleVersion` do treinador passa a `1.1.0`; fórmulas e `metricsVersion` não mudam.
6. **Resultado estimado é rotulado como estimativa.** Enquanto o VAD não passar no G2, toda meta de pausa aparece com "(estimativa)".
7. **"Apagar tudo" também apaga as metas**, depois das sessões, porque a tela promete remover todos os dados locais.
8. **Texto curto não invalida meta que não depende de texto.** `INSUFFICIENT` cobre pouca fala e poucas palavras. Com 15 s de fala ou mais, a meta de pausa continua avaliada; metas textuais ficam "não avaliadas". Sessão sem transcrição não aceita revisão vazia.
9. **Texto digitado na revisão de uma sessão acústica** passa a valer no relatório daquela sessão. No histórico ela continua como acústica e fora das séries de ritmo, para não misturar texto digitado com transcrição automática (ADR-005).
10. **Texto editado passa por nova detecção de muletas.** Decisões do usuário acompanham a ocorrência que continua no texto; o que é novo entra como candidato. Lista vazia de candidatos nunca é lida como "zero muletas" em texto que não foi examinado. Limites: se o trecho alterado for muito grande (perto de 2.000 palavras trocadas por outras 2.000) ou se uma muleta de duas palavras for separada na edição, a ocorrência volta a ser candidata.
11. **Repetir uma sessão sem meta mantém a meta atual.** Retirar em silêncio a escolha mais recente do usuário seria pior; Configurar sessão mostra a meta antes de iniciar.
12. **Nova dependência só de teste:** Robolectric `4.16.1` (MIT) em `:core:storage`, para testar `RoomGoalRepository` em SQLite real. O Gradle resolve o `android-all-instrumented` do SDK 34 e o teste roda sem rede; a versão dele muda junto com a do Robolectric. Não entra no APK.

### Metas iniciais (provisórias)

| Meta | Métrica | Alvo | Precisa de transcrição |
|---|---|---|---|
| Pausar entre ideias | mediana das pausas (M04) | ≥ 0,70 s | não |
| Manter o ritmo na faixa | WPM global (M01) | faixa das preferências, 120–160 | sim |
| Usar menos muletas | candidatos por minuto (M05) | ≤ 1,5 | sim |

Os três alvos são referências de treino. 0,70 s e 1,5/min são escolhas de projeto sem validação em corpus; 1,5/min repete o limiar que o treinador já usava.

## Alternativas consideradas

| Alternativa | Prós | Contras | Decisão |
|---|---|---|---|
| Guardar a meta nas preferências | Mais simples | Perde o alvo histórico e contraria §6.1 | **Rejeitada** |
| Editar a linha ao mudar o alvo | Menos linhas | Muda o resultado de sessões antigas | **Rejeitada** |
| Ativar uma meta padrão | Todo treino já teria foco | Atribui ao usuário uma escolha que ele não fez | **Rejeitada** |
| Só oferecer metas que o modo atual mede | Evita meta não avaliada | Esconde opções sem explicar; hoje sobraria uma | **Rejeitada**: a opção aparece com aviso |
| Alvo livre digitado pelo usuário | Mais pessoal | Sem referência validada e com mais telas | **Adiada** até o piloto |

## Impacto nos critérios

- **AC01/AC12:** meta que depende de texto aparece como não avaliada, com motivo.
- **AC06:** qualidade insuficiente continua vindo antes; silêncio ou ruído não geram julgamento de meta.
- **AC07:** corrigir a transcrição reavalia a mesma meta da sessão.
- **AC08:** a exclusão total passa a incluir metas.
- **G2/G4/G5:** continuam bloqueados. Esta decisão não valida nenhuma medida.

## Condição de revisão

Rever os alvos após G2, G4 e G5 e após o piloto. Mudar um alvo inicial cria linhas novas e não altera sessões anteriores.

## Decisões pendentes do proprietário

- Confirmar os alvos 0,70 s, 1,5/min e 120–160 palavras por minuto.
