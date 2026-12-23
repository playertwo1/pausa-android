# Contribuição futura

Escolha uma linha liberada do [roadmap](ROADMAP.md) e a branch do §11.1. Antes de editar, identifique baseline, dependências, não objetivos, AC, dados sintéticos e arquivos sob sua responsabilidade. Combine a versão das portas entre produtores e consumidores. Registre decisões em ADR.

## Verificação no Windows após a fundação

Confirme tarefas e variantes reais. Hoje o wrapper ainda não existe.

```powershell
git status -sb
.\gradlew.bat --version
.\gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
adb devices -l
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:assembleRelease
```

Em alvo de teste autorizado e isolado, instalar o APK debug com `adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk` após confirmar pacote e assinatura. Não desinstalar para contornar conflito. Emulador cobre UI. Microfone, temperatura e desempenho requerem hardware.

## Revisão e entrega

Uma proposta por Bxx. Informar base e SHA, P/AC/G, alterações, comandos e resultados, regressões, imagens sem conteúdo pessoal, riscos e reversão. Revisor independente reproduz pontos críticos. Corrigir e repetir na árvore integrada. CI futura com ações por SHA, privilégios mínimos, lint, unitários, build debug e emulação quando possível. Bloquear mudança com vulnerabilidade crítica sem tratamento, licença desconhecida ou teste obrigatório falhando.

Atualizar documentação e changelog. AC14 exige proprietário, assinatura, instalação, versões monotônicas, SHA-256, SBOM, avisos, ABIs e páginas de 16 KB. Registrar autorização antes de publicação.
