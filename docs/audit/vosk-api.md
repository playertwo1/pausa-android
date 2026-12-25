# Auditoria documental: `alphacep/vosk-api` (baseline leve `small-pt`)

> **Estado atual:** `DOCUMENTAL_ONLY` · `BLOCKED_NO_NDK_AND_DEVICE` · `NOT_APPROVED_FOR_RELEASE`  
> **Papel no Pausa:** Candidato C — baseline leve para comparação no benchmark M0 (**não incluir em produção sem passar pelos gates §10**).  
> **Referências:** [SPEC §4.3, §8, §10](../SPEC.md) · [Protocolo M0](../benchmark/README.md) · [Índice de auditoria](README.md)

---

## 1. Origem oficial e rastreabilidade

| Campo | Valor / estado |
|---|---|
| Repositório oficial | [alphacep/vosk-api](https://github.com/alphacep/vosk-api) |
| Catálogo oficial de modelos | [alphacephei.com/vosk/models](https://alphacephei.com/vosk/models) · [vosk-space/models.md](https://github.com/alphacep/vosk-space/blob/master/models.md) |
| Mantenedor | Alpha Cephei (`alphacep`) |
| Tag / release fixada | **PENDENTE** — não clonado neste ambiente |
| Commit SHA exato | **PENDENTE** — exigir pin de SHA e revisão do artefato `vosk-android` |
| Data da referência documental | 22/12/2026 (`docs/SPEC.md` §8) + checagem documental pública |
| Notice / Third-party / SECURITY | **PENDENTE** — auditar dependências nativas (Kaldi/OpenFST/BLAS) empacotadas em `libvosk.so` e permissões do AAR |
| Build físico / benchmark M0 | **NÃO EXECUTADO** (`BLOCKED_NO_NDK_AND_DEVICE`) |

## 2. Licenças (Runtime vs. Pesos / Checkpoints)

| Camada | Licença indicada | Riscos e ações pendentes |
|---|---|---|
| **API / runtime (`vosk-api`)** | **Apache-2.0** | Permissiva; verificar avisos e licenças transitivas de Kaldi/OpenFST/etc. incluídas no binário Android (`libvosk.so`). |
| **Modelo `vosk-model-small-pt-0.3` (~31 MB)** | **Apache-2.0** (conforme catálogo upstream) | Candidato permitido na política permissiva inicial, mas exige confirmação de origem, NOTICE e SHA-256 antes do uso. |
| **Modelo PT maior (catálogo Vosk)** | **GPLv3** (conforme `docs/SPEC.md` §8) | **BLOQUEADO** na política permissiva inicial do MVP. Não incluir nem distribuir sem decisão formal de licenciamento pelo proprietário. |

> [!WARNING]
> **Risco de qualidade conhecido (documental):** O catálogo upstream citado em `docs/SPEC.md` §8 indica para `small-pt` (~31 MB) **WER 68,92% (CORAA dev) / 32,60% (CV test)**. Esses números **não podem ser extrapolados** para o Pausa sem benchmark no corpus próprio, mas sinalizam alto risco de reprovação no gate **G3** (WER verbatim ≤ 20% quieto / ≤ 30% ruído moderado). Não escolher Vosk apenas pelo tamanho pequeno.

## 3. ABI, CMake e SDK

| Item | Situação documental | Ação / gate futuro |
|---|---|---|
| **ABIs alvo** | AAR `vosk-android` distribui binários nativos pré-compilados (`libvosk.so`) | Confirmar se `arm64-v8a` está atualizado e sem bloat desnecessário de ABIs não usadas. |
| **Build system** | Gradle AAR (compilação nativa direta via Kaldi/CMake é mais complexa que `whisper.cpp`) | Avaliar custo de manutenção caso seja necessário recompilar `libvosk.so` do fonte para 16 KB. |
| **minSdk / targetSdk** | `minSdk 26` proposto (`docs/SPEC.md` §3) | Validar API level mínimo do AAR escolhido e compatibilidade com toolchain de B02. |

## 4. Suporte a páginas de memória de 16 KB

- **Requisito:** `libvosk.so` deve ter alinhamento ELF de **16 KB (`0x4000`)** para Android 15+ / Google Play.
- **Situação do upstream:** Releases antigas de `libvosk.so` foram compiladas com alinhamento legado de **4 KB**, gerando alertas na Google Play Console e falhas `UnsatisfiedLinkError` em dispositivos/emuladores com kernel de 16 KB.
- **Estado atual:** **NÃO VERIFICADO — RISCO ALTO** (`BLOCKED_NO_NDK_AND_DEVICE`).
- **Verificação obrigatória futura:** Confirmar se existe release oficial recente recompilada com alinhamento 16 KB e inspecionar `libvosk.so` com `llvm-readelf -l` e `zipalign -c -P 16`. Se não houver release oficial 16 KB, marcar como incompatível para distribuição sem rebuild próprio auditado.

## 5. Memória, threads, cancelamento, timestamps e erros

| Aspecto | Avaliação documental | Risco / requisito do Pausa |
|---|---|---|
| **Memória (RSS)** | Tende a consumir menos RAM que Whisper `base`, favorável ao limite G7 (≤ 600 MB) | Medir RSS real com o modelo `small-pt` carregado e em sessão de 3 min. |
| **Threads** | Configurável de forma limitada no runtime Kaldi/Vosk | Avaliar comportamento térmico e uso de CPU no benchmark M0. |
| **Cancelamento** | Processamento incremental por chunks permite parar de alimentar áudio | Validar liberação imediata de `Recognizer`/`Model` em `finally` sem leak nativo. |
| **Timestamps** | Suporte a timestamps de palavra (`setWords(true)`) no JSON de saída quando suportado pelo grafo | Validar precisão real em fala espontânea PT-BR contra gate **G6** (mediana ≤ 250 ms, P90 ≤ 750 ms). |
| **Erros e hesitações** | Vocabulário fechado/restrito pode omitir hesitações PT-BR ou distorcer nomes próprios/termos empresariais | Risco elevado para **G5** (precisão ≥ 0,80 e recall ≥ 0,65 para muletas). |

## 6. Riscos de telemetria, rede e permissões

- **Runtime local:** Projetado para reconhecimento offline sem telemetria.
- **Artefato Android:** **PENDENTE DE AUDITORIA** — revisar `AndroidManifest.xml` mergeado e wrappers Java/Kotlin do SDK para garantir ausência de permissões inesperadas ou chamadas de rede.
- **Download de modelos:** Caso avaliado, não usar URLs mutáveis sem verificação SHA-256.

## 7. Critério para aprovação futura (saída de `BLOCKED`)

Para que `vosk-api` + `small-pt` possa ser sequer considerado para além de baseline M0:

1. Fixar **tag + commit SHA exato** de `vosk-api` e **SHA-256** de `vosk-model-small-pt-0.3` (rejeitar modelo PT maior GPLv3).
2. Comprovar **alinhamento ELF 16 KB** em `libvosk.so` (em release oficial verificada ou rebuild auditado).
3. Auditar licenças transitivas de Kaldi/OpenFST/BLAS incluídas no binário nativo.
4. Executar benchmark físico M0 ([protocolo](../benchmark/README.md)) com mesmo corpus de `whisper.cpp` e `sherpa-onnx` e comprovar gates **G3** (WER verbatim ≤ 20% quieto / ≤ 30% moderado), **G5** (muletas), **G6** (timestamps) e **G7** (latência/RSS).
5. Caso falhe em **G3** ou **16 KB**, manter apenas como baseline histórico em M0 e **não empacotar no app**.
