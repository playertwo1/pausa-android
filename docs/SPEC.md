# PAUSA — Especificação técnica e handoff de implementação
**Versão da especificação:** 1.0 • **Data:** 22/12/2026 • **Idioma:** PT-BR  
**Plataforma:** Android nativo • **Status:** projeto proposto, não implementado  
**Princípio:** o motor mede; o treinador interpreta; o usuário decide.

> Documento normativo para agentes de programação. Os termos DEVE, NÃO DEVE e PODE indicam obrigação, proibição e possibilidade. Os números de performance e qualidade abaixo são metas de validação, não resultados medidos.

## 1. Visão, problema e posicionamento

Pausa é um treinador pessoal de comunicação verbal, não um gravador de reuniões, avaliador de pessoas ou ferramenta clínica. Uma sessão curta (3 minutos por padrão) permite praticar fala, observar ritmo e pausas, ouvir trechos específicos e repetir com uma meta concreta. O metrônomo silencioso fornece um pulso visual discreto, independente da detecção da voz.

**Público inicial:** profissionais que precisam explicar ideias, vender, negociar, apresentar resultados ou enviar mensagens de voz; estudantes e pessoas que desejam praticar oratória.  
**Caso de Rafael:** ensaiar uma visita PJ, sintetizar uma proposta em 60 segundos e preparar uma resposta a uma objeção fictícia, sem inserir dados de clientes ou informações bancárias.

**Proposta de valor:** em menos de cinco minutos de uso, identificar um comportamento observável e escolher uma ação de treino. Evitar a armadilha de produzir gráficos bonitos sem melhoria comprovada.

### 1.1 Princípios
- Independente: funciona sem Lúmen, Segundamente, Orbit, relógio, login, backend ou LLM.
- Local-first: captura, inferência, métricas e histórico locais após instalação do modelo; rede opcional para baixar modelos e integrações explicitamente habilitadas.
- Privacidade por padrão; nenhum microfone sempre ativo ou gravação oculta.
- Sem nota universal de eloquência, personalidade, emoção, sotaque, confiança ou inteligência.
- Acessibilidade e naturalidade: não buscar eliminar toda pausa ou marcador discursivo; comparação intrapessoal e por tipo de sessão.
- Não substituir avaliação fonoaudiológica. Não diagnosticar distúrbios de fala.

## 2. Escopo e requisitos

| ID | Requisito | Entrega |
|---|---|---|
| P01 | Onboarding local, permissão de microfone contextual, configuração do modelo | MVP |
| P02 | Fala livre 60/180/300 s; início, pausa manual, retomar, encerrar e descartar | MVP |
| P03 | Captura de áudio mono, VAD local, timer e indicador de nível | MVP |
| P04 | Metrônomo ajustável e opcional, sem emitir som | MVP |
| P05 | Transcrição PT-BR final local, texto revisável; trechos com timestamps e qualidade | MVP |
| P06 | WPM, tempo falado, pausas, candidatos a muletas, indicadores de qualidade | MVP condicionado à validação |
| P07 | Relatório, reprodução por trecho e ação única de treino | MVP |
| P08 | Histórico, tendências por modo e exclusão/exportação local | MVP |
| P09 | Leitura guiada com texto autoral/licenciado e treino de improviso | V1.1 |
| P10 | Importação de áudio pelo Storage Access Framework | V1.1 |
| P11 | WPM e muletas ao vivo se ASR passar gate de latência e qualidade | V1.2 |
| P12 | F0/variação tonal e volume relativo, dicas personalizadas validadas | V1.2 |
| P13 | Simulador de negociação com cenários fictícios e apresentação | V1.3 |
| P14 | Wear OS, comunicação tátil opcional | V1.4 |
| P15 | Conectores Lúmen, Segundamente e Orbit | V1.5 |
| P16 | Vídeo e postura | V2, somente após evidência de valor |

**Não objetivos do MVP:** reconhecimento de múltiplos falantes, análise de reuniões reais, câmera, upload automático, avaliação fonética, integração bancária, notificações proativas, feed social, ranking, assinatura, chatbot, armazenamento remoto, ASR ao vivo obrigatório. Não criar bot ou serviço em segundo plano para escutar terceiros.

### 2.1 Fluxo central
1. Abrir → escolher Fala livre → definir duração, tema (opcional) e pulso.
2. Solicitar microfone no momento de iniciar. Modelo pronto? Caso negativo, permitir ensaio apenas acústico explicitamente identificado ou instalar modelo.
3. Contagem regressiva 3 s (cancelável). Gravar de forma visível. Mostrar timer, nível, pulso e pausas; não mostrar WPM inventado.
4. Encerrar ou chegar ao limite. Finalizar arquivo com segurança; inferência cancelável.
5. Mostrar qualidade, métricas disponíveis, trecho com evidência, uma recomendação concreta.
6. Ouvir trecho, corrigir transcrição ou classificar muleta, repetir com mesma meta ou salvar.
7. Histórico compara sessões equivalentes; exclusão acessível sem depender de internet.

### 2.2 Regras funcionais
- Sem rede ou modelo: sessão acústica funciona; texto, WPM e muletas ficam “indisponíveis”, não zero.
- Pausa manual não conta na duração analisada nem como pausa de fala; impedir cálculo através da interrupção. Retomada cria trecho separado no relógio de mídia.
- Parar libera microfone mesmo se análise falhar. Cancelamento não cria resultado falso; perguntar se deseja manter sessão incompleta.
- Só uma sessão pode estar ativa. Rotação e recomposição não reiniciam captura. MVP encerra captura ao sair do primeiro plano (com confirmação se possível); futura continuidade requer serviço visível, permissões e teste.
- Sessões interrompidas por chamada, revogação, erro ou troca de rota ficam explicitamente incompletas. Sem retomar microfone silenciosamente.
- Importação futura limita a 10 min e 100 MB, decodifica localmente e rejeita áudio sem fala ou formatos inválidos; não solicitar acesso amplo ao armazenamento.

## 3. Arquitetura proposta

Android Kotlin, Jetpack Compose + Material 3 customizado, Navigation Compose, ViewModel, StateFlow, Coroutines, Room, DataStore Preferences, Media3 ou player local compatível com criptografia, CMake/NDK para JNI, JUnit e testes instrumentados. Injeção: Hilt ou manual leve (ADR antes de escolher). minSdk 26 proposto; compileSdk/targetSdk conforme SDK estável e exigência vigente da distribuição, validar compatibilidade do AGP/Kotlin/Compose/NDK em matriz e fixar no catálogo. ARM64 prioritário, x86_64 para emulador se suportado; evitar oferecer ABI quebrada. Não usar versão dinâmica de biblioteca.

```mermaid
flowchart LR
 UI[Compose / ViewModel] --> UC[Casos de uso]
 UC --> SM[SessionController]
 SM --> AR[AudioRecord]
 AR --> Q[Fila PCM limitada]
 Q --> V[VAD e nível]
 Q --> W[Arquivo privado temporário]
 W --> ASR[ASR local JNI]
 V --> M[Motor determinístico]
 ASR --> M
 M --> DB[(Room)]
 M --> C[Treinador por regras]
 DB --> UI
 C --> UI
 DB -. exportação autorizada .-> X[Adaptadores opcionais]
```

