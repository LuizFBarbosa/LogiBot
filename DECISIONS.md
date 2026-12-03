# LogiBot — Decisões de projeto

Registro das escolhas feitas onde a especificação deixava margem. Cada etapa acrescenta sua seção.

## Etapa 1 — Esqueleto

| # | Decisão | Motivo |
|---|---|---|
| 1.1 | **AGP 9.4.1 + Kotlin 2.4.20 + KSP 2.3.13 + Hilt 2.60.1 + Gradle 9.7.1** | Mesma combinação já validada em outros projetos desta máquina. AGP 9 tem Kotlin embutido: `:app` e `:data` **não** aplicam `org.jetbrains.kotlin.android`. |
| 1.2 | Gradle roda com **JDK 21+** (CI: Temurin 21; local: JBR do Android Studio) | Gradle 9 exige JDK ≥ 17 para o daemon. O bytecode gerado é **Java 17** em todos os módulos. |
| 1.3 | `compileSdk`/`targetSdk` = **36** | Plataforma estável instalada e suportada pelo AGP 9.4. Subir para 37 é troca de uma linha quando o Play exigir. |
| 1.4 | **JUnit 5** em todos os testes de unidade JVM (`:engine`, `:levelcheck`, `:data`, ViewModels do `:app`) via `useJUnitPlatform()` no `build.gradle.kts` raiz | Pedido da spec. Testes instrumentados (Compose UI) ficam em **JUnit 4**, exigido por `createComposeRule`. |
| 1.5 | `MainDispatcherExtension` (JUnit 5) em vez de `@Rule` | Equivalente JUnit 5 para trocar `Dispatchers.Main` nos testes de ViewModel. |
| 1.6 | ~~`:engine` usa `explicitApi()`~~ **Revogada na etapa 2** | O excesso de modificadores `public` atrapalhava a leitura; detalhes internos usam `internal`. |
| 1.7 | Convenção de coordenadas: **x → Leste, y → Sul**; linha 0 = primeira string de `tiles` | Coincide com a leitura natural do JSON (exemplo da seção 6.1: Android em (0,1) virado a Leste). |
| 1.8 | `:levelcheck:verifyLevels` é um `JavaExec` ligado a `check` | `./gradlew build` já o executa (local e CI). Lê `app/src/main/assets/levels/`, escreve `levelcheck/build/levelcheck-report.md`. Na etapa 1 só lista arquivos; solver na etapa 3. |
| 1.9 | Navegação com **rotas tipadas** (`@Serializable`) do Navigation Compose 2.9 | Evita strings de rota; `GameRoute(levelId)` já preparado. |
| 1.10 | Tema **sem Material You (cor dinâmica)** | A identidade (grafite + luz âmbar/ciano) e os contrastes AA precisam ser previsíveis. Claro e escuro seguem o sistema. |
| 1.11 | Configurações (DataStore) já modeladas em `:data` (`AppSettings`) | São usadas pelo `HomeViewModel` para validar a fiação Hilt entre módulos; a tela de Configurações chega na etapa 11. Valores desconhecidos caem no padrão (leitura tolerante). |
| 1.12 | R8/minificação **desligado** até a etapa 12 | Evita regras de keep prematuras enquanto as classes ainda mudam. |
| 1.13 | Backup automático inclui `databases/` e `datastore/` | Seção 12: progresso deve sobreviver a troca de aparelho. Nenhuma permissão declarada. |
| 1.14 | Screenshot tests adiados para a etapa 4 | Só fazem sentido com o tabuleiro em Canvas; a etapa 1 tem apenas o menu. |

## Etapa 2 — Engine (+ Anexo A, carregador de fases, :levelcheck e BrainMetrics)

O **Anexo A ("Regras complementares")** complementa as seções 3, 4, 6 e 9 e prevalece sobre elas em caso de conflito. As regras A.1–A.10 estão implementadas e resumidas em [LEVEL_FORMAT.md](LEVEL_FORMAT.md).

