# Aceite do MVP

Estado inicial de todos os casos e gates — NOT_RUN. Fonte normativa em [SPEC](../SPEC.md) §10.
| Gate | Métrica / meta piloto | Se falhar |
|---|---|---|
| G1 Captura | 10 sessões consecutivas de 180 s sem frames perdidos; duração ±100 ms; stop libera microfone ≤1 s | bloquear release |
| G2 VAD | F1 frame ≥0,90 em ambiente quieto; ≥0,80 moderado; MAE boundary de pausas ≥300 ms ≤150 ms | ajustar/limitar ambiente, não exibir pausas não confiáveis |
| G3 ASR | WER verbatim ≤20% quieto, ≤30% ruído moderado no holdout; reportar por condição | comparar modelo; sem WPM/muletas onde insuficiente |
| G4 Ritmo | MAE WPM global ≤10 palavras/min vs anotação; P90 erro ≤20 | flag unavailable/est. incerta; sem feedback ao vivo |
| G5 Muletas | precisão ≥0,80 e recall ≥0,65 para candidatos no corpus, por termo e contexto; F1 agregado reportado | mostrar apenas transcript e revisão manual ou ocultar sugestão automática |
| G6 Timestamps | erro mediano de âncora ≤250 ms e P90 ≤750 ms, para eventos anotados | UI trabalha por trecho aproximado |
| G7 Desempenho | 3 min de áudio, análise pós-sessão p95 ≤90 s no S25 Ultra e ≤180 s no aparelho intermediário alvo; pico RSS ≤600 MB como meta | modelo menor, medir troca de precisão, fallback acústico |
| G8 UI | fluxo completo sem crash/ANR em 50 iterações; ≥48dp, 200% fonte sem clipping e TalkBack | corrigir antes de release |
| G9 Privacidade | 0 requisições externas em sessão offline; 0 conteúdo de áudio/transcrição em logcat; exclusão validada | bloquear release |
| G10 F0 futuro | erro mediano ≤1 semitom vs referência em frames vozeados; invalidar ruído e baixa cobertura | não publicar M07 |
| G11 feedback ao vivo futuro | provisório p95 ≤2 s de atraso e erro WPM em janela ≤15 | manter apenas pós-sessão |

WER=(substituições+deleções+inserções)/palavras referência; normalização publicada e score adicional verbatim mede hesitações. VAD F1 = 2PR/(P+R), mesma janela e alinhamento; timestamps medir apenas ocorrências alinhadas e reportar cobertura. Medir também consumo térmico, bateria (meta piloto ≤3% em sessão+análise de 3 min nas condições definidas), armazenamento, startup frio, modelo carregado vs frio e latência em modo avião. Não usar comparações entre aparelhos como fato sem medições. Medir S25 Ultra de Rafael e pelo menos aparelho 6 GB RAM intermediário; Galaxy Watch 6 SM-R940 na fase Wear. Emulador não substitui microfone físico.
### 10.4 Critérios de aceite E2E
| AC | Dado / quando / então |
|---|---|
| AC01 | Instalação sem login e sem rede → iniciar acústico → sessão salva com métricas textuais indisponíveis |
| AC02 | Modelo válido + microfone concedido → gravação 180s → relatório com duração, VAD, WPM se gates aceitos, qualidade e versão |
| AC03 | Pausa manual 30s → retomar → timer ativo ignora tempo e nenhum falso silêncio é contado |
| AC04 | Microfone negado/chamada/sair → captura não continua escondida; sessão interrompida oferece recuperação |
| AC05 | Modelo com hash divergente → não carrega; download descartado e retry explícito |
| AC06 | Silêncio ou ruído extremo → não gerar fala ou recomendação artificial |
| AC07 | Filler candidato selecionado → player busca trecho com margem; usuário confirma/rejeita e métricas recalculadas |
| AC08 | Apagar sessão → registros, áudio, cache e jobs removidos; reinício não ressuscita histórico |
| AC09 | Exportar resumo → preview e autorização; sem áudio/transcript padrão; schema válido e nenhuma rede automática |
| AC10 | 3 sessões comparáveis → baseline mediana e tendência; mudar modelo → série separada ou reanálise explícita |
| AC11 | Pulso 45 BPM → intervalos nominais 1333,33 ms, reduz movimento respeitado; stop interrompe pulso |
| AC12 | falha na análise → audio continua conforme retenção escolhida ou descartável; relatório acústico não rotula erro como zero |
| AC13 | sem integrações/relógio → todas as funções MVP passam |
| AC14 | APK release instalável e assinado pelo proprietário; build, lint, testes verdes, SBOM, changelog, licença verificada e gates anexados |


## Registro por caso

Registrar AC ou gate, Bxx, SHA, dispositivo e SO, versão do modelo, pré-condição, passos, esperado, observado, evidência redigida, responsável e estado. PASS exige reprodução, FAIL exige divergência observada, NOT_RUN significa não executado e BLOCKED identifica a dependência ausente. Repetir após integrar.

Aplicar também §10.3 completo, incluindo testes de propriedades, integração real e simulada separadas, instrumentação e segurança. No piloto alpha de 20 pessoas, observar um grupo de 5–10 sem assistência. Meta proposta de 80% explicando uma métrica e repetindo o ensaio. Registrar abandono e tempo até feedback com autorização.