### 3.1 Módulos e dependências
```text
app/                         composição, navegação e DI
core/domain/                 entidades puras, regras e interfaces
core/audio/                  captura, resampling, frames, VAD, player
core/asr/                    interface + adaptador whisper.cpp; fake para teste
core/metrics/                cálculos puros e versionados
core/storage/                Room, arquivos, criptografia, migração
core/design/                 tokens, componentes e acessibilidade
feature/onboarding/
feature/session/
feature/report/
feature/history/
feature/settings/
feature/integrations/        V1.5, isolado por flavor/feature flag
wear/                        V1.4, app secundário, sem microfone
benchmark/                   fixtures, runner, resultados e baseline
docs/adr/                    decisões, licenças, ameaças, performance
```
Direção: feature → domínio; infraestrutura implementa portas do domínio. Domínio não conhece Android, Room, JNI nem fornecedor de IA. UI consome estado imutável e eventos de intenção. Persistência é fonte de verdade após finalizar; áudio/cálculos ao vivo ficam em estado transitório.

### 3.2 Contratos internos (Kotlin ilustrativo)
```kotlin
data class PcmFrame(val startSample: Long, val samples: ShortArray, val rate: Int)
data class Interval(val startMs: Long, val endMs: Long)
data class Word(val text: String, val startMs: Long?, val endMs: Long?,
                val confidence: Float?) // confiança só se motor expõe; não é dicção
data class Transcript(val rawText: String, val words: List<Word>,
                      val language: String, val modelId: String)
interface AudioSource {
    fun frames(): kotlinx.coroutines.flow.Flow<PcmFrame>
    suspend fun stop()
}
interface VoiceDetector {
    fun accept(frame: PcmFrame): List<Interval>
    fun finish(): List<Interval>
    fun reset()
}
interface SpeechRecognizer {
    suspend fun transcribe(audio: AudioHandle, language: String,
        onProgress: (Float?) -> Unit): Transcript
}
interface MetricsEngine {
    fun analyze(input: AnalysisInput): AnalysisReport
}
interface Coach {
    suspend fun suggest(report: AnalysisReport, goal: TrainingGoal): TrainingTip?
}
interface SessionRepository {
    fun observe(id: String): kotlinx.coroutines.flow.Flow<Session?>
    suspend fun commit(session: Session, report: AnalysisReport?)
    suspend fun delete(id: String)
}
```
Assinaturas são design de API, tipos auxiliares serão formalizados no domínio. O agente deve definir ownership dos buffers, evitar compartilhar arrays mutáveis, cancelar inferência nativa por token/abort callback e fechar recursos em finally. Uma transcrição final de áudio segmentado deve reconciliar offsets absolutos.

### 3.3 Máquina de estados
```text
IDLE -> PREPARING -> COUNTDOWN -> RECORDING <-> USER_PAUSED
RECORDING/USER_PAUSED -> FINALIZING -> ANALYZING -> REVIEW -> SAVED
PREPARING/COUNTDOWN -> IDLE (cancel)
RECORDING/ANALYZING -> INTERRUPTED|FAILED -> RECOVER_OR_DISCARD
REVIEW -> DISCARDED
```
Transições idempotentes sob mutex; somente controller inicia/paralisa motor. Não usar recomposição para controlar gravação. Clock monotônico para duração e índice de amostras para alinhar eventos; UTC epoch millis só para histórico. Estado de análise recuperável via job persistido/WorkManager quando permitido, nunca para iniciar microfone em background.

## 4. Pipeline de áudio e reconhecimento PT-BR

### 4.1 Captura
- AudioRecord com PCM signed 16-bit, mono, preferir 16 kHz conforme suporte; se entrada exigir 48 kHz, resampler com filtro antialias testado. Salvar taxa real e origem. Buffer ≥ getMinBufferSize e múltiplo de frame; blocos 20 ms (320 amostras a 16 kHz) agrupados conforme janela do VAD.
- Testar fonte UNPROCESSED onde suportada, alternativa MIC; não desativar controles do SO. Evitar VOICE_COMMUNICATION/AGC quando medindo nível, mas registrar efeitos/rota que forem conhecidos.
- Uma fila limitada para writer e análise. Writer prioritário; sob carga, descartar unicamente visualizações não essenciais, registrar frames perdidos e invalidar métricas afetadas. Sem fila infinita.
- 180 s × 16.000 × 2 = 5.760.000 bytes de PCM mono (~5,76 MB) antes de overhead; limitar armazenamento e apagar temporários ao abortar.
- Indicador nível em dBFS de quadros RMS; atualização visual 10–15 Hz; gráficas reduzidas por amostragem. Manter áudio original capturado sem normalização destrutiva.
- Usar arquivo privado criptografado por chunks autenticados; se adaptação nativa requer temporário PCM, manter somente em cache privado pelo tempo da análise, com limpeza em finally e varredura na inicialização. Sem promessa de apagamento físico garantido em flash.

### 4.2 VAD
Silero VAD ONNX candidato inicial; confirmar requisitos do modelo fixado (taxa 16 kHz, janela e estados recorrentes). Adaptador agrega frames até tamanho exato exigido e reseta no início e após pausa manual. Histerese de entrada/saída e suavização calibradas em corpus; cortinas de silêncio interior < 200 ms podem ser unidas inicialmente; pausas elegíveis começam em 300 ms (parâmetro versionado). Preservar eventos brutos e não confundir ruído/respiração com fala. Fallback de energia serve para indicador aproximado, não para declarar pausa precisa se não passou gate.

### 4.3 ASR MVP
- Candidato A: whisper.cpp com modelos multilíngues tiny/base quantizados e idioma `pt`, tarefa transcribe, nunca traduzir. Não usar modelos .en.
- Candidato B: sherpa-onnx, Whisper offline ou outro modelo PT-BR com licença dos pesos confirmada; streaming é capacidade dependente do modelo, não do framework por si.
- Candidato C: Vosk small-pt para benchmark leve; não usar em produção baseado apenas no tamanho.
- Começar offline pós-sessão, dividir em regiões de fala com margem e blocos limitados (ex.: 20–30 s, overlap ~1 s ajustável); unir tokens sobrepostos usando timestamps e texto, preservar ordem, não contar duas vezes.
- Não induzir o modelo com lista de muletas no prompt padrão; isso pode aumentar falsos positivos. VAD evita decodificar silêncio prolongado; filtros de repetição e baixo suporte acústico sinalizam, não fabricam texto.
- Timestamps de palavra são aproximados quando disponíveis; caso só existam segmentos, usar âncora de trecho e rotular como aproximado. Não interpolar palavras e apresentá-las como exatas.
- Lidar com fala espontânea, hesitações, sotaques regionais, vocabulário empresarial, números, repetição, clipping, música e silêncio. Revisão pelo usuário preserva texto original e versão editada.
- Se latência excessiva: fallback acústico, análise pendente ou modelo menor explicitamente identificado; sem transferência automática à nuvem.

