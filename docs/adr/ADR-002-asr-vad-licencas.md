# ADR-002: Seleção de ASR/VAD local, licenças e política de benchmark

| Campo | Valor |
|---|---|
| Status | **Bloqueado em hardware** (candidatos definidos; benchmark físico e gates G2–G7 pendentes) |
| Data | 24/12/2026 |
| Responsável | B01-ADRs (Pesquisa / Áudio / ASR) |
| Base SHA | `24c6b3d` (`main`) |
| Referências | [SPEC §§4.2, 4.3, 4.4, 8, 10.1, 10.2, 12.1, 13](../SPEC.md) · [qa/README.md](../qa/README.md) |

## Contexto

O Pausa exige transcrição em PT-BR e detecção de fala/silêncio totalmente locais após instalação do modelo, sem envio de áudio para nuvem e sem dependência de APIs externas durante a sessão. Como o desempenho, o consumo de RAM, a qualidade verbatim (incluindo hesitações e muletas) e a precisão de timestamps variam conforme o dispositivo, runtime e checkpoint de pesos, a escolha final não pode ser feita apenas por documentação ou tamanho do arquivo.

Inventário real do ambiente verificado em 24/12/2026:
- `ndk` e `cmake`: **não instalados** localmente.
- Dispositivos físicos Android via `adb devices`: **nenhum** conectado (apenas AVDs `promptlens_api36` e `tradutorpj_api36`, que não substituem microfone físico nem perfil térmico real).
- Corpus PT-BR consentido e duplamente anotado: **não disponível** nesta fase.

Nenhum benchmark foi executado e **nenhum número de desempenho ou acurácia deve ser presumido ou inventado** neste ADR.

## Decisão

1. **Candidatos prioritários para o spike M0 / integração pós-sessão:**
   - **ASR — Candidato A (prioritário): `whisper.cpp`** (`ggml-org/whisper.cpp`, runtime **MIT**) com modelos multilíngues (`tiny`/`base` quantizados), idioma fixo `pt`, tarefa `transcribe` (nunca `translate`, nunca modelos `.en`).
   - **VAD — Candidato prioritário: `Silero VAD ONNX`** (`snakers4/silero-vad`, **MIT**) via runtime ONNX reduzido, entrada 16 kHz com agregação de frames de 20 ms para a janela exata do modelo e reset de estados recorrentes no início e após pausa manual.

2. **Operação offline pós-sessão e mitigação de alucinação:**
   - Iniciar no MVP com processamento **offline pós-sessão** (sem obrigação de ASR ao vivo).
   - Segmentar áudio em regiões de fala identificadas pelo VAD com margem e blocos limitados (ex.: 20–30 s, overlap ~1 s ajustável), reconciliando offsets absolutos sem duplicar tokens sobrepostos.
   - **Não** incluir lista de muletas no prompt inicial do ASR para evitar viés e falsos positivos.
   - Quando o motor expuser apenas timestamps de segmento, rotular a âncora como **aproximada**; nunca interpolar timestamps de palavra apresentando-os como exatos.

3. **Separação estrita entre licença de runtime e licença de pesos:**
   - Runtime, bibliotecas transitivas e checkpoints de pesos **devem ser auditados separadamente**, com registro de URL, tag/SHA exato, commit do runtime, dependências transitivas, SBOM e origem/licença dos pesos antes da distribuição.
   - Não empacotar pesos de espelhos sem proveniência comprovada.
   - Downloads em runtime exigem **manifesto versionado** (URL HTTPS allowlist, tamanho, SHA-256 esperado, licença, requisitos de memória), gravação `.part` e rename atômico, com validação estrita antes do carregamento.
   - O flavor offline não inclui permissão `INTERNET`; importação manual verificada permanece possível.

4. **Registro explícito de bloqueios (Gates G2–G7 = `BLOCKED`):**
   - **G2 (VAD), G3 (ASR), G4 (Ritmo), G5 (Muletas), G6 (Timestamps) e G7 (Desempenho)** estão formalmente registrados como **`BLOCKED`** em 24/12/2026 pelos seguintes motivos reais:
     1. Ausência de `ndk` e `cmake` locais para compilar runtimes nativos (`whisper.cpp` / `onnxruntime`).
     2. Ausência de aparelhos físicos conectados (**Samsung S25 Ultra** e **intermediário de 6 GB RAM**).
     3. Ausência de **corpus PT-BR consentido** (meta SPEC §10.1: 20 falantes adultos voluntários, 40 sessões, 120 min, dupla anotação verbatim e separação dev/holdout por falante).