| # | Decisão | Motivo |
|---|---|---|
| 2.1 | **Semântica dos tiles (A.2/A.3).** Só chão `.` é caminhável. Ao ANDAR: trilho, batente, esfera ou receptor → `BLOQUEADO`. Ao SOLTAR: parede → `BLOQUEADO`. | Regra A.2/A.3, que substitui a seção 4. |
| 2.2 | **Novos motivos de falha:** `NADA_PARA_SOLTAR` (SOLTAR de mão vazia) e `NADA_PARA_ACIONAR` (ACIONAR sem alvo). | A spec não definia esses casos; um no-op silencioso esconderia erros do jogador e abriria atalhos no solver. |
| 2.3 | Trilho que termina em **chão comum**: a esfera entra no chão e para. | A regra A.4 não cobria esse caso; esta é a opção mais simples e visível. |
| 2.4 | Esferas consumidas ou caídas **continuam na lista**, com status e posição final. | Índices estáveis para `sphere:N` (Modo Prever) e para os eventos. |
| 2.5 | Num tick em que a ação falha, **a fase de mundo não roda**. O snapshot da falha mostra o mundo inalterado, com `ActionFailed`. | A falha é o fim; o scrubber salta para esse snapshot com o bloco responsável. |
| 2.6 | **Bateria.** Falha só ao tentar o tick `energyBudget + 1`. Terminar com a bateria exatamente em 0 é permitido. O tick da falha é o último executado. | "A bateria acabou antes de terminar" implica que ainda havia ação a executar. |
| 2.7 | **Ordem dos limites:** `MAX_PROGRAM_TICKS` (Timeout) é checado antes da bateria. Laços sem ação → `Timeout(CONTROL_STEPS)`. | Com orçamento ≤ 1.000 a bateria acaba primeiro, o que dá uma mensagem mais útil para laços com ação. |
| 2.8 | **Recursão acima de 32** e **programa maior que memorySlots** → `MEMORIA_ESTOURADA`. | "Estouro de pilha" é estouro de memória. Fora da UI, o engine também protege. |
| 2.9 | **`programCounter` = `BlockPath(function, indices)`**, com `function` 0 = principal e 1..3 = F1..F3. Num SE, os filhos do SENÃO continuam a numeração do ENTÃO. | Caminho simples de inteiros, como a spec pede ([2,0,1]). |
| 2.10 | **Snapshot 0** é o estado inicial. Os snapshots de assentamento têm `settling=true` e `programCounter=null`. | A barra do scrubber cobre início, programa e assentamento. |
| 2.11 | **Hash de estado:** FNV-1a 64 bits sobre uma chave compacta (`StateKey`) só do estado dinâmico. O grid é compartilhado por referência entre todos os snapshots. | O `hashCode` de enum não é estável entre execuções; a chave compacta também serve à BFS e ao memo do solver. |
| 2.12 | **Elementos = `sealed interface WorldPhase` com `step(world)`.** `WorldPhases.ORDER` define a ordem fixa (hoje só `RailPhase`). | Seção 5; no Ato 2 basta acrescentar fases nessa lista. |
| 2.13 | **Sensores provisórios (Ato 3).** `COR_*` lê a esfera carregada ou, se não houver, a da frente. `PILHA_VAZIA` = não carrega nada. `CANO_CHEIO` = falso até o Ato 2. | Definição final na etapa 9. |
| 2.14 | **`levelHash`** = SHA-256 do JSON canônico (ignora espaços), 16 hex. | Lock e invalidação de fantasmas (seção 8). |
| 2.15 | **O lock grava o par DECLARADO (aprovado), não o do solver.** `verifyLevels` exige o lock em dia; `updateLevelsLock` o regrava. | Regra A.10: o solver não ajusta o JSON em silêncio. |
| 2.16 | **Solver B = DFS com branch-and-bound** em vez de IDDFS. O limite inicial é a referência, com memo de dominância (slots, ticks) por estado e cache de blocos REPETIR por estado. As podas são exatas: giros equivalentes, REPETIR inútil, prefixo que falha; sem trilhos, sequências de 3+ giros. | Mesmo resultado ótimo do IDDFS (com `minimalProven`) numa única passada: Ato 1 inteiro em ~3 s. |
| 2.17 | O Solver B ainda **não sintetiza funções nem SE**. Fases que os permitem recebem `minimalProven=false` e um alerta. | Funções na etapa 8, condicionais na etapa 9. |
| 2.18 | **Portão de conceito para `loop`**, quando só sobram ações, usa o resultado da BFS: menor programa linear = menor nº de ticks. Para os outros conceitos, usa o Solver B restrito. Portão inconclusivo (tempo/limite) **falha o build**. | Garantia de que a fase obriga o conceito. |
| 2.19 | **Linter de dicas.** Nomes de comando contam em qualquer caixa, exceto `SE`/`IF` (só MAIÚSCULAS, porque "se" é palavra comum). Números são neutros. "Equivale à referência" = a sequência de comandos citados é igual à da referência (≥ 2 comandos). | Regra A.8, sem falsos positivos em português. |
| 2.20 | Alerta de "múltiplas soluções triviais" (6.2.5) **não implementado**. | O critério de "trivial" é ambíguo; fica para quando houver fases que precisem dele. |
| 2.21 | Fases ficam em `assets/levels/chN/`, capítulos em `assets/chapters/`, lock em `assets/levels.lock.json`. | Organização por capítulo, como o anexo pede. |

### Par calculado pelo solver × esperado (Anexo D.3)

| Fase | Slots esp./solver | Ticks esp./solver | Ticks mín. (BFS) | minimalProven | Portão |
|---|---|---|---|---|---|
| a1-01 | 6 / 6 | 6 / 6 | 6 | sim | — |
| a1-02 | 6 / 6 | 6 / 6 | 6 | sim | — |
| a1-03 | 9 / 9 | 9 / 9 | 9 | sim | — |
| a1-04 | 4 / 4 | 11 / 11 | 11 | sim | loop ✓ (sem laço: 11 > 8) |
| a1-05 | 7 / 7 | 14 / 14 | 14 | sim | loop ✓ (14 > 10) |
| a1-06 | 9 / 9 | 24 / 24 | 18 | sim | loop ✓ (18 > 12) |
| a1-07 | 3 / 3 | 3 / 3 | 3 | sim | — |
| a1-08 | 10 / 10 | 14 / 14 | 14 | sim | loop ✓ (14 > 12) |

Nenhuma divergência. Na a1-06, a regra A.7 aparece claramente: o mínimo global de ticks é 18, mas o par de ticks é 24, porque esse é o número de ticks do programa de 9 slots.