### 4.4 Modelos e implantação
Manifesto versionado: id, versão, arquitetura, idiomas, URL HTTPS allowlist, tamanho, SHA-256 esperado, licença e origem dos pesos, commit do runtime, requisitos de memória, modelo card. Download com progresso/retentativa, verificação de tamanho e hash, espaço livre, arquivo .part e rename atômico; não carregar modelo incompatível. Assinar manifesto na distribuição de produção e fixar chave. Versão bundled opcional para instalação 100% offline; tamanho de APK alvo sem pesos ≤ 50 MB. Pesos opcionais uma vez baixados, operação offline. Gerenciar/remover modelos em configurações; não apagar durante uso. Dependências e pesos separados na auditoria.

## 5. Métricas e limites científicos

A fonte de métricas é o motor determinístico; o LLM nunca altera valores. Cada métrica possui versão de algoritmo, unidade, parâmetros, cobertura, qualidade e razão de indisponibilidade. Não preencher ausência com zero.

| ID | Cálculo | Exibição/limite |
|---|---|---|
| M01 | WPM global = 60 × N palavras / duração ativa (s), incluindo silêncios naturais | Ritmo médio estimado; excluir pausa manual; exigir ASR válido |
| M02 | WPM falado = 60 × N / união dos intervalos VAD (s) | Separar articulação de ritmo global; não é nota de dicção |
| M03 | Proporção de fala = segundos VAD / segundos ativos ×100 | Silêncio medido, não julgamento |
| M04 | Pausas internas: intervalos entre regiões VAD elegíveis ≥ limiar; contagem, mediana, média e P90 | Segundos; excluir silêncio inicial/final e interrupções; n=0: duração média indisponível |
| M05 | Candidatos a muletas por termo, por minuto ativo e por 100 palavras | Mostrar candidatos/revisados separadamente; precisão depende do ASR e contexto |
| M06 | Nível RMS = 20 log10(max(epsilon,RMS(x/32768))); clipping % de amostras próximas ao limite | dBFS relativo ao dispositivo, não dB SPL; AGC e distância influenciam |
| M07 | Variação de F0: 12 log2(F0/mediana F0) em semitons; IQR P75–P25 em frames vozeados válidos | V1.2, estimativa tonal; não emoção ou monotonia clínica |
| M08 | Leitura guiada: WER entre texto esperado e transcrito, alinhamento S/D/I | V1.1; diferença textual estimada, não precisão fonética |
| M09 | Objetividade/estrutura | Futuro: rubrica explícita, evidência em trecho, opinião/revisável; sem score acústico |
| M10 | Dicção | Não medir via confiança ASR ou velocidade; futura pesquisa com alinhamento fonético PT-BR e anotadores qualificados |

### 5.1 Contagem de palavras e muletas
Tokenizador Unicode PT-BR, normalização NFC, casefold, remoção controlada de pontuação periférica; preserve acentos, apóstrofos/hífens internos e hesitações; fixe convenção para números transcritos e contrações. Não reescrever “né” para “não é” no texto bruto. Lista versionada: né, tipo, então, assim, é, ah, hum, ã, sabe, tá, “é que”, “assim ó”. Combinar longest-match para multiword sem duplicar; “tipo de empresa”, “então o resultado” e “é importante” podem ser conteúdo semântico legítimo. Regras de borda, posição, repetição e contexto produzem **candidato**, não certeza. Clique para confirmar/rejeitar ou adicionar ocorrência manual, persistir revisão. Texto revisado dispara recálculo com origem USER_EDITED; não misturar com versão automática em tendência sem etiqueta.
- Se N=0 e houve fala, ASR provavelmente falhou → WPM/muletas indisponíveis.
- Se não houve fala → estado “não detectamos fala”; não recomendar ritmo zero.
- Limiar inicial para relatório comparável: ≥ 15 s de fala e ≥ 20 palavras para métricas textuais; configurações experimentais documentadas.
- Taxas exibidas com denominador claro e arredondamento somente na interface.
- Janela ao vivo futura 20 s, atualização máxima ~1 Hz, estado provisório; se cobertura insuficiente, exibir “calculando”.

### 5.2 Exemplo determinístico de fixture
180 s ativos, 120 s de fala, 240 palavras, 6 candidatos, três pausas elegíveis de 0,5 / 1,0 / 1,5 s (outros silêncios não elegíveis ou bordas): WPM global 80; WPM falado 120; fala 66,7%; candidatos/min 2; candidatos/100 palavras 2,5; média/mediana das pausas 1,0 s. O teste também verifica que remover 30 s de pausa manual do relógio de parede não altera os 180 s ativos.

### 5.3 Metas de ritmo e feedback
Faixa configurável inicial de 120–160 WPM é **heurística ilustrativa para treino**, não regra de saúde ou norma universal. Primeiras 3 sessões qualificadas do mesmo modo constroem referência (mediana). Mostrar diferença em relação à meta pessoal e à linha de base, sem “ruim” ou “bom” baseado só em WPM. Comparação exige algoritmo/modelo compatíveis; se versão muda, oferecer reanalisar com consentimento e áudio disponível ou separar séries. Não usar nota global 0–100 no MVP.

### 5.4 Metrônomo silencioso
Pulso visual em intervalo = 60.000/BPM, ajustável 30–90 BPM (default 45), independente de WPM; não sincronizar sílaba por pulso. Modo opcional, botão único de ligar/desligar, sem áudio, brilho suave, forma + texto, preferências de reduzir movimento respeitadas. Clock monotônico evita drift; não enfileirar pulsos atrasados. Futuro modo “lembrete de pausa” distinto (ex.: a cada 15 s), sem interromper fala. Wear usa vibração curta configurável, com limite de frequência e desligamento imediato.

### 5.5 Treinador por regras
Prioriza qualidade insuficiente > meta escolhida > maior desvio consistente. Exemplo: “Entre 01:10 e 01:25 você usou três vezes ‘né’. Escute o trecho e tente uma pausa curta antes de retomar.” Só emitir se evidência ancorada e qualidade suficiente; se timestamps aproximados, texto deve dizer “neste trecho aproximado”. Uma ação por sessão, não oito alertas. Se métrica ausente, propor ouvir a gravação. Futuro LLM recebe somente relatório mínimo opt-in, devolve JSON validado (tip, evidenceIds, exercise, caveat), nunca inventa medidas, diagnóstico ou citações.

## 6. Dados, persistência e APIs

