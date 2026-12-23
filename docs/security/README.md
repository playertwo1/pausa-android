# Privacidade e resposta a incidentes

[Modelo de ameaças original, §9](../SPEC.md). Plano de engenharia sujeito à revisão do proprietário e revisão jurídica antes da distribuição.

|Fronteira|Controle e prova exigida|
|---|---|
|Microfone → sessão|RECORD_AUDIO contextual, captura visível só em primeiro plano. Revogar, trocar rota e sair devem liberar recursos sem reinício automático|
|Sessão → disco|Arquivos privados com AES-GCM por bloco, nonce único e chave não exportável no Keystore. Proteger texto e tokens. Inspecionar WAL, logs, backups e cache. Limpar temporário nativo ao sair e ao reiniciar|
|Download → motor|Flavor offline sem INTERNET, importação manual verificada. Com download usar HTTPS autorizado, tamanho, hash, manifesto assinado em produção e promoção atômica do .part. Testar corrupção e espaço insuficiente|
|Histórico → exclusão|Salvar texto apenas por escolha. Marcar PENDING_DELETE, cancelar jobs, limpar arquivo, cache e relações, repetir após falha. Sem migração destrutiva ou promessa de apagamento físico|
|Resumo → exterior|Prévia e consentimento por campo, JSON v1 UTF-8 até 64 KB, UTC, eventId idempotente, validar enum e schema §6.2. SAF/Share Sheet sem áudio ou texto por padrão. Explicar irreversibilidade da cópia|

Em incidente, suspender a saída ou versão afetada, preservar somente evidência mínima sem conteúdo, avisar o responsável, avaliar alcance e obrigações, corrigir e repetir G9 e AC08/09. Não enviar voz para depuração. Chave perdida exige explicar indisponibilidade e oferecer descarte confirmado. Não recuperar com cópia em claro.
