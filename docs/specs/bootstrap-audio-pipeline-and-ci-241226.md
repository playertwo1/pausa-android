# feat(init): estruturar app Android, CI Gradle e pipeline de gravação com live waveform (S01–S03)

**C1 · pausa-android · 24/12/2026**

## Escopo
- Estruturar Android Kotlin/Compose e workflow Gradle com ktlint, testes unitários e build APK. Mapear as referências S01–S03 de `24c6b3d` antes de definir as telas.
- Gravar localmente em chunks e persistir metadados suficientes para recuperar sessão interrompida sem perder trechos finalizados. Exibir waveform ao vivo e indicação de pausa/ritmo; se ritmo não puder ser medido com confiança, sinalizar indisponível.
- Pausar automaticamente ao perder foco de áudio ou detectar chamada recebida conforme APIs/permissão da versão Android. Não gravar a chamada; validar que a retomada não ocorre inadvertidamente.
## Fora de escopo
- S04–S19, Whisper offline, upload de áudio e análise remota. [Flambo](https://github.com/MoHamed-B-M/flambo) é referência, não dependência automática.
## Aceite
- Máquina de estados IDLE → RECORDING → PAUSED → STOPPED coberta, incluindo perda de foco, encerramento, restauração e negação de microfone. CI verde. Testar chamada/perda de foco e movimento da waveform em dispositivo e distinguir resultados simulados dos físicos.
- Primeiro APK release versionado v0.1.0-alpha (verificar versão existente antes de publicar) com changelog.

## Entrega
- Antes de editar, verificar o estado atual na branch principal e ler a orientação existente no repo. Mapear arquivos, evitar duplicar mudanças já presentes e executar testes, lint e build pertinentes.
- Documentar comandos, SHA, versões e PASS / FAIL / NOT RUN. Para mudança funcional com APK/EXE, manter identidade/assinatura existentes, incrementar a versão e documentar o changelog; não publicar binário sem as validações requeridas.

Esta PR contém somente a especificação. Implementação, testes, build e release: NOT RUN nesta etapa.