### 6.1 Esquema Room (proposta)
| Entidade | Campos essenciais | Índices/regras |
|---|---|---|
| Session | id UUID, createdAtUtcMs, mode, goalId?, durationActiveMs, speechMs?, status, inputType, language, modelId?, metricsVersion, qualityState, audioId?, revision, retentionUntil? | createdAt, mode+createdAt; duração ≥0 |
| AudioAsset | id, privateRelativePath, codec, sampleRate, channels, numSamples, encrypted, sizeBytes, sha256?, status | caminho gerado internamente; sem URI pública |
| CaptureSegment | id, sessionId, mediaStartMs, mediaEndMs, elapsedStartMs, route, interruptionReason? | FK cascade, intervalos sem overlap |
| TranscriptRevision | id, sessionId, revision, origin, rawTextEncrypted, modelId, createdAt | unique(sessionId, revision) |
| WordToken | id, transcriptId, position, textEncrypted, startMs?, endMs?, confidence?, timestampQuality | unique(transcriptId, position), FK cascade |
| SpeechInterval | id, sessionId, startMs, endMs, detectorVersion | sessionId+startMs |
| Metric | id, sessionId, revision, key, value?, unit, coverage?, state, reason?, algorithmVersion, paramsJson | unique(sessionId,revision,key), value null se unavailable |
| FillerEvent | id, sessionId, transcriptId, tokenStart, tokenEnd, startMs?, endMs?, label, state, source | state candidate/confirmed/rejected/manual |
| TrainingGoal | id, mode, metricKey, targetMin?, targetMax?, createdAt, active | uma meta ativa por modo |
| CoachTip | id, sessionId, ruleVersion, text, exercise, evidenceRefsJson, createdAt | FK cascade |
| ModelManifest | id, version, url, sha256, sizeBytes, license, runtime, installState | unique(id,version) |
| ConsentGrant | id, integration, scope, grantedAt, revokedAt?, version | minimização, sem segredo |
| ExportJob | id, sessionId?, format, status, createdAt, expiresAt? | não armazenar destino sensível em log |

DataStore: duração padrão, pulso BPM, movimento reduzido, tema, política de retenção, preferências de importação, modelo ativo. Segredos futuros protegidos pelo Android Keystore. Room transactions para salvar relatório e revisão. Exclusão coordenada de arquivo, FKs e jobs; marcar PENDING_DELETE antes de remover e tentar limpeza na inicialização. Migrações explícitas com schemas exportados e testes; proibido fallbackToDestructiveMigration em produção. Índices FTS apenas se compatíveis com política de criptografia (não no MVP).

### 6.2 Exportação e interoperabilidade
Sem servidor REST obrigatório. API pública inicial é arquivo JSON versionado via SAF/Share Sheet com aprovação do usuário; PDF/CSV opcional V1.1 (CSV escape de fórmulas). Audio e transcript excluídos por padrão; granularidade selecionável. Exemplo JSON (dados fictícios):
```json
{
  "schemaVersion": 1,
  "eventId": "a4a7207e-2468-4f9b-8599-468bb580fa1a",
  "type": "pausa.session.completed",
  "occurredAt": "2026-12-22T20:00:00Z",
  "session": {
    "id": "df3a6a86-a4a4-4dad-b87b-a5ba222ff223",
    "mode": "FREE_SPEECH",
    "durationActiveMs": 180000,
    "language": "pt-BR",
    "metricsVersion": "1.0.0",
    "modelId": "local-model-example",
    "metrics": [
      {"key":"WPM_GLOBAL","value":80,"unit":"words/min","state":"ESTIMATED"},
      {"key":"FILLER_CANDIDATES","value":6,"unit":"count","state":"ESTIMATED"},
      {"key":"PITCH_IQR","value":null,"unit":"semitone","state":"UNAVAILABLE","reason":"NOT_IMPLEMENTED"}
    ]
  }
}
```
Validação strict de campos/tamanho (até 64 KB para resumo), UTF-8, schema JSON, timestamps UTC, enum desconhecido rejeitado com mensagem compatível, idempotência por eventId. IDs não identificam usuário externo. Nenhum API key hardcoded.

### 6.3 Integrações opcionais (contratos propostos, não endpoints existentes)
| Destino | Função | Dados autorizáveis | Mecanismo |
|---|---|---|---|
| Lúmen | sugerir treino contextual; receber resumo | meta, modo, métricas escolhidas, sugestão | import/export JSON primeiro; API/intent autenticados depois |
| Segundamente | lembrete e conclusão de hábito | data, duração, status, meta genérica | evento session.completed e goal.changed |
| Orbit | simulação de objeções fictícias | categoria/tema sintético; tip sem cliente | pacote de exercício revisado, sem WhatsApp/contas/CPF/CNPJ |
| Galaxy Watch | controle e vibração | sessão curta, timer, pulso, state | Wear OS Data Layer e app pareado |

Se algum conector precisar de rede: HTTPS, autenticação com escopos mínimos, aprovação por exportação, timeouts, retries idempotentes, revogação e log sem conteúdo. Não inventar APIs dos projetos: agentes DEVEM ler README/AGENTS.md e contratos reais antes da implementação. Sem integração automática com sistemas corporativos ou compartilhamento de conversas.
Wear: MessageClient para comandos efêmeros (start request só abre fluxo com confirmação no telefone; pause/stop para sessão ativa autorizada), DataClient para estado limitado com sessionId, seq, expiry; ignorar eventos antigos/duplicados. Sem voz nem transcrição no relógio. Perda de conexão: pulso local opcional, indicador desconectado, celular continua independente; ao reconectar reconciliar por seq. Não exigir Health Connect/batimentos.

## 7. UX, identidade e referências de todas as telas

### 7.1 Sistema visual
AMOLED premium, legibilidade acima de efeitos. Fundo #080909; superfícies #141718 / #1B2021; texto principal #F1F3EF; secundário #A8B1AE; destaque verde menta #63D8AC; âmbar #E9BC72; erro #F28B8C. Cor nunca única informação. Tipografia sans de sistema/Inter licenciada, títulos 28–32sp, corpo 16sp, legendas ≥12sp; 8dp grid, margens 20dp, toque ≥48dp, raio 16–24dp, borda discreta. Usar Material 3 sem aparência genérica; sem cartões em excesso, gradientes chamativos, badges decorativos ou números sem contexto. Navegação inferior: Hoje, Histórico, Ajustes. Sessão imersiva sem tabs. Gráficos com rótulo textual e alternativa acessível. Contraste, fontes até 200%, TalkBack, redução de animação e suporte retrato/landscape adaptativo.

### 7.2 Inventário completo
Acompanhamento visual: no ZIP há mockups originais de referência (dados ilustrativos, não screenshots de app implementado), um PNG por tela e prancha geral. Abra a [prancha geral](referencias/PRANCHA_GERAL.png) no pacote extraído. A versão avulsa deste Markdown inclui wireframes textuais abaixo para não depender do ZIP. Telas futuras explicitamente separadas. Não copiar uma interface proprietária.

