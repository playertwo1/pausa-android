# Pausa · direção visual proposta

[Prancha original](docs/referencias/PRANCHA_GERAL.png) · [19 telas, estados e links individuais](docs/TELAS.md) · [Fonte §7](docs/SPEC.md)

O tempo é o elemento principal durante a fala. Depois, a prioridade passa para a evidência e uma ação que a pessoa consiga repetir. Os anéis aproximam abertura, ensaio e metrônomo. Usar barras apenas quando houver sinal ou amostras disponíveis.

|Papel|Aplicação proposta|
|---|---|
|Fundo e planos|#080909, #141718 e #1B2021. Agrupar itens relacionados, bordas discretas, evitar cartão por linha|
|Texto|#F1F3EF e #A8B1AE. Sans do sistema ou Inter licenciada, títulos 28–32 sp, corpo 16 sp, legenda ≥12 sp, dígitos tabulares no timer|
|Ação e estados|Menta #63D8AC com texto escuro, âmbar #E9BC72 para limitações, coral #F28B8C para erro. Acompanhar com texto e símbolo|
|Medidas|Grade 8 dp, margens 20 dp, raios 16–24 dp, toque ≥48 dp, respeitar barras do sistema e teclado|

## Percurso e recuperação

1. S01–03 apresentam privacidade, modelo com tamanho real ou alternativa acústica e Hoje sem resultados fictícios. S02 explica o acesso. Pedir microfone ao iniciar conforme §2.1. Negativa permanente oferece Ajustes.
2. S04 abre S06 e recebe o BPM escolhido. Após 3 s canceláveis, S05 ocupa a tela sem abas. Timer sob demanda no TalkBack. Pulso opcional 30–90 BPM, inicial 45, relógio monotônico, sem som, vibração ou pulsos atrasados. Reduzir movimento troca expansão por indicador discreto. Nível a 10–15 Hz.
3. S14 distingue interrupção de pausa voluntária. Explicar motivo, tempo recuperável e opções de analisar ou descartar. Nunca religar o microfone automaticamente.
4. S07 usa progresso indeterminado quando necessário. Cancelar oferece manter sessão incompleta. S08 abre denominadores e limitações, recomenda uma ação. S09 busca com margem de 2 s, permite confirmar, rejeitar e editar. Sem áudio retido, explicar e manter apenas texto autorizado.
5. Hoje, Histórico e Ajustes são raízes. S10 filtra período e modo. S11 oferece tabela com unidades e aguarda três sessões válidas. S12–13 separam apagar, reter e exportar. Informar que cópias compartilhadas persistem.

## Estados complementares criados para este plano

|[S05 pausado](docs/design/S05-pausado.png)|[S08 somente acústico](docs/design/S08-acustico.png)|
|---|---|
|![Timer parado, retomar e encerrar](docs/design/S05-pausado.png)|![Relatório sem transcrição, com fala e pausa mediana](docs/design/S08-acustico.png)|
|Congelar anéis e timer. “Pulso visual ligado” indica preferência. Mostrar “Microfone inativo” só após confirmação do controlador.|Valores ilustrativos. Exibir mediana apenas com pausas elegíveis e G2 válido. Omitir onda se faltarem amostras. Explicar indisponibilidade de WPM e candidatos.|

São estudos gerados a partir de S05 e S08. Usar os tokens acima e textos validados, sem reproduzir texturas geradas. S08 original usa mediana e o wireframe usa média. Preferir mediana identificada e disponibilizar média nos detalhes. S11 deve calcular a mediana real das três primeiras sessões qualificadas, mesmo quando o desenho sugerir outro número.

## Revisão por entrega

Conferir hierarquia, estados vazios, falha de modelo, armazenamento cheio e recuperação. Em paisagem propor timer e controles lado a lado, reduzindo primeiro a ilustração. A 200% permitir rolagem e quebra de rótulos, manter Encerrar alcançável. Validar contraste, ordem do foco, TalkBack, movimento reduzido e rotação sem reiniciar. Anexar capturas sintéticas por estado, comparar com o PNG e registrar diferenças justificadas. S15–19 ficam fora do MVP.

## Proposta V2 · Contornos e movimento

[Galeria com prancha, animações e alternativas estáticas](docs/design/v2/README.md) para S03, S05, S08 e S09. Avaliar em conjunto com as referências originais antes de adotar.

[Galeria S01–S19 com PNG e GIF por tela](docs/design/v2/telas/README.md) · [Prancha de abertura, pulso e evolução](docs/design/v2/conceitos.png)
