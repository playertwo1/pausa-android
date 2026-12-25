# Modelo de Ameaças, Privacidade e Resposta a Incidentes — Pausa Android

**Status:** proposta de engenharia (sujeita à revisão humana e jurídica antes de distribuição)  
**Data:** 2026-12-24  
**Revisão base:** `24c6b3d`  
**Fontes normativas:** [SPEC.md](../SPEC.md) §9 · [security/README.md](README.md)

> [!NOTE]
> Este documento estabelece controles de engenharia e não constitui parecer jurídico. Voz e transcrição podem conter dados pessoais e sensíveis; o Pausa não realiza identificação biométrica, gravação de terceiros ou captura em segundo plano no MVP.

## 1. Fronteiras de confiança

1. **Microfone → sessão em memória:** entrada sensível sob controle exclusivo do usuário em primeiro plano.
2. **Sessão → armazenamento local:** arquivos privados, banco Room, WAL, cache e temporários nativos.
3. **Origem externa → motor local (download/importação):** manifesto, pesos de modelo e arquivos selecionados via SAF.
4. **Histórico → exclusão:** coordenação entre banco, arquivos, cache e jobs persistidos.
5. **Resumo local → exterior:** exportação JSON v1 via SAF/Share Sheet e integrações futuras opt-in.

## 2. Matriz das 10 ameaças (§9)

| # | Ameaça | Vetor / Impacto | Controles de implementação | Módulo responsável | Prova / teste exigido | Gate / AC |
|---|---|---|---|---|---|---|
| T01 | **Captura sem intenção** | Gravação oculta, autostart ou permanência após sair da tela | `RECORD_AUDIO` solicitado just-in-time ao iniciar; indicador visual explícito durante `RECORDING`; sem boot receiver nem autostart; MVP captura somente em primeiro plano; revogação, troca de rota ou saída libera microfone em `finally` sem retomada automática | `B03` (e permissões base em `B02`) | Abrir/fechar app, negar/revogar permissão, enviar para background, chamada e troca de rota Bluetooth | G1, G9, AC04 |
| T02 | **Exposição de voz e texto** | Leitura em disco, logs, backup, WAL ou cache nativo | Diretórios privados internos; **AES-GCM** autenticado por chunks com **nonce único por chunk** e chave não exportável no **Android Keystore**; `rawTextEncrypted` e `textEncrypted` no Room; `android:allowBackup="false"` e `dataExtractionRules`; sem áudio/transcrição em `logcat`; temporário PCM nativo (se exigido por JNI) só em cache privado, limpo em `finally` e varrido no boot | `B07` (`B05` para cache nativo, `B08` para player/UI) | Inspecionar backup, `logcat`, arquivos privados, WAL e cache após sessão e após reinício | G9, AC08 |
| T03 | **Modelo adulterado** | Substituição ou corrupção de pesos/manifesto gerando crash ou comportamento malicioso | HTTPS allowlist; **manifesto assinado** em produção com chave fixada; verificação obrigatória de `sizeBytes` e **SHA-256** antes da ativação; download em `.part` com rename atômico; flavor offline sem permissão `INTERNET` (importação manual verificada); não carregar modelo incompatível | `B05` | Arquivo truncado, SHA-256 divergente, assinatura inválida, simulação MITM e falta de espaço | AC05 |
| T04 | **Importação maliciosa** | Path traversal, arquivo corrompido, overflow de tamanho/duração (V1.1) | Uso exclusivo de Storage Access Framework (sem permissão ampla de armazenamento); limite de 10 min e 100 MB; MIME sniff e decodificação em sandbox do SO quando possível; nomes internos gerados (UUID), nunca nome do usuário | `B07` / futuro V1.1 (contratos de arquivo) | Path traversal, arquivo truncado/corrompido, excesso de tamanho/duração, ZIP bomb se houver ZIP | P10 (V1.1) |
| T05 | **Vazamento por exportação ou LLM** | Exposição acidental de áudio/texto ou envio silencioso para rede | Exportação JSON v1 (`UTF-8`, até 64 KB, UTC, `eventId` idempotente, enum/schema estrito §6.2) via SAF/Share Sheet; prévia e consentimento por campo; **áudio e transcrição excluídos por padrão**; zero requisições automáticas; aviso de irreversibilidade da cópia compartilhada | `B09` (validação de schema e fluxo UI) | Modo avião/proxy em sessão offline, validação de schema, revogação e inspeção de payload exportado | G9, AC09 |
| T06 | **Dependência comprometida** | Biblioteca maliciosa, CVE crítica ou licença incompatível | Versões pinadas sem range dinâmico; commit/tag SHA fixado em ações de CI e dependências nativas; SBOM gerado; scan de CVE; auditoria de licenças (bloqueio de GPL/restrições sem decisão humana) | `B02` (catálogo/CI) e `B10` (SBOM/auditoria final) | CI bloqueia dependência sem versão fixa, licença desconhecida ou CVE crítica sem tratamento | AC14 |
| T07 | **Dispositivo perdido** | Acesso físico ao aparelho ou tentativa de restauração em outro dispositivo | Armazenamento privado protegido por chave não exportável do Keystore vinculada ao SO; `allowBackup="false"`; sem exportação automática; sem login/tokens em claro; documentação de que não há proteção contra dispositivo comprometido/root | `B07` | Lockscreen, tentativa de backup/restore e simulação de invalidação de chave | G9, AC08 |
| T08 | **Telemetria indevida** | Vazamento de conteúdo ou metadados de voz por SDKs de analytics | Telemetria **desligada por padrão**; zero SDK de analytics, publicidade ou identificador de anúncio; eventual telemetria futura apenas técnica, sem conteúdo e com opt-in explícito | `B02` (dependências) e `B09` (ajustes/privacidade) | Inspecionar manifesto, dependências, payload de rede e `logcat` | G9, AC09, AC13 |
| T09 | **Falha de exclusão** | Dados ou arquivos residuais sobrevivendo após apagar sessão ou app interrompido | Marcação `PENDING_DELETE` em transação Room; cancelamento de jobs associados; exclusão coordenada de arquivo de áudio, cache, tokens e revisões (FK cascade); varredura e retentativa automática na inicialização; proibido `fallbackToDestructiveMigration` em produção; sem promessa de apagamento físico em flash | `B07` (motor) e `B09` (UI S10/S13) | Interromper processo no meio da exclusão, reiniciar app e verificar que histórico/arquivos não ressuscitam | G9, AC08 |
| T10 | **Injeção em LLM futuro** | Conteúdo da transcrição manipulando instruções de um LLM opcional (V1.3) | Tratar transcrição como dado **não confiável**; envio apenas opt-in mínimo em JSON estruturado; resposta do LLM validada por schema (`tip`, `evidenceIds`, `exercise`, `caveat`); sem ferramentas/autonomia; LLM nunca altera métricas determinísticas | Pós-MVP (V1.3); regra base documentada desde `B06` | Corpus de prompt injection embutido em transcrição simulada | V1.3 |