5. **Política de fallback até aprovação nos gates:**
   - Enquanto G3/G4/G5 não passarem, o app pode operar no modo **acústico** (explicitamente identificado), exibindo métricas textuais como **indisponíveis** (nunca zero) e preservando o módulo `fake` apenas para testes/desenvolvimento (nunca apresentado como ASR real em release).

## Alternativas consideradas

| Alternativa | Licença indicada | Avaliação | Decisão |
|---|---|---|---|
| **`whisper.cpp` multilíngue (Candidato A)** | MIT (runtime); validar licença dos pesos por checkpoint | Exemplo Android e quantização documentados; bom suporte a PT-BR esperado, mas exige medição de RAM, latência, alucinação e timestamps | **Prioritário** para benchmark M0 |
| **`sherpa-onnx` (Candidato B)** | Apache-2.0 (framework); validar licença por checkpoint | APIs Android e offline bem documentadas; streaming depende do modelo específico, não do framework | **Comparação secundária** caso `whisper.cpp` falhe em G3/G6/G7 |
| **`Vosk small-pt` (Candidato C)** | Apache-2.0 (API e `small-pt`); modelo PT maior é GPLv3 conforme catálogo | Leve (31 MB no catálogo upstream), porém catálogo reporta WER alto em benchmarks públicos (`68,92%` CORAA dev / `32,60%` CV test — **não extrapolar ao Pausa**) | **Baseline leve apenas**; não adotar em produção sem passar gates |
| **`TarsosDSP` / `Praat` / `openSMILE`** | GPLv3 (`TarsosDSP`, `Praat`) / dual com restrição comercial (`openSMILE`) | Referências técnicas úteis para pesquisa/bancada externa | **Não incorporar** no app na política permissiva inicial |
| **ASR em nuvem** | Variável | Viola requisito *local-first* e privacidade por padrão (SPEC §1.1, §9) | **Descartada** |

## Impacto nos critérios (AC / G)

- **G2 (VAD) — `BLOCKED`:** meta F1 ≥0,90 (quieto) / ≥0,80 (moderado); MAE boundary ≥300 ms ≤150 ms.
- **G3 (ASR) — `BLOCKED`:** meta WER verbatim ≤20% (quieto) / ≤30% (ruído moderado).
- **G4 (Ritmo) — `BLOCKED`:** meta MAE WPM global ≤10 e P90 ≤20.
- **G5 (Muletas) — `BLOCKED`:** meta precisão ≥0,80 e recall ≥0,65 por termo e contexto.
- **G6 (Timestamps) — `BLOCKED`:** meta erro mediano ≤250 ms e P90 ≤750 ms.
- **G7 (Desempenho) — `BLOCKED`:** meta análise pós-sessão de 3 min p95 ≤90 s (S25 Ultra) e ≤180 s (intermediário 6 GB); pico RSS ≤600 MB.
- **AC01, AC02, AC05, AC06:** suportados pelo modo acústico explícito, validação SHA-256 do manifesto e não fabricação de texto em silêncio/ruído extremo.
- **AC14:** exige auditoria de licença runtime + pesos, SBOM e verificação de páginas de 16 KB.

## Condição de revisão

- Reabrir este ADR assim que:
  1. `ndk` e `cmake` estiverem instalados localmente;
  2. Os aparelhos físicos alvo (S25 Ultra e intermediário 6 GB) estiverem disponíveis via `adb`;
  3. O corpus PT-BR consentido (ou piloto inicial autorizado) for provisionado fora da árvore Git.
- Caso `whisper.cpp` falhe em G3, G6 ou G7 no holdout, executar comparação equivalente com `sherpa-onnx` e/ou quantizações/tamanhos menores e registrar resultado real com hash das fixtures, condições acústicas e estado térmico.

## Decisões pendentes do proprietário

- Aprovar e fornecer acesso (fora do Git) ao **corpus PT-BR consentido** para benchmark.
- Definir o **aparelho intermediário de 6 GB RAM** que servirá de alvo junto ao S25 Ultra.
- Definir a **licença final do Pausa** e confirmar a política de aceitação de dependências permissivas (bloqueando GPL/restrições comerciais até decisão explícita).
- Confirmar a origem e assinatura do **manifesto de modelos** para distribuição de produção.
