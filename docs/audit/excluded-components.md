# Componentes excluídos do app MVP · B01

> **Estado:** `EXCLUDED_FROM_MVP` (política permissiva inicial conforme `docs/SPEC.md` §8)  
> **Referências:** [SPEC §8](../SPEC.md) · [Índice de auditoria](README.md) · [Matriz de licenças e 16 KB](matriz-licencas-16kb.md)

Os componentes abaixo **NÃO DEVEM** ser incorporados, linkados ou empacotados no aplicativo Android do MVP do Pausa. A política inicial do projeto adota dependências permissivas sempre que possível enquanto a licença final de distribuição ainda aguarda decisão formal do proprietário (`docs/SPEC.md` §8 e §13).

> [!NOTE]
> GPL não é proibida por si só, mas exige uma decisão informada de distribuição (abertura de fonte / compatibilidade de licença). Nenhuma restrição de licença deve ser contornada tecnicamente.

---

## Resumo de exclusões

| Componente | Origem oficial | Licença indicada | Uso previsto na SPEC | Motivo da exclusão do MVP |
|---|---|---|---|---|
| **TarsosDSP** | [JorenSix/TarsosDSP](https://github.com/JorenSix/TarsosDSP) · [LICENSE](https://github.com/JorenSix/TarsosDSP/blob/master/LICENSE) | **GPLv3** | Pitch (F0) / RMS | Copyleft forte incompatível com a política permissiva inicial; manter apenas como referência conceitual/benchmark externo. |
| **Praat** | [praat/praat](https://github.com/praat/praat) · [Licença oficial](https://praat.org/manual/License.html) | **GPLv3 ou posterior** (para distribuição do todo) | Referência externa fonética / F0 | Ferramenta de bancada; não incorporar código no app Android. |
| **openSMILE** | [audeering/openSMILE](https://github.com/audeering/opensmile) · [Licenciamento](https://github.com/audeering/opensmile/blob/master/README.md#licensing) | **Dual** (restrição comercial na versão gratuita) | Features acústicas | Proibida a distribuição no app sem licença comercial formalmente aprovada. |
| **MediaPipe** | [google-ai-edge/mediapipe](https://github.com/google-ai-edge/mediapipe) · [LICENSE](https://github.com/google-ai-edge/mediapipe/blob/master/LICENSE) | **Apache-2.0** (framework); pesos/assets com licenças próprias | Eventual vídeo e postura (P16) | Fora do escopo do MVP — adiado para **V2**, exigindo evidência de valor e novo modelo de ameaças. |
| **openai/whisper (Python)** | [openai/whisper](https://github.com/openai/whisper) | Verificar licença dos pesos e conversão específica | Controle externo / benchmark desktop | Não empacotar Python/PyTorch no Android; usado apenas como referência de ASR e model card em bancada. |

---

## Detalhamento por componente

### 1. `JorenSix/TarsosDSP` — **GPLv3** (`EXCLUDED_COPYLEFT`)
- **Por que fica fora:** A licença GPLv3 impõe obrigações de copyleft sobre obras derivadas distribuídas. Como a licença final do Pausa (open source vs. comercial) ainda será decidida pelo proprietário, incorporar código GPLv3 no MVP criaria bloqueio jurídico imediato.
- **Alternativa adotada:** No MVP, o cálculo de nível RMS / clipping (**M06**) é simples e implementado diretamente em código próprio determinístico (`core/audio` / `core/metrics`). Para F0/variação tonal (**M07**, fase V1.2), pesquisar e validar implementação própria/permissiva testada contra o **G10** (erro mediano ≤ 1 semitom).
- **Uso permitido:** Referência conceitual e benchmark externo fora do repositório do app.

### 2. `praat/praat` — **GPLv3 ou posterior** (`EXCLUDED_COPYLEFT_BENCH_ONLY`)
- **Por que fica fora:** Distribuição combinada sob GPLv3+, inadequada para embutir no app Android na política permissiva inicial. Além disso, o Praat é orientado à análise fonética de bancada/desktop.
- **Uso permitido:** Ferramenta externa de bancada para validar algoritmos de F0 e referência acústica na fase V1.2 (nunca como dependência ou código copiado no app).

### 3. `audeering/openSMILE` — **Licença dual / restrição comercial** (`EXCLUDED_COMMERCIAL_RESTRICTION`)
- **Por que fica fora:** A versão gratuita do openSMILE possui restrições comerciais. Distribuí-lo dentro do app Android sem licença comercial formalmente adquirida e aprovada viola os termos do mantenedor.
- **Uso permitido:** Pesquisa interna estritamente dentro dos termos da licença, fora da distribuição do app.
- **Reabertura:** Somente com decisão formal e contrato comercial aprovado pelo proprietário.

### 4. `google-ai-edge/mediapipe` — **Apache-2.0, adiado para V2** (`DEFERRED_V2`)
- **Por que fica fora do MVP:** Embora o framework utilize licença Apache-2.0 (permissiva), o requisito de vídeo e postura (**P16**) pertence à **V2** — expressamente fora dos objetivos do MVP (`docs/SPEC.md` §2 e §8). Além disso:
  - Pesos e assets de modelos têm licenças próprias que precisam de auditoria individual.
  - Câmera introduz um novo modelo de ameaças de privacidade e LGPD.
  - Política de produto proíbe julgamento de aparência.
  - Trazer MediaPipe no MVP aumentaria drasticamente o tamanho do APK (meta ≤ 50 MB sem pesos) e o esforço de conformidade 16 KB sem valor para o núcleo de áudio.
- **Reabertura:** Apenas após o MVP validado, com evidência de valor, novo threat model e auditoria dedicada de pesos/16 KB.

### 5. `openai/whisper` (stack Python) — **Controle externo** (`BENCHMARK_ONLY`)
- **Por que fica fora do app:** É a implementação de referência em Python/PyTorch, inadequada para empacotamento direto em Android.
- **Uso permitido:** Referência para model cards, licenças dos pesos originais e controle de qualidade externo em desktop durante o benchmark M0. No Android, a execução é avaliada via `whisper.cpp` ou `sherpa-onnx` com modelos multilíngues (`pt`, tarefa `transcribe`).