## 3. Controles obrigatórios de implementação

### 3.1 `allowBackup` e regras de extração
- Definir `android:allowBackup="false"` no `AndroidManifest.xml` do módulo `app`.
- Declarar `android:dataExtractionRules` excluindo explicitamente bancos Room, arquivos de áudio privados, DataStore com estado sensível e cache nativo de backup em nuvem e transferência dispositivo-a-dispositivo.
- Antes da distribuição pública, confirmar se existe qualquer necessidade de backup de preferências não sensíveis (áudio e transcrição permanecem fora).

### 3.2 Criptografia AES-GCM + Android Keystore
- Algoritmo: **AES-GCM autenticado** por chunks com **nonce único por chunk** (proibido reutilizar nonce com a mesma chave).
- Chave simétrica: gerada e mantida no **Android Keystore**, **não exportável**, sem cópia em claro em disco, logs ou backup.
- Dados protegidos: arquivos de áudio privados (`AudioAsset`), `rawTextEncrypted` (`TranscriptRevision`) e `textEncrypted` (`WordToken`).
- Temporário nativo: se o runtime JNI exigir PCM temporário, gravar apenas em cache privado pelo tempo estritamente necessário da inferência, apagar em `finally` e executar varredura de limpeza na inicialização do app.
- Limitação explícita: não prometer proteção contra dispositivo comprometido/root nem apagamento físico garantido em memória flash.

### 3.3 Manifesto de modelos e integridade
- Campos obrigatórios: `id`, `version`, arquitetura/ABI, idiomas, URL HTTPS allowlist, `sizeBytes`, `sha256`, licença e origem dos pesos, commit do runtime, requisitos de memória.
- Produção exige **manifesto assinado** com chave pública fixada no app.
- Fluxo atômico: download para `.part` → checar espaço livre e `sizeBytes` → calcular e comparar `sha256` → rename atômico → registrar `installState`. Falha descarta `.part` e permite retry explícito.
- Flavor offline não declara `android.permission.INTERNET` e aceita somente importação manual verificada.