### BrainMetrics — tabela de exemplos (testada em `BrainMetricsTest`)

Luz = round(100 × (0,5 + 0,3·S + 0,2·T)), com S = min(1, parSlots/slots) e T = min(1, parTicks/ticks). O cálculo usa aritmética inteira exata e arredonda .5 para cima.

| parSlots/parTicks | slots/ticks usados | S | T | Luz | ⭐ |
|---|---|---|---|---|---|
| 6/6 | 6/6 | 1 | 1 | 100 | 3 |
| 6/6 | 8/6 | 0,75 | 1 | 93 (92,5) | 1 |
| 6/6 | 6/9 | 1 | 0,667 | 93 | 2 |
| 9/24 | 12/18 (a1-06, 3 laços) | 0,75 | 1 | 93 | 1 |
| 9/24 | 18/18 (a1-06, sem laço) | 0,5 | 1 | 85 | 1 |
| 9/24 | 9/24 (a1-06, aninhado) | 1 | 1 | 100 | 3 |
| 10/14 | 20/28 | 0,5 | 0,5 | 75 | 1 |
| 3/3 | 300/300 | 0,01 | 0,01 | 51 (50,5) | 1 |

- Prever: +10 uma única vez por fase. A Luz máxima é 110 em fases com Prever.
- Brilho do capítulo = Σ melhor Luz / Σ Luz máxima; o módulo evolui com ≥ 0,60.
- No Ato 1 (duas fases com Prever) a soma máxima é 820, então são precisos 492 de Luz.

## Etapa 4 — Tela de jogo, tabuleiro e depurador visual

| # | Decisão | Motivo |
|---|---|---|
| 4.1 | **Editor provisório:** paleta só com comandos de ação, com toque para adicionar no fim e "apagar último". A trilha do programa é **somente leitura**, mas já mostra blocos aninhados (REPETIR). | O editor completo (arrastar, aninhar, funções) é a etapa 5. A trilha já precisa existir aqui para o destaque do bloco em execução e para os breakpoints. |
| 4.2 | Botão **REF** (só em builds `debug`) carrega a `referenceSolution`. | Permite testar fases com laços antes do editor da etapa 5. Não existe no release, para não dar spoiler. |
| 4.3 | **Tempo de reprodução:** um tick a cada 450 ms em 1x (dividido pela velocidade). A interpolação visual dura 250 ms ÷ velocidade. "Reduzir animações" troca o snapshot sem interpolar. | Os 250 ms da spec ficam para o movimento; a pausa curta entre ticks deixa cada passo legível para crianças. |
| 4.4 | **Animação só entre snapshots vizinhos (±1).** Saltos do scrubber trocam na hora. O `progress` é lido só no `DrawScope` (sem recomposição por frame), e o `BoardPainter` reutiliza o mesmo `Path`. | 60 fps sem alocação por frame no desenho. |
| 4.5 | **Vista 3/4 (pseudo-isométrica):** cada parede é um bloco com topo deslocado e face frontal. O desenho segue a ordem do pintor, linha por linha. | Profundidade sem engine 3D nem bitmaps (arte 100% Canvas). |
| 4.6 | **Formas, não só cor:** vazio com hachura; trilho com chevrons; batente listrado; receptor = anel + losango (preenchido com ✓ quando ativo); Android com seta de direção. Marcadores da linha do tempo: pegar = triângulo, receptor = losango, válvula = quadrado, falha = X, objetivo = círculo com ✓, surpresa = anel. | Acessibilidade e modo daltônico (seção 13). |
| 4.7 | **Breakpoint:** pausa ANTES do snapshot produzido pelo bloco marcado. Em um comando dentro de laço, pausa a cada volta; em um contêiner, só ao entrar nele. Ao retomar, não pausa de novo no mesmo ponto. | "Pausa antes de executar esse bloco" (7.2), sem ficar preso. |
| 4.8 | **Bloco destacado** = o `programCounter` do snapshot atual. No fim de uma falha, é o bloco responsável (`Outcome.blockPath`). | 7.2: a falha aponta o bloco. |
| 4.9 | **Diagnóstico** no banner: "Tick N: mensagem amigável". A reprodução termina exatamente no snapshot da falha. | Antecipa o "diagnóstico gratuito" (seção 10); o restante das dicas vem na etapa 9. |
| 4.10 | **Dica:** por enquanto mostra só o nível 1. | Liberação progressiva e fusíveis na etapa 9. |
| 4.11 | `LevelRepository` (assets) fica em `:data`, com cache em memória. `:data` expõe `:engine` como `api`. | As fases são assets versionados, nunca Room (seção 12). |
| 4.12 | "Capítulos" abre uma **lista simples de fases**. | O mapa de capítulos é a etapa 11; a lista permite jogar todas as fases desde já. |
| 4.13 | **Screenshot tests com Roborazzi + Robolectric** (JUnit 4 pelo `junit-vintage-engine`). As referências ficam em `app/src/test/screenshots/`. O `build` só renderiza; o CI roda `compareRoborazziDebug` (diff sem falhar). | A fonte renderizada varia entre Windows (onde se grava) e o runner Linux. Gravar de novo: `gradlew :app:recordRoborazziDebug`. |
| 4.14 | **Tema completo:** `*Container` e `surfaceContainer*` definidos nos dois temas. | Sem eles, o Material 3 usava o roxo padrão em cards, banners e botões tonais. |
| 4.15 | **Layout retrato:** tabuleiro e programa dividem a altura (pesos iguais) e a paleta fica fixa embaixo. Em telas largas (paisagem/tablet ≥ 600 dp), o tabuleiro fica à esquerda e os painéis à direita. | No teste no aparelho (720×1600) a paleta saía da tela. |