| ID / tela | Fase | Componentes e estados obrigatórios |
|---|---|---|
| [S01](referencias/S01.png) Onboarding | MVP | proposta, privacidade, continuar; sem login |
| [S02](referencias/S02.png) Modelo / permissão | MVP | tamanho do modelo real, baixar/usar acústico, progresso, permitir microfone contextual, falha e retry |
| [S03](referencias/S03.png) Hoje | MVP | iniciar treino, histórico recente, meta atual; primeira sessão sem dados |
| [S04](referencias/S04.png) Configurar sessão | MVP | duração, tema, pulso, meta, iniciar; validação |
| [S05](referencias/S05.png) Ensaio | MVP | timer, waveform/pulso, estado microfone, pause/stop, sem WPM falso |
| [S06](referencias/S06.png) Metrônomo | MVP | BPM, preview, reduz movimento, ativar/desativar |
| [S07](referencias/S07.png) Processando | MVP | progress indeterminado se desconhecido, cancelar, manter acústico |
| [S08](referencias/S08.png) Resultado | MVP | qualidade, métricas, aviso de estimativa, ação única, ouvir/repetir |
| [S09](referencias/S09.png) Trecho e revisão | MVP | player, intervalo, texto, confirmar/rejeitar, salvar correção |
| [S10](referencias/S10.png) Histórico | MVP | filtro por modo/período, sessões, vazios, exclusão |
| [S11](referencias/S11.png) Evolução | MVP | linha de base, gráfico, unidades, comparabilidade, estado insuficiente |
| [S12](referencias/S12.png) Ajustes | MVP | modelos, acessibilidade, armazenamento, privacidade |
| [S13](referencias/S13.png) Privacidade e dados | MVP | retenção, exportar, apagar sessão/tudo, confirmação |
| [S14](referencias/S14.png) Erros / interrupção | MVP | motivo, dados recuperáveis, retry ou descarte |
| [S15](referencias/S15.png) Exercícios / leitura | V1.1 | catálogo, texto e treino |
| [S16](referencias/S16.png) Importar áudio | V1.1 | seletor SAF, limite, processamento offline |
| [S17](referencias/S17.png) Simulador | V1.3 | cenário fictício, objeção, responder, feedback |
| [S18](referencias/S18.png) Integrações | V1.5 | conectores desligados, escopo e revogação |
| [S19](referencias/S19.png) Galaxy Watch | V1.4 | sessão pareada, timer, pulso, pause/stop, confirmação no celular |

### 7.3 Wireframes autossuficientes
```text
S01 ONBOARDING           S02 PREPARAÇÃO          S03 HOJE
┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐
│ Pausa            │    │ Preparar o Pausa │    │ Pausa        ⚙   │
│       ◉          │    │ Modelo PT-BR     │    │ Seu próximo treino│
│ Fale com clareza │    │ [ baixar modelo ]│    │ 03:00  Fala livre│
│ 3 min por treino │    │ [ só acústico ]  │    │ [ Iniciar ]      │
│ Áudio fica local │    │ Microfone        │    │ Meta: fazer pausa│
│ [ Começar ]      │    │ [ Permitir ]     │    │ Última sessão    │
└──────────────────┘    └──────────────────┘    │ Hoje Hist Ajustes│
                                                   └──────────────────┘

S04 CONFIGURAÇÃO         S05 ENSAIO               S06 PULSO
┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐
│ ‹ Fala livre     │    │ ● Gravando       │    │ ‹ Metrônomo      │
│ 1m | 3m | 5m     │    │      01:42       │    │       ◉          │
│ Tema [opcional]  │    │     (( • ))      │    │      45 BPM      │
│ Meta: pausas     │    │   |▮|▯|▮|        │    │ 30 ━━━●━━━ 90   │
│ Pulso 45 BPM [✓] │    │ Pulso 45 BPM     │    │ [✓] Pulso visual│
│ [ Iniciar ]      │    │ [Pausar] [Fim]   │    │ [ Aplicar ]     │
└──────────────────┘    └──────────────────┘    └──────────────────┘

S07 ANÁLISE              S08 RESULTADO            S09 REVISÃO
┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐
│ Análise local    │    │ Sessão concluída │    │ ‹ Ouvir trecho   │
│       ◌          │    │ 142 palavras/min │    │ 01:10 — 01:25    │
│ Transcrevendo…   │    │ 1,2s pausa média │    │ ▂▅▃▇▂▅▃  ▶     │
│ Áudio no aparelho│    │ 4 candidatos     │    │ «... né ...»    │
│ [ Só acústico ]  │    │ Treino: pausar   │    │ É uma muleta?   │
│ [ Cancelar ]     │    │ [Ouvir] [Repetir]│    │ [Sim] [Não]     │
└──────────────────┘    └──────────────────┘    │ [Salvar revisão]│
                                                   └──────────────────┘

S10 HISTÓRICO            S11 EVOLUÇÃO             S12 AJUSTES
┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐
│ Histórico        │    │ Evolução         │    │ Ajustes          │
│ 30 dias | Todos  │    │ WPM global       │    │ Modelo local    ›│
│ 22 dez  Fala 142 │    │ 180╲             │    │ Metrônomo       ›│
│ 20 dez  Fala 153 │    │     ╲___ 142     │    │ Acessibilidade  ›│
│ 18 dez  Fala 160 │    │ Base: 160        │    │ Privacidade     ›│
│ [ Ver evolução ] │    │ 3 sessões válidas│    │ Sobre/licenças  ›│
│ Hoje Hist Ajustes│    │ Meta pessoal     │    │ Hoje Hist Ajustes│
└──────────────────┘    └──────────────────┘    └──────────────────┘

S13 PRIVACIDADE          S14 INTERRUPÇÃO          S15 EXERCÍCIOS
┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐
│ ‹ Seus dados     │    │ Sessão interromp.│    │ Exercícios       │
│ Áudio: não reter │    │ Microfone ocupado│    │ Leitura guiada   │
│ Exportar resumo ›│    │ 00:52 capturados │    │ Improviso 60s    │
│ Excluir sessão  ›│    │ [ Analisar áudio ]│   │ Articular ideias │
│ Excluir tudo    ›│    │ [ Descartar ]    │    │ [ Iniciar ]      │
│ Sem envio externo│    │ [ Novo ensaio ]  │    │ Texto autoral    │
└──────────────────┘    └──────────────────┘    └──────────────────┘

S16 IMPORTAR             S17 SIMULADOR            S18 INTEGRAÇÕES
┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐
│ ‹ Importar áudio │    │ Negociação       │    │ Conectores       │
│ Arquivo local    │    │ Cliente fictício │    │ Lúmen       [off]│
│ [ Selecionar ]   │    │ “Está caro...”   │    │ Segundamente[off]│
│ Até 10 min       │    │ Responda em 60s  │    │ Orbit       [off]│
│ 100 MB máximo    │    │ [ Gravar ]       │    │ Escolha escopos  │
│ [ Analisar ]     │    │ Feedback após fim│    │ Revogar acesso   │
└──────────────────┘    └──────────────────┘    └──────────────────┘

S19 WEAR OS
    ╭────────────╮
   │ Pausa   ●    │
   │    01:42     │
   │    45 BPM    │
   │ [Ⅱ]  [■]     │
    ╰────────────╯
```

