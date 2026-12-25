# ADR-004: Retenção mínima, criptografia de áudio e exclusão coordenada

| Campo | Valor |
|---|---|
| Status | **Proposto** (depende de validação do proprietário sobre retenção/backup e implementação em B07) |
| Data | 24/12/2026 |
| Responsável | B01-ADRs (Dados / Segurança / Privacidade) |
| Base SHA | `24c6b3d` (`main`) |
| Referências | [SPEC §§4.1, 6.1, 6.2, 9, 10.2, 13](../SPEC.md) · [qa/README.md](../qa/README.md) |

## Contexto

Voz e transcrições podem conter dados pessoais e sensíveis. O Pausa adota privacidade por padrão: armazenamento estritamente local, sem telemetria, sem upload automático, sem uso de voz para biometria e sem promessa de apagamento físico garantido em memória flash. Ao mesmo tempo, o usuário precisa ouvir trechos específicos durante a revisão (`S09`) e poder excluir sessões ou todos os dados de forma confiável mesmo após falhas ou reinício do app.

No MVP, o volume bruto estimado para uma sessão de 180 s a 16 kHz mono PCM16 é `180 × 16.000 × 2 = 5.760.000 bytes` (~5,76 MB) antes de overhead de criptografia/container.

## Decisão

1. **Política padrão de retenção de áudio:**
   - **Padrão:** excluir o áudio bruto após conclusão da revisão **ou** após janela explícita de revisão de **24 h** (com botão "apagar agora" visível em `S09`/`S13`).
   - **Retenção opcional (opt-in explícito do usuário):** **7 / 30 / 90 dias**, registrada em `DataStore` e refletida em `Session.retentionUntil`.
   - Histórico mantém métricas por padrão até exclusão pelo usuário; texto/revisões permanecem apenas quando o usuário optar por salvar. Se o áudio não for mantido, a UI explica claramente que o playback posterior não estará disponível.

2. **Criptografia autenticada por chunk e Android Keystore:**
   - Arquivos de áudio e textos sensíveis (`rawTextEncrypted`, `textEncrypted`) armazenados apenas em diretório privado interno (sem URIs públicas).
   - Criptografar áudio com **AES-GCM por chunk**, usando chave não exportável protegida pelo **Android Keystore** e nonce/IV único por chunk.
   - Falha ou invalidação de chave (ex.: alteração de lockscreen em cenários específicos) deve ser tratada graciosamente: informar ao usuário a perda do material criptografado sem crashar nem expor conteúdo em logcat.
   - Caso um adaptador nativo de ASR exija temporário PCM em disco, mantê-lo exclusivamente em cache privado apenas pelo tempo da análise, removendo-o em `finally` e cobrindo resíduos na varredura de inicialização.

3. **Backup e extração de dados:**
   - Configurar `android:allowBackup="false"` e **`dataExtractionRules`** explícitas no manifesto excluindo banco de dados, WAL, áudios criptografados, cache e arquivos temporários de backup em nuvem e transferência direta.
   - Exportação externa ocorre apenas por ação explícita do usuário via **SAF / Share Sheet** (resumo JSON versionado, **sem áudio e sem transcrição por padrão**).

4. **Exclusão coordenada (`PENDING_DELETE`) e varredura na inicialização:**
   - Ao excluir sessão ou "excluir tudo":
     1. Marcar registro/artefato como **`PENDING_DELETE`** em transação Room;
     2. Cancelar jobs pendentes relacionados (`ExportJob`, análise);
     3. Remover arquivos privados de áudio, temporários e registros relacionados (FK cascade);
     4. Confirmar conclusão apenas após remoção dos artefatos.
   - Na **inicialização do app**, executar varredura idempotente para concluir exclusões `PENDING_DELETE` interrompidas por crash/morte de processo e limpar temporários órfãos de cache.

5. **Player local seguro:**
   - Adotar **player local seguro via streaming descriptografado em memória/chunk** (descriptografando somente os chunks necessários para seek com margem de ±2 s e reprodução do trecho em `S09`), evitando gravar uma cópia PCM/WAV inteira descriptografada em disco durante o playback.

6. **Persistência estruturada e migrações:**
   - Room com schemas exportados e **migrações explícitas testadas**; **proibido** `fallbackToDestructiveMigration()` em produção.
   - Sem índices FTS no MVP (para não conflitar com política de criptografia de texto).

## Alternativas consideradas

| Alternativa | Prós | Contras | Decisão |
|---|---|---|---|
| **Áudio em claro em diretório privado** | Menor complexidade e uso direto por `MediaPlayer`/JNI | Exposição ampliada em backup/dispositivo inspecionado; não atende SPEC §4.1 e §9 | Descartada |
| **Descriptografar arquivo inteiro em cache antes do playback** | Integração simples com `Media3`/`MediaPlayer` padrão | Cria cópia temporária legível em disco e aumenta superfície de vazamento em crash | Descartada; preferir streaming em memória/chunk |
| **Reter áudio indefinidamente por padrão** | Playback sempre disponível no histórico | Acúmulo de dados vocais sensíveis e uso desnecessário de armazenamento | Descartada; padrão é revisão/24 h com opt-in 7/30/90 dias |
| **Criptografia de banco inteiro (SQLCipher)** | Criptografa metadados e índices juntos | Dependência nativa adicional, maior tamanho de APK e complexidade de migração/Keystore | Não obrigatória no MVP; avaliar se auditoria de ameaças em B07/B10 exigir |

## Impacto nos critérios (AC / G)

- **AC08:** exclusão via `PENDING_DELETE` + limpeza de arquivos/cache/jobs + varredura no boot garante que reiniciar o app não ressuscita histórico.
- **AC09:** exportação JSON exige preview e consentimento; exclui áudio e transcrição por padrão e não realiza tráfego de rede.
- **AC12:** falha de análise preserva áudio conforme política de retenção escolhida ou permite descarte imediato.
- **G9 (Privacidade):** 0 requisições externas em sessão offline, 0 conteúdo de áudio/transcrição em logcat e exclusão validada.

## Condição de revisão

- Revisar após implementação e testes de **B07** (falha no meio da exclusão, reinício durante `PENDING_DELETE`, invalidação de chave Keystore e inspeção de WAL/cache/backup).
- Revisar antes da distribuição pública em **B10** caso haja mudança legal/LGPD ou solicitação do proprietário por política diferente de backup ou retenção.
- Avaliar eventual adoção de `Media3` com `DataSource` customizado descriptografado caso o player local manual apresente limitações de seek/acessibilidade em S09.

## Decisões pendentes do proprietário

- Aprovar formalmente a **política de retenção padrão** (após revisão ou 24 h) e as opções opt-in (**7 / 30 / 90 dias**).
- Confirmar manutenção de **`allowBackup=false`** (sem backup automático em nuvem) na versão de distribuição.
- Definir revisão jurídica/política de privacidade (LGPD) antes de qualquer distribuição pública fora do piloto pessoal.