## Etapa 5 — Editor de blocos

| # | Decisão | Motivo |
|---|---|---|
| 5.1 | **`EditorTree` com ids estáveis** por bloco (`Node.id`). O `Program` do engine é derivado da árvore. Breakpoints e seleção guardam ids, e `BlockPath` ↔ id são convertidos quando necessário (`pathOf`/`idAt`). | Inserir ou mover blocos muda os índices; com ids, o breakpoint acompanha o bloco em vez de "pular" para outro. |
| 5.2 | **Cursor de inserção** (`InsertPoint`: função, contêiner, ramo, índice). A paleta insere no cursor (padrão: fim da aba atual). Inserir um REPETIR/SE leva o cursor **para dentro** do corpo novo. Tocar num bloco o seleciona e põe o cursor depois dele. Tocar no "+" tracejado põe o cursor no fim daquela lista. | "Toque adiciona no fim (ou no ponto de inserção selecionado)" (7.1); montar um laço vira REPETIR → ANDAR, sem arrastar. |
| 5.3 | **Gestos num único detector:** toque = selecionar; toque longo parado = alternar breakpoint; toque longo + arrastar = mover; soltar na lixeira = remover. | A spec pede toque longo para breakpoint **e** arrastar longo para reordenar. O `clickable` padrão transformava um toque longo em clique, o que o teste no aparelho revelou. |
| 5.4 | **Alvos do arraste:** o menor retângulo sob o dedo. Em cima de um bloco, a metade esquerda insere antes e a direita depois; o "+" de um contêiner insere no fim do corpo; a lixeira substitui a paleta durante o arraste. Um contêiner nunca entra em si mesmo. | Lógica pura em `DragState` (testada sem UI). |
| 5.5 | **Alternativas acessíveis ao arraste:** a barra do bloco selecionado tem mover ◀/▶, −/+ repetições, trocar condição, breakpoint e remover. Cada bloco expõe as mesmas ações como *custom actions* do TalkBack, além de clique (selecionar) e clique longo (breakpoint). | Arrastar não é acessível (seção 13). |
| 5.6 | **"Apagar"** remove o bloco **antes do cursor**, não o último do programa. | Coerente com o cursor; no caso comum (cursor no fim) é igual a "apagar último". |
| 5.7 | **Abas F1–F3** só aparecem se a fase libera a função. Os corpos de função contam nos slots. | Seção 4: "slots incluem corpos de funções". |
| 5.8 | **Limite de memória:** a paleta inteira bloqueia quando `slots == memorySlots`, porque todo item novo custa 1 slot. Repetições ficam entre 2 e 9. | Zona BLOCKED da seção 9. |
| 5.9 | **REPETIR_ATÉ e SE** já podem ser criados e editados no editor (com troca cíclica de condição), mas só aparecem quando a fase os libera (Ato 3). | O seletor de condições definitivo vem na etapa 9. |
| 5.10 | **Paleta em uma linha rolável** e **altura do tabuleiro pela proporção do grid** (até 40% da tela). O aviso "programa alterado" só aparece se uma execução foi invalidada. | Nos screenshots o programa ficava sem espaço no celular. |
| 5.11 | O **botão REF** (debug) continua existindo. | Útil para testar fases; não existe no release. |

## Etapa 6 — Cérebro de Luz, estrelas, vitória e progresso (Room)