### 7.4 Interações e acessibilidade
- S05: pulso não ocupa área de controles; vibração desligada por padrão. Timer tem leitura acessível sob demanda, não anúncio a cada segundo. Botão parar grande e sempre visível. Pausar altera estado e sinal visual, não pergunta a cada interação.
- S08: cada métrica explica denominador e limitações por toque; lista candidatos em ordem de ocorrência, sem efeito de gamificação punitiva.
- S09: tocar evento busca timestamp com margem de 2 s; se áudio excluído, mostrar texto apenas e explicar. Reclassificar não altera áudio.
- S11: comparar 3+ sessões válidas; ausência de dados não produz gráfico falso; eixos com unidades; alternativa tabular. Sem interpolação inventada, sem misturar modos.
- S13: aviso claro antes de exportar, seleção de campos, gravação com chave/retention, confirmar apagar tudo. Aviso de que exportações já compartilhadas não podem ser revogadas.
- S14: mensagens acionáveis (“microfone indisponível”, “modelo não verificado”, “espaço insuficiente”, “não detectamos fala”), sem stacktrace. 
- Estados globais: loading, empty, degraded, offline, permission denied, processing canceled, storage full, model corrupt; todos com ação de recuperação quando possível.

## 8. Pesquisa e auditoria preliminar de repositórios

Fontes públicas consultadas em 22/12/2026. Auditoria documental baseada em README/licenças/documentação, **não** auditoria de código linha a linha, build, CVEs ou benchmark. Não afirmar que um repositório está aprovado para distribuição sem auditoria do commit e pesos.

