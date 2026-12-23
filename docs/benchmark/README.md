# Protocolo M0 · sem medições

[Critérios numéricos](../qa/README.md) · [Fonte §§4, 5 e 10](../SPEC.md)

- Planejar 20 adultos consentidos, cinco regiões quando viável, duas sessões de 180 s por pessoa, total de 120 min. Balancear leitura e improviso, silêncio e ruído moderado, microfones e ritmos. Separar falantes entre desenvolvimento e teste antes de ajustar parâmetros. Dois anotadores registram hesitações, pausas e usos semânticos, com adjudicação.
- Manter material privado fora do Git. Manifesto restrito com ID aleatório, consentimento, condição, conjunto, duração, hash e revisão da anotação. Publicar somente agregados revisados. Mesmo áudio para A/B/C, idioma pt, transcrição sem tradução nem indução de muletas.
- Rodar samples release no S25 Ultra e intermediário de 6 GB. Fixar SHA, peso, quantização, threads, SO e rota. Separar carga fria/quente, repetir em modo avião e registrar número de repetições, bateria, temperatura, armazenamento, RSS e latência p50/p95. Meta piloto de bateria ≤3% por ensaio e análise.
- Por condição publicar WER verbatim e normalizado, F1 de fala e erro de fronteira, MAE/P90 de ritmo, precisão e recall por termo/contexto, erro de âncora e cobertura. Intervalos por bootstrap de falantes. Registrar falhas também. Não ajustar no holdout.

## Controle determinístico

Com 210 s de parede e 30 s de pausa manual, restam 180 s ativos. Para 120 s falados, 240 palavras e seis candidatos, esperar 80 palavras/min globais, 120 faladas por minuto de fala, 66,7% de fala, 2 candidatos/min e 2,5 por 100 palavras. Pausas de 0,5, 1 e 1,5 s dão média e mediana de 1 s. Repetir com silêncio, fala sem palavras, sobreposição e bordas. O controle comprova aritmética, sem validar reconhecimento.

Relatório por execução — data, SHA, dispositivo, corpus, modelo, condição, amostra, resultado, incerteza, gate, decisão e link para evidência redigida. Sem hardware ou corpus, marcar BLOCKED.