| # | Decisão | Motivo |
|---|---|---|
| 6.1 | **Room v1** com `level_progress`, `player_profile` e `achievements`, exatamente como na seção 12. O plugin `androidx.room` exporta o esquema para `data/schemas/` (versionado). | É a base dos testes de migração; as fases continuam fora do Room (são assets). |
| 6.2 | **Teste de migração preparado:** `MigrationTestHelper` cria o banco pelo esquema v1 exportado e valida contra a versão atual com `LogiBotDatabase.MIGRATIONS` (vazia na v1). A cada nova versão, acrescenta-se a `Migration` e uma linha no teste. | Seção 12: "migrações com testes". |
| 6.3 | **Melhor solução** = maior Luz; desempate por menos ticks e depois por menos slots. As estrelas guardadas são o **máximo** já obtido (independem da melhor Luz). A data da primeira conclusão nunca muda. | Seção 8. As estrelas podem vir de outra solução: S=1 e T=0,5 dá Luz 90 com ⭐2, enquanto S=0,75 e T=1 dá Luz 93 com ⭐1. |
| 6.4 | **Fase alterada** (`levelHash` diferente): o próximo resultado substitui recordes, estrelas, bônus do Prever e programa salvo. | Recordes de outra versão da fase não são comparáveis. A re-simulação do fantasma vem na etapa 7. |
| 6.5 | **Progresso gravado assim que a simulação resolve**, antes de a reprodução terminar. A tela de vitória só aparece quando a reprodução chega ao fim. | Pular a animação ou sair da tela não perde a vitória. |
| 6.6 | **Luz usa o par aprovado do JSON** (igual ao `levels.lock.json`). **Brilho do capítulo** = Σ melhor Luz / Σ Luz máxima, com Luz máxima 110 em fases com Prever. **Nível do cérebro** = módulos com Brilho ≥ 0,60. | Seção 9. |
| 6.7 | **HUD** com três medidores ao vivo, cada um com valor numérico e descrição para o TalkBack: Memória (um LED por slot; os do par com borda), Bateria (10 segmentos) e Brilho (um segmento por termo do objetivo). | Seção 9: "nada decorativo", acessível e sem depender só de cor. |
| 6.8 | **Cabeça:** os olhos acendem com o Brilho da execução; a lâmpada (módulo do Ato 1) acende com o Brilho do capítulo. Com Luz máxima os olhos viram ✓ e pulsam; acima do par aparece um triângulo de aviso; o LED de memória acima do par pisca devagar. "Reduzir animações" desliga pulsos e piscadas. | Seção 9; a animação completa de evolução fica para a etapa 12. |
| 6.9 | A **tela de vitória** mostra:<br>• estrelas por forma (preenchida/contorno);<br>• Luz;<br>• "Novo recorde" ou "seu recorde continua";<br>• slots e ticks contra o par, com uma dica do que melhorar;<br>• Brilho do capítulo antes → depois e "módulo evoluiu";<br>• terminais desbloqueados agora;<br>• botões Próxima fase / Melhorar / Fases. | Ensina a eficiência (pilar 3) sem dar a resposta. |
| 6.10 | **Terminais** são avaliados comparando o que estava liberado antes e depois da vitória (`levelCompleted` e `chapterBrilho`). | Cada mensagem aparece uma única vez. |
| 6.11 | **"Próxima fase"** substitui a fase atual na pilha de navegação; "Fases" volta à lista. | Evita uma pilha longa de telas de jogo. |
| 6.12 | A **memória saiu da paleta** (ficou só no HUD) e o "apagar" foi para o início da linha da paleta. | A informação estava duplicada e ocupava altura do programa. |
| 6.13 | O **relógio é injetável** (`Clock`). | Datas determinísticas nos testes. |

## Etapa 7 — Replay fantasma e comparação

| # | Decisão | Motivo |
|---|---|---|
| 7.1 | **O fantasma é re-simulado** a partir do programa salvo (`bestSolutionJson`); snapshots não são guardados. Ele aparece sincronizado pelo índice da linha do tempo atual e fica parado no último estado quando a execução do jogador é mais longa. | Seção 8; o motor é determinístico. |
| 7.2 | Botão do fantasma alterna **desligado → Melhor → Referência**. A Referência só aparece depois de concluir a fase. | Sem spoiler. |
| 7.3 | **Desenho do fantasma:** contorno tracejado, 40% de opacidade e rótulo "Melhor"/"Referência". | Identificável sem depender de cor. |
| 7.4 | **`levelHash` diferente ao abrir a fase:** o programa salvo é re-simulado. Se ainda resolve, o hash é atualizado (`revalidate`); se não resolve, o fantasma e os recordes são descartados (`discardBest`) e aparece um aviso discreto. | Seção 8 ("fase corrigida em atualização"). |
| 7.5 | **Comparar:**<br>• colunas Atual × Melhor (ou Referência, se ainda não há melhor) com slots, ticks e Luz;<br>• diff de blocos por LCS sobre tokens em pré-ordem, com marcas +/− e borda;<br>• dois tabuleiros pequenos num **tick comum**. | Seção 8. |
| 7.6 | **`ProgramShareCode`** = "LB1." + Base64 URL-safe do JSON do programa (com testes), ainda sem UI. | "Deixar o modelo pronto" para exportar o programa. |

## Etapa 8 — Ato 2 "Corrente"

| # | Decisão | Motivo |
|---|---|---|
| 8.1 | **Sinais combinacionais.** Alavanca, receptor ativo, tanque cheio e porta lógica são sinais. Portas e lâmpadas obedecem ao sinal na fase "máquinas" do mesmo tick. | Determinístico e simples; a ordem fixa da seção 3 é respeitada (trilhos → líquido → corrente/lógica → máquinas). |
| 8.2 | **Célula de energia (elemento 5) = receptor ativo** usado como sinal: a esfera entregue "energiza" portas e lâmpadas. | Reaproveita uma mecânica que o jogador já conhece. |
| 8.3 | **Canos** são uma camada sobreposta ao terreno (podem passar sobre paredes). O líquido avança 1 célula por tick com a válvula aberta; fechar a válvula para o avanço sem esvaziar o cano. | Visível sem ocupar tiles caminháveis. |
| 8.4 | **Porta não fecha com o Android ou uma esfera em cima.** | Evita esmagar ou prender; o resultado continua determinístico. |
| 8.5 | **Espelho/laser (elemento 6) ficou fora da v1.** | O MVP pede os 4 primeiros elementos; os Atos 1–3 não precisam de laser. |
| 8.6 | **Solver B com funções = busca limitada** (F1 com até 4 slots, sem chamadas), sempre com `minimalProven = não`. | A síntese completa com funções é cara demais para o build; a referência serve de limite superior. |
| 8.7 | **Portão `function` só na a2-06.** A a2-07 (F1+F2) e a a2-08 são práticas: `teaches` usa rótulos não testados. | Para ser provável, o portão precisa de uma busca exaustiva só com ações + REPETIR, e com 12+ slots ela não termina dentro do tempo. |
| 8.8 | **a2-03:** o solver descobriu que acionar a válvula 3 vezes (abre/fecha/abre) serve de espera. Adotei essa solução como par. | É uma solução legítima e criativa; as dicas falam em "esperar". |