| Repo / evidência | Licença indicada | Uso | Decisão e risco |
|---|---|---|---|
| [ggml-org/whisper.cpp](https://github.com/ggml-org/whisper.cpp) · [LICENSE](https://github.com/ggml-org/whisper.cpp/blob/master/LICENSE) · [exemplo Android](https://github.com/ggml-org/whisper.cpp/tree/master/examples/whisper.android) | MIT runtime | ASR local via NDK | **Spike prioritário.** Android e quantização documentados. Testar PT-BR, RAM, timestamps, alucinação, JNI e licença de pesos. Não assumir streaming real. |
| [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) · [docs](https://k2-fsa.github.io/sherpa/onnx/) · [pom](https://github.com/k2-fsa/sherpa-onnx/blob/master/pom.xml) | Apache-2.0 framework | alternativa ASR/VAD local | **Comparar.** Android e APIs offline documentados. Streaming depende do modelo; verificar proveniência/licença por checkpoint. |
| [snakers4/silero-vad](https://github.com/snakers4/silero-vad) · [LICENSE](https://github.com/snakers4/silero-vad/blob/master/LICENSE) | MIT | detectar fala/silêncio | **Prioritário.** 8/16 kHz e ONNX documentados; testar ruído, pausa curta, respiração e modelo fixado. |
| [alphacep/vosk-api](https://github.com/alphacep/vosk-api) · [modelos](https://alphacephei.com/vosk/models) | Apache-2.0 API; small-pt Apache-2.0 e modelo PT maior GPLv3 conforme catálogo | baseline leve | **Comparar, não incluir sem gate.** Catálogo indica small-pt 31 MB e WER 68,92% CORAA dev / 32,60% CV test; não extrapolar ao Pausa. |
| [JorenSix/TarsosDSP](https://github.com/JorenSix/TarsosDSP) · [LICENSE](https://github.com/JorenSix/TarsosDSP/blob/master/LICENSE) | GPLv3 | pitch/RMS | **Não incorporar** na política permissiva inicial; referência conceitual e benchmark externo. Revisar alternativa própria/testada. |
| [audeering/openSMILE](https://github.com/audeering/opensmile) · [licenciamento](https://github.com/audeering/opensmile/blob/master/README.md#licensing) | dual, restrição comercial na versão gratuita | features acústicas | **Não distribuir** sem licença comercial aprovada; comparação em pesquisa dentro dos termos. |
| [praat/praat](https://github.com/praat/praat) · [licença oficial](https://praat.org/manual/License.html) | GPLv3 ou posterior para distribuição do todo | referência externa fonética/F0 | **Ferramenta de bancada**, comparar cálculos, sem incorporar código no app permissivo inicial. |
| [google-ai-edge/mediapipe](https://github.com/google-ai-edge/mediapipe) · [LICENSE](https://github.com/google-ai-edge/mediapipe/blob/master/LICENSE) | Apache-2.0 framework | eventual vídeo/postura | **Adiar V2.** Pesos e assets com licenças próprias; não gerar julgamento de aparência. |
| [openai/whisper](https://github.com/openai/whisper) | verificar licença dos pesos e conversão específica | benchmark desktop | Referência de ASR e model card; não empacotar Python no Android. |
| [microsoft/onnxruntime](https://github.com/microsoft/onnxruntime) | verificar release/licenças transitivas | inferência Silero/alternativa | Selecionar runtime reduzido conforme ops, medir impacto e evitar duplicação. |

**Política sugerida (decisão de projeto):** manter dependências permissivas quando possível, licença final do Pausa a decidir por Rafael; não assumir que será open source ou comercial. GPL não é proibida por si, mas requer decisão informada de distribuição; não contornar licença. Não baixar pesos de espelhos sem comprovação de origem.

### 8.1 Checklist obrigatório dos agentes para cada candidato
1. Clone upstream em pasta de pesquisa separada, ler README, LICENSE, NOTICE, SECURITY, CONTRIBUTING, AGENTS quando houver, model card, exemplo Android e build scripts.
2. Registrar URL, tag e SHA exato, mantenedor, último release/commit real, issues relevantes, ABI, SDK, CMake, dependências transitivas e licença de runtime + pesos + assets. Não executar scripts remotos sem revisão.
3. Inspecionar network/telemetry, permissões, dependências nativas, memória, threads, timestamps, cancelamento, erros, testes e vulnerabilidades. SBOM e avisos de licença.
4. Compilar exemplo Android isolado, testar em aparelho físico, sem dados reais de banco. Comparar modelos pelo protocolo §10; guardar resultados, logs redigidos e hashes de fixtures.
5. ADR registra alternativas, trade-offs, tamanho, velocidade e motivo de escolha; bloquear integração até cumprir gates de precisão e licença. Não fazer fork gigante só para reaproveitar 1 função.
6. Verificar suporte a páginas de memória de 16 KB em bibliotecas nativas, compatibilidade de Play/Android, assinatura APK e integridade dos modelos.

### 8.2 Documentação técnica primária
- [AudioRecord](https://developer.android.com/reference/android/media/AudioRecord)
- [Tipos de foreground service](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [Android architecture](https://developer.android.com/topic/architecture)
- [Room](https://developer.android.com/training/data-storage/room)
- [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files)
- [Android Keystore](https://developer.android.com/privacy-and-security/keystore)
- [Wear OS Data Layer](https://developer.android.com/training/wearables/data/overview)
- [Suporte a páginas de 16 KB](https://developer.android.com/guide/practices/page-sizes)
- [Catálogo Vosk upstream](https://github.com/alphacep/vosk-space/blob/master/models.md)
- [Issue sherpa sobre Whisper offline](https://github.com/k2-fsa/sherpa-onnx/issues/715)

## 9. Segurança, privacidade e LGPD

Premissas de engenharia, não parecer jurídico. Voz e conteúdo podem conter dados pessoais e sensíveis; não usar voz para identificação biométrica. Para distribuição, revisar bases legais, política, direitos dos titulares e obrigações aplicáveis com responsável jurídico. Uso de material de terceiros exige autorização aplicável. Nunca gravar clientes ou reuniões por padrão.

| Ameaça | Controle | Teste |
|---|---|---|
| Captura sem intenção | permissão just-in-time RECORD_AUDIO, indicador explícito, sem boot/autostart; MVP só foreground | abrir/fechar app, negar/revogar permissão, app em background |
| Exposição de voz e texto | diretórios privados, AES-GCM autenticado com chave Keystore, nonce único por chunk, dados sensíveis criptografados; auditar DB/WAL/cache | inspecionar backup, logs, arquivos e exportações |
| Modelo adulterado | HTTPS allowlist, manifesto verificado, SHA-256, size cap, atomic rename | arquivo truncado, hash inválido, mitm fixture |
| Importação maliciosa | SAF, tamanho/duração, MIME sniff/decoder sandbox do SO quando possível, nomes gerados | path traversal, arquivo corrompido, zip bomb se houver ZIP |
| Vazamento por exportação/LLM | opt-in por campo, redaction, sem áudio padrão, validação, sem tráfego no flavor offline | proxy/teste avião, schema, revogação |
| Dependência comprometida | pin de SHA/tag, SBOM, scan de CVE, verificar assinatura/proveniência | CI bloqueia dependência sem licença/versão |
| Dispositivo perdido | armazenamento privado, proteção de chave pelo SO, exportação explícita | lockscreen, backup/restore, chave invalidada |
| Telemetria | off por padrão, apenas métricas técnicas sem conteúdo, ativação explícita opcional futura | examinar payload e logcat |
| Falha de exclusão | transação/tombstone, deleção dos arquivos, cache e jobs; limpeza atômica/retentativa | falha no meio da exclusão, reiniciar |
| Injeção em LLM futuro | texto de áudio como dado não confiável, schema, sem ferramentas/autonomia | prompt injection em transcript |

Configurar android:allowBackup e dataExtractionRules para excluir dados sensíveis e temporários; definir política de backup antes de lançar. Excluir raw audio por padrão após análise e revisão (ou após período explícito de revisão, proposta 24h com botão apagar agora); usuário escolhe conservar. Histórico guarda métricas por padrão até exclusão; texto/revisões apenas quando escolher salvar. Definir retenção 7/30/90 dias para quem optar por conservar gravação. Se usuário não guardar áudio, explicar impossibilidade de playback posterior. Chaves não exportáveis, considerar invalidação e perda de dados; não prometer proteção contra dispositivo comprometido/root. Sem publicidade, identificadores de anúncio ou SDK de analytics. Permissão INTERNET apenas em flavor com download; sem modelo embutido no flavor offline, oferecer importação manual verificada. Sem contato/localização/câmera no MVP.
Para futura gravação contínua legalmente autorizada: avaliar restrições Android de foreground microphone service, declarar tipo/FOREGROUND_SERVICE_MICROPHONE quando aplicável e iniciar com app visível após RECORD_AUDIO; notificação persistente e stop. MVP deliberadamente não usa captura em background.

## 10. Validação, testes e qualidade

### 10.1 Corpus de avaliação PT-BR
Construir corpus consentido, fictício e sem dados de clientes. Meta inicial: 20 falantes adultos voluntários, 5 regiões brasileiras quando viável, 2 sessões de 3 min por pessoa (40 sessões, 120 min); fala espontânea e leitura; ambiente silencioso + ruído moderado, diferentes microfones e taxas de fala. Complementar com amostras públicas somente quando licença e consentimento de uso permitirem. Separar desenvolvimento e teste por falante, sem reutilizar teste para tuning. Dupla anotação de palavras verbatim (incluindo hesitações), pausas e candidatos versus uso semântico, resolver divergências; guardar manifest anonimizado, hashes e protocolo. Produzir métricas por condição e intervalos de incerteza via bootstrap por falante; amostra piloto não prova generalização.

### 10.2 Gates propostos (não medidos)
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

### 10.3 Matriz de testes
- Unit: WPM/global e falado, N=0, denominador=0, intervalos sobrepostos, fronteiras 299/300 ms, exclusão de bordas e pausas manuais, normalização PT-BR, contexto “tipo de”, muletas multiword, cálculo dBFS, silêncio e clipping, arredondamento, algoritmo versionado.
- Property-based: duração e intervalos não negativos, speechMs≤activeMs, contagem nunca duplica overlap, ausência vira null, idempotência de commit e delete.
- Integrados: WAV/PCM sintético → fake VAD/ASR, teste real com modelos fixados, timestamp e offsets pós pausa, 8/16/48 kHz, cancelamento JNI, falha de memória/arquivo, recuperação depois de crash.
- Instrumentados: deny/permanent deny, revogar, rotação, multi-window, chamada, Bluetooth, fone, tela desligada, microfone ocupado, limite de armazenamento, instalar corrompido, remover modelo, migração Room, exportação SAF.
- UI Compose: onboarding, início, pause/retomar/parar, contador, fallback, revisão e recálculo, histórico vazio, exclusão, estados processando/erro, dark mode e fonte 200%.
- Segurança: teste de rede, permissões manifesto por flavor, plaintext residual e cache, replay de evento, validação de hash, exportar conteúdo somente com consentimento.
- Benchmark: compare A/B/C com mesmos arquivos e versões; registrar device/OS, thermal state, threads, quantização, latência p50/p95, RSS, WER, WPM, filler P/R, VAD F1. Repetir sob condições equivalentes.
- Usabilidade: 5–10 usuários completam fluxo sem assistência; ≥80% conseguem explicar uma métrica e repetir sessão; medir tempo até feedback e abandono, sem telemetria secreta.
- Métrica de produto: proporção que conclui 3 treinos na semana, escolha de uma meta e melhora intrapessoal em 4 sessões comparáveis. Não atribuir causalidade sem desenho experimental.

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

## 11. Roadmap e organização de trabalho

Estimativa em semanas de engenharia de uma pessoa com apoio de agentes; ajustar após spike. Não prometer prazo antes do benchmark.
| Marco | Entrega | Gate | Estimativa |
|---|---|---|---|
| M0 Pesquisa | clonar/analisar dependências, fixtures, benchmark ASR/VAD em Android | ADRs e relatório de benchmark | 1–2 sem |
| M1 Fundação | Gradle, Compose design, Room, estados, capture PCM, pulso | G1, AC01/03/11 | 1–2 sem |
| M2 Motor | integração ASR, VAD, métricas, qualidade, revisão | G2–G7 | 2–3 sem |
| M3 Produto | relatório, histórico, privacidade, exportação, acessibilidade | G8–G9, AC restantes | 2 sem |
| MVP alpha | APK físico, piloto 20 pessoas, correções | evidência + release checklist | 1–2 sem |
| V1.1 | leitura, improviso, importação, exercícios | gates por recurso | após MVP |
| V1.2 | feedback ao vivo e F0 | G10/G11 | após validar |
| V1.3 | simuladores, opcional LLM | rubrica e segurança | posterior |
| V1.4 | Watch | pareamento, latência e bateria | posterior |
| V1.5 | conectores individuais | consentimento/revogação | posterior |
| V2 | explorar vídeo | pesquisa e novo threat model | não comprometido |

### 11.1 Backlog de PRs (dependências)
| PR | Branch sugerida | Entrega verificável | Depende |
|---|---|---|---|
| B01 | docs/spike-audio-asr | ADRs, licenças, matriz e benchmark | — |
| B02 | chore/android-foundation | app Compose, CI, design/core/domain | B01 pode prosseguir |
| B03 | feat/audio-session | controller/captura/pausa/pulso | B02 |
| B04 | feat/vad-quality | intervalos e qualidade | B01,B03 |
| B05 | feat/asr-local | manifesto/model installer/JNI | B01,B03 |
| B06 | feat/metrics | regras, fixtures, disponibilidade | B04,B05 |
| B07 | feat/storage-privacy | Room, migrações, chaves, retenção | B02,B03 |
| B08 | feat/report-review | S07–S09, playback, correção | B06,B07 |
| B09 | feat/history-export | S10–S13, exclusão e schema | B08 |
| B10 | test/release-alpha | device tests, acessibilidade, SBOM, release | B09 |

## 12. Instruções operacionais para agentes (Astra/Codex e outros)

**Missão:** implementar primeiro M0 e MVP; não iniciar V1.1+ para compensar métrica insegura. Se repositório não existir, propor nome `pausa-android` e aguardar decisão para criar/publicar; não assumir visibilidade. Não modificar Lúmen/Orbit/Segundamente nem criar PR neles nesta fase.

### 12.1 Procedimento obrigatório
1. Ler este documento inteiro, README, AGENTS.md, CONTRIBUTING e instruções do repositório alvo. Inventariar ferramentas/JDK/SDK/NDK e branch principal. Relatar o que falta, sem acessar tokens ou arquivos pessoais.
2. Criar ADR-001 arquitetura, ADR-002 ASR/VAD e licenças, ADR-003 captura/lifecycle, ADR-004 retenção/criptografia, ADR-005 métricas/qualidade. Registrar decisões ainda não resolvidas. 
3. M0 primeiro: baixar upstreams verificados em pasta externa, revisar antes de executar, compilar sample em modo release, instalar em Android, construir fixture e relatório comparável. Sem benchmark real, marcar BLOCKED e não inventar números.
4. Inicializar/ajustar Gradle wrapper, version catalog, CI e build reproducível. Manter módulo fake para testes; fake nunca se apresenta como ASR real em release.
5. Cada PR deve conter escopo pequeno, testes, evidências, screenshots/recording quando UI, regressões, riscos, checklist AC e dependências; sem mudanças arquiteturais não pedidas.
6. Executar testes antes de push; se falhar, investigar causa. Não desabilitar teste, lint ou gate para obter verde. Não autoaprovar/mesclar/deploy. Proprietário decide merge, signing e release.
7. Ao finalizar, reportar commit, alterações, testes executados (resultados e quais NÃO executados), APK local se gerado, limites, links e próxima PR. Se acesso/aparelho faltar, registrar bloqueio explícito.

### 12.2 Comandos de referência
```bash
# No repositório criado/autorizado, após verificar versões e instruções locais
./gradlew --version
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:assembleRelease
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
# Windows: usar gradlew.bat. Caminhos/tarefas ajustados aos módulos reais.
```
Configurar actions para lint, testes unitários, build APK debug e emulador quando possível; física e benchmark são gates manuais anexados. Fixar ações por SHA, permissões mínimas do workflow, sem imprimir segredos; armazenar apenas fixtures consentidas/sintéticas, nunca áudios pessoais nos artifacts. Release: versionName/versionCode monotônico, APK ou AAB conforme distribuição; APK assinado com chave mantida pelo proprietário, SHA-256 publicado com changelog e instrução de instalação. Verificar 16 KB e ABIs. Não criar release fictício.

### 12.3 Estrutura de documentação no repo
```text
README.md                instruções instalar, testar, privacidade, limites
AGENTS.md                limites, comandos reais, convenções
docs/SPEC.md             versão desta especificação
docs/adr/                ADRs
docs/audit/              commits, licenças, SBOM, riscos
docs/benchmark/          corpus manifest não identificável, resultados
docs/design/             PNGs e tokens, decisões de acessibilidade
docs/security/           threat model, retenção, incident response
docs/qa/                 matriz AC e evidências
CHANGELOG.md
```
Definition of Ready: spec, non-goals, dependências, baseline, critérios de aceite e dados sintéticos. Definition of Done: requisitos/AC testados, UI revisada, sem alertas de segurança críticos conhecidos sem tratamento, licenças verificadas, versões pinadas, testes/build verdes, documentação atualizada, revisão humana.

## 13. Decisões pendentes e riscos

| Risco | Impacto | Mitigação |
|---|---|---|
| ASR omite muletas PT-BR | muito alto | corpus verbatim, detector candidato/revisão; ocultar métrica se gate falhar |
| “Dicção” falsa | muito alto | não calcular nota; validação fonética futura |
| calor/RAM/latência | alto | benchmark por aparelho, modelo menor, pós-sessão e fallback |
| gravação sensível | alto | sem gravação oculta, local, retenção mínima, exportação opt-in |
| licença de pesos/dependência | alto | auditoria em SHA e proveniência, bloqueio GPL/restrições até decisão |
| métricas comparadas erroneamente | médio | algoritmo versionado, por modo/modelo e baseline pessoal |
| escopo vira outro assistente | alto | independente, sem LLM/wear/Orbit até core validado |
| adesão baixa | médio | fluxo 3 min, feedback único, repetir, piloto |

**Decisões sugeridas sem aprovação explícita:** minSdk 26; identidade AMOLED/mint; modelo pós-sessão inicial, sem nota global; 3 min padrão; áudio não retido indefinidamente; arquitetura e metas piloto. Rafael deve decidir licença/visibilidade, canal de distribuição, retenção, orçamento de tamanho, corpus e aparelho intermediário antes da release. Validação em campo permanece pendente.

## 14. Ordem de prioridade (handoff final)
1. Provar que o motor local consegue medir ritmo, pausas e candidatos de muletas em PT-BR, com dados reais consentidos.
2. Construir um fluxo utilizável de gravação → análise → ouvir → repetir; não gastar semanas em dashboards antes de validar.
3. Fechar privacidade, confiabilidade, benchmark e APK alpha.
4. Só então adicionar treino por IA, medição ao vivo, relógio e integrações.

**Mensagem ao agente:** se uma métrica não for validada, retire-a da tela ou marque-a indisponível — nunca maquie o resultado. O sucesso do Pausa é uma mudança praticável no discurso, não quantidade de recursos.