### 3.4 Política de retenção de dados
| Dado | Política padrão MVP | Opções do usuário | Observação |
|---|---|---|---|
| **Áudio bruto** | **Não reter indefinidamente**; excluir após análise e janela explícita de revisão (proposta **24 h**) com botão *Apagar agora* | Conservar por **7 / 30 / 90 dias** ou apagar imediatamente | Ao excluir áudio, explicar que o playback por trecho deixa de estar disponível |
| **Métricas e histórico** | Mantidos localmente até exclusão pelo usuário | Excluir sessão ou *Excluir tudo* (S13) | Sem envio externo |
| **Transcrição e revisões** | Salvas apenas quando o usuário escolher salvar | Excluir sessão ou *Excluir tudo* | Armazenadas criptografadas |
| **Temporários / cache JNI** | Efêmeros (apenas durante sessão/análise) | — | Limpos em `finally` e varridos ao iniciar |
| **Exportações JSON** | Sob demanda do usuário | Prévia e seleção por campo | Cópias já compartilhadas fora do app são irreversíveis |

## 4. Mapeamento de controles por módulo (`B02–B09`)

| Módulo | Responsabilidade de segurança |
|---|---|
| **B02 — Fundação** | `allowBackup="false"`, `dataExtractionRules`, flavors sem `INTERNET` no offline, zero SDK de analytics/ads, catálogo de versões pinadas, permissões mínimas |
| **B03 — Áudio e Sessão** | `RECORD_AUDIO` contextual em primeiro plano, indicador visível, liberação garantida em `finally`, parada ao perder primeiro plano/revogar permissão, zero reinício silencioso |
| **B04 — VAD e Qualidade** | Processamento local em memória/buffer limitado, sem persistência extra de áudio, descarte seguro em interrupção |
| **B05 — ASR Local** | Manifesto assinado em produção, HTTPS allowlist, `sizeBytes` + SHA-256, `.part` + rename atômico, cancelamento JNI por token, limpeza de cache nativo |
| **B06 — Métricas e Treinador** | Motor determinístico isolado de rede/LLM, nunca inventa valor em ausência, base de separação dado vs. instrução |
| **B07 — Armazenamento e Privacidade** | AES-GCM por chunk + Android Keystore, criptografia de texto/tokens, `PENDING_DELETE` + limpeza/retentativa no boot, migrações explícitas (sem destrutiva), política de retenção |
| **B08 — Relatório e Revisão** | Player local compatível com arquivo criptografado, aviso claro quando áudio foi excluído, sem vazamento de texto em logs/toasts/notificações |
| **B09 — Histórico e Exportação** | S10–S13, exclusão individual e total com confirmação, exportação JSON v1 estrita (≤ 64 KB, sem áudio/texto padrão), aviso de irreversibilidade |

## 5. Procedimento de resposta a incidentes

1. **Contenção:** suspender imediatamente a saída, conector, versão ou download de modelo afetado.
2. **Evidência mínima:** preservar apenas metadados técnicos redigidos (versão, SHA, evento, horário) — **nunca enviar voz ou transcrição para depuração**.
3. **Notificação interna:** avisar o proprietário (Rafael) imediatamente com escopo preliminar e risco.
4. **Avaliação:** determinar alcance (dispositivos, versões, tipos de dado) e eventuais obrigações legais/LGPD aplicáveis com revisão jurídica.
5. **Correção e revalidação:** aplicar correção, auditar causa raiz e repetir obrigatoriamente **G9**, **AC08** e **AC09** (e qualquer outro gate afetado).
6. **Registro:** documentar incidente, decisão e evidência redigida antes de liberar nova versão.

## 6. Procedimento em perda ou invalidação de chave Keystore

- Quando o Android Keystore invalidar ou perder a chave (ex.: alteração de segurança do SO, falha de hardware ou restauração indevida):
  1. **Não tentar recuperar** usando cópia em claro, chave hardcoded ou fallback inseguro.
  2. Detectar a falha de decriptação de forma explícita sem crash nem stacktrace na UI.
  3. Exibir mensagem clara na tela S14 explicando que os dados locais protegidos pela chave anterior ficaram **indisponíveis**.
  4. Oferecer ação de **descarte confirmado** (limpar registros/arquivos órfãos via `PENDING_DELETE`) e geração de nova chave apenas para novas sessões.
  5. Registrar evento técnico local sem conteúdo pessoal.