## Etapa 9 — Ato 3 "Memória", dicas, fusíveis e diagnóstico

| # | Decisão | Motivo |
|---|---|---|
| 9.1 | **Goal `deliverAll`:** cada esfera também é um termo do objetivo. | Sem isso, nas fases de triagem bastaria entregar uma esfera de cada cor. |
| 9.2 | **`COR_*` lê a esfera carregada**; sem carregar, lê a da frente. **`PILHA_VAZIA`** = não carrega nada. **`CANO_CHEIO`** = célula com líquido ou tanque cheio à frente. | As definições provisórias de 2.13 passam a ser definitivas. |
| 9.3 | **Fases condicionais (a3-01..04, 07, 08)** liberam só ações + REPETIR + SE/REPETIR_ATÉ, com memória **apertada**. Na a3-01, a memória é igual ao par. | Garante portão provável (busca exaustiva) e cumpre "slots apertados". |
| 9.4 | **a3-01 Esteira:** a 2ª esfera chega tarde e a 3ª logo atrás. | Um laço de espera fixo não consegue ser econômico; o sensor sim. |
| 9.5 | **Solver B com SE/REPETIR_ATÉ = busca limitada:** ramos de 1 ação e corpo de 1–2 ações, só com os sensores relevantes da fase. | Mesmo motivo do 8.6. |
| 9.6 | **Dicas:**<br>• dica 1 livre;<br>• dica 2 após 1 falha ou 45 s na fase;<br>• dica 3 após 2 falhas e 1 fusível, que vale para sempre naquela fase.<br>`hintMaxUsed` só afeta a conquista "Sem Dicas". | Seção 10. |
| 9.7 | **Fusíveis:** máximo 3; regeneram 1 a cada 30 min, com âncora de tempo guardada no perfil; +1 ao tirar ⭐3. | Seção 10, sem monetização. |
| 9.8 | **Diagnóstico gratuito** (`Diagnostics`, no engine): motivo + tick + bloco. Aparece no banner e no diálogo de dica, com um botão que leva ao tick. | Seção 10. |

### Ato 2 e Ato 3 — par calculado pelo solver

| Fase | Slots | Ticks | Ticks mín. (BFS) | minimalProven | Portão |
|---|---|---|---|---|---|
| a2-01 Interruptor | 3 | 5 | 5 | sim | — |
| a2-02 A Porta | 9 | 11 | 11 | sim | — |
| a2-03 Água Encanada | 9 | 13 | 13 | sim | — |
| a2-04 Duas Chaves | 6 | 10 | 8 | sim | — |
| a2-05 Inversor | 6 | 10 | 10 | sim | — |
| a2-06 Rotina | 9 | 14 | 13 | não (funções) | function ✓ (sem: nada cabe em 9) |
| a2-07 Norte e Sul | 15 | 17 | 16 | não | — |
| a2-08 Fábrica Acesa | 11 | 16 | 16 | não | — |
| a3-01 Esteira | 7 | 21 | 21 | não | conditional ✓ (7) |
| a3-02 Triagem | 9 | 24 | 23 | não | conditional ✓ (10) |
| a3-03 Espiral | 7 | 23 | 23 | não | conditional ✓ (9) |
| a3-04 Três Cores | 10 | 25 | 23 | não | conditional ✓ (11) |
| a3-05 Cano Sensível | 11 | 19 | 19 | não | — |
| a3-06 Esteira Colorida | 12 | 16 | 15 | não | — |
| a3-07 Coletor | 8 | 25 | 23 | não | conditional ✓ (10) |
| a3-08 A Mente | 12 | 24 | 22 | não | conditional ✓ (12) |

## Etapa 10 — Modo Prever

| # | Decisão | Motivo |
|---|---|---|
| 10.1 | A pergunta aparece **a cada execução nova** (programa editado e executado) numa fase com `predict.enabled` e com o Prever ligado nas Configurações. "Pular" reproduz sem previsão. | Seção 11. |
| 10.2 | **Ponto de surpresa:**<br>• esfera que passou pelo tile previsto → o snapshot em que saiu dele;<br>• esfera que nunca passou por lá → o snapshot em que chegou ao estado final;<br>• termo previsto apagado que acendeu → o tick em que acendeu;<br>• termo previsto aceso que nunca acendeu → o fim. | A spec não dizia o que é a "trajetória prevista" quando só se prevê o tile final. |
| 10.3 | **Bônus +10:** uma vez por versão da fase. Pode ser ganho antes de resolver e passa a contar quando a fase é concluída (`displayLuz` = melhor Luz + 10). A Luz máxima é 110. | Seção 9/11. |
| 10.4 | **Intuição** = acertos seguidos (perfil). A conquista vem com 3. Errar zera a sequência; pular não muda nada. | Seção 11: sem penalidade por errar. |
| 10.5 | **Fases com Prever:** a1-01 e a1-07 (tile da esfera), a2-04 (lâmpadas AND/OR/NOT) e a3-03 (espiral). | "Fases de ensino selecionadas" (evita fadiga). |
| 10.6 | **Acessível:** além de tocar no tabuleiro, há uma lista de tiles "linha r, coluna c" e caixas de seleção para os termos. | Seção 11 (TalkBack). |

## Etapa 11 — Mapa de capítulos, conquistas, configurações, acessibilidade

| # | Decisão | Motivo |
|---|---|---|
| 11.1 | **Desbloqueio sequencial:** a primeira fase e as fases cuja anterior foi concluída. Em builds **debug**, tudo fica aberto. | Simples; o debug facilita testar. |
| 11.2 | **Mapa:** por capítulo, a cabeça (módulo com o Brilho do capítulo), a barra de Brilho, "evoluído" a partir de 60%, nós de fase com estrelas/cadeado e os terminais liberados. | Seções 9 e 13. |
| 11.3 | **10 conquistas** com regras puras (`AchievementRules`), avaliadas depois de cada vitória e de cada previsão. A data do primeiro desbloqueio é mantida (INSERT IGNORE). | Seção 12. |
| 11.4 | **Idioma por app** em qualquer Android (minSdk 26): a escolha é espelhada em SharedPreferences e aplicada no `attachBaseContext`, recriando a Activity. Também há `locales_config` para Android 13+. | O AppCompat não é usado; o `LocaleManager` só existe a partir da API 33. |
| 11.5 | **Modo daltônico:** símbolos de cor maiores e contornos mais grossos. As formas existem sempre. | Seção 13. |
| 11.6 | **"Jogar" na Home** abre a primeira fase não resolvida. | Continuar de onde parou. |

## Etapa 12 — Polimento

| # | Decisão | Motivo |
|---|---|---|
| 12.1 | **Sons:** placeholders originais gerados por script (ondas senoidais curtas, WAV 22 kHz) em `res/raw`, tocados com `SoundPool` (`USAGE_GAME`). Não tocam fora do modo de toque normal (silencioso/vibrar). | Seção 13: respeitar o modo silencioso; assets 100% originais. |
| 12.2 | **Vibração** com `performHapticFeedback` (sem permissão `VIBRATE`): CLICK, CLOCK_TICK, REJECT/CONFIRM a partir da API 30. | Zero permissões. |
| 12.3 | **Efeitos** chegam por `SharedFlow<GameEffect>` do ViewModel e são tocados pela UI conforme as Configurações. | UDF; testável sem áudio. |
| 12.4 | **Evolução do módulo** na vitória: a cabeça pulsa, ou fica estática com "reduzir animações". | Seção 9. |
| 12.5 | **R8 + shrinkResources** no release: o APK caiu de 13,7 MB (debug) para 1,7 MB. `-Plogibot.debugSignRelease=true` assina o release com a chave de debug, só para testar no aparelho. | Etapa 12; o release minificado abriu no SM-A127M sem crash. |
| 12.6 | **Desempenho:** a simulação roda em `Dispatchers.Default`; o desenho lê o progresso só no `DrawScope` e reaproveita `Path`; sem `Thread.sleep`. | Seção 13. |

## Visual 2.0 — Parte 1 (tabuleiro, robô e contador de passos)

Feedback do usuário: grid pouco claro, robô sem identidade, difícil entender a quantidade de passos e visual sem graça.

| # | Decisão | Motivo |
|---|---|---|
| V1.1 | **Tabuleiro "fábrica à noite":** paleta fixa e escura em qualquer tema, com moldura arredondada. Cada casa de piso é um quadrado com vão e borda clara, e as paredes são blocos escuros e discretos. | O caminho (piso) é a parte clara e o grid fica nítido; antes as paredes chamavam mais atenção que o piso. |
| V1.2 | **Robô no estilo do mascote do Android:** verde #3DDC84, cabeça em meia-lua com antenas, corpo, braços e pernas. Os olhos acompanham a direção (de costas, sem olhos), uma seta ciano no chão mostra para onde está virado, e o robô balança ao andar. | Pedido do usuário. A licença do robô (CC BY 3.0, Google) exige atribuição, que fica nas Configurações. Ele não deve virar ícone do app nem logo na loja. |
| V1.3 | **Só a cabeça acende**, quando o objetivo é cumprido (`goal.isSatisfied` no passo atual): ganha halo, verde claro e olhos brancos, e isso vale no tabuleiro e no painel. A transição leva 600 ms, ou é instantânea com "reduzir animações". | Pedido do usuário; recompensa visual clara. |
| V1.4 | **Painel de cima com palavras simples:**<br>• **Comandos** usados/limite, com ⭐ meta;<br>• **Passos**: "≈N" previsto antes de executar, o passo atual durante a reprodução, com ⭐ meta;<br>• **Objetivo**: feito/total.<br>Memória, Bateria e Brilho saíram do jogo; o Brilho do capítulo continua no mapa. | Os três medidores abstratos confundiam. |
| V1.5 | **Vocabulário:** "slots" virou "comandos" e "ticks" virou "passos" em todos os textos (pt e en). Os nomes internos do código e do JSON das fases não mudaram. | Linguagem de jogo, não de engenharia. |
| V1.6 | **Caminho previsto:**<br>• o ViewModel re-simula o programa a cada edição (fora da main) e gera um `PlannedPath`;<br>• o tabuleiro desenha uma linha tracejada pelas casas, com o número do passo nas curvas, nos retornos e na chegada (em todas as casas se o caminho tem até 6);<br>• um ✗ vermelho marca onde o programa falharia.<br>O caminho fica escondido nas fases em que o Modo Prever pergunta. | Entender os passos sem precisar executar; no Prever ele entregaria a resposta. |

## Visual 2.0 — Parte 2 (editor de comandos)

Feedback do usuário: não dava para entender como remover um comando e o editor não era intuitivo.

| # | Decisão | Motivo |
|---|---|---|
| V2.1 | **Lista vertical, um comando por linha, em largura total.** Arrastar decide antes/depois pela metade de cima ou de baixo do bloco. | O `FlowRow` quebrava os blocos de dentro dos laços de forma confusa. |
| V2.2 | **Cor por tipo** (com texto branco; ícone e nome continuam):<br>• andar verde, girar azul;<br>• pegar/soltar laranja, acionar âmbar;<br>• repetir roxo, decisão rosa, função índigo.<br>A paleta usa as mesmas cores. | Ler o programa de relance; a paleta ensina a cor de cada tipo. |
| V2.3 | **X sempre visível em cada bloco** (alvo de 48 dp). Remover mostra "Comando removido · Desfazer" por 6 s, e o Desfazer restaura o programa e os pontos de parada. A barra de seleção e o botão "apagar último" saíram; a lixeira continua no arrastar. | Remover precisa ser óbvio e sem medo de errar. |
| V2.4 | **REPETIR / REPETIR ATÉ / SE em forma de "C":**<br>• cabeçalho, braço lateral colorido com os blocos de dentro e base;<br>• o SE tem um braço do meio "SENÃO";<br>• no fim de cada lista, "+ Dentro" / "+ Adicionar aqui". | Fica claro o que está dentro do laço. |
| V2.5 | **Ajuste no próprio bloco:** "− 4× +" no REPETIR; a condição aparece em palavras ("esfera à frente") e troca com um toque. | Sem menus escondidos. |
| V2.6 | **Paleta em várias linhas:** todos os comandos ficam visíveis, sem rolagem horizontal. | Os comandos do fim da linha ficavam escondidos. |
| V2.7 | **Linha do tempo só depois de executar.** | Antes de executar ela estava vazia e tirava espaço do programa. |

## Visual 2.0 — Parte 3 (mais fases)

Feedback do usuário: "precisamos de mais desafios, mais puzzle". O jogo passou de 24 para **54 fases** (20 + 20 + 14).

| # | Decisão | Motivo |
|---|---|---|
| V3.1 | **Fases novas intercaladas pelo campo `order`.** Os ids das fases antigas não mudam (o progresso salvo continua valendo); só o `order` foi renumerado. Os ids novos seguem a numeração (a1-09…a1-20, a2-09…a2-20, a3-09…a3-14). | Curva de dificuldade mais suave sem perder progresso. |
| V3.2 | **Ato 1, novas ideias:**<br>• meia-volta;<br>• duas entregas;<br>• caminho à beira do vazio;<br>• quadrado com laço dentro de laço;<br>• pente;<br>• degraus largos;<br>• esteira dupla;<br>• pegar a esfera no trilho na hora certa;<br>• "estacionar" uma esfera para liberar a outra;<br>• cata-vento;<br>• linha de montagem com batente. | Variedade de raciocínio, não só mais do mesmo. |
| V3.3 | **Ato 2, novas ideias:**<br>• duas lâmpadas;<br>• porta dupla com laço;<br>• dois tanques com AND;<br>• OR (escolher a alavanca do caminho);<br>• abrir a válvula cedo;<br>• lógica com alavancas já ligadas (Modo Prever);<br>• fechar a válvula antes que a porta feche (NOT);<br>• receptor como célula de energia;<br>• três válvulas;<br>• ou-exclusivo;<br>• duas fases de função com espaçamento irregular. | Usar cada elemento de mais de um jeito. |
| V3.4 | **Ato 3 ganhou 6 fases, não 12:**<br>• trilho em serpentina com REPETIR ATÉ;<br>• triagem curta;<br>• dois trilhos;<br>• espiral à esquerda;<br>• coletor invertido;<br>• PILHA_VAZIA para alternar pegar e entregar.<br>As cinco primeiras passam pelo portão `conditional` (a condição tem de economizar comandos de verdade). "Mãos Ocupadas" é só rótulo `sensor`: dá para resolver também com um ciclo fixo de giros. | Fases condicionais boas são as mais difíceis de desenhar; preferi menos e provadas a mais e fracas. |
| V3.5 | **Orçamento do solver:** as fases com laço ficaram com meta ≤ 12 comandos. Três desenhos que estouravam o tempo do Solver B foram trocados ou encolhidos, e nenhuma fase nova passa de ~13 s. | Manter o `build` rápido e o par provado. |
| V3.6 | **Pares do solver adotados** quando ele achou soluções melhores que a de referência: a1-12, a1-15, a1-17, a2-09 e a2-14. | Regra A.10. |
| V3.7 | **`-Plevelcheck.assetsDir=<pasta>`** verifica só as fases de outra pasta. As listas de ids dos testes passaram a ser lidas da pasta de assets. | Iterar no desenho de fases sem rodar as 54; fases novas entram nos testes sozinhas. |
