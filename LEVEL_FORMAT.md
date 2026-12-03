# LogiBot — Formato de fase (schema 1)

Fases são assets versionados em `app/src/main/assets/levels/chN/<id>.json` (o nome do arquivo deve ser o `id`).
Capítulos ficam em `app/src/main/assets/chapters/chN.json`. Tudo é verificado por `:levelcheck:verifyLevels`
em todo `./gradlew build`.

## 1. Campos

| Campo | Tipo | Regra |
|---|---|---|
| `schema` | int | Sempre `1`. |
| `id` | string | `[a-z0-9-]+`, igual ao nome do arquivo. |
| `chapter`, `order` | int ≥ 1 | Par (`chapter`,`order`) único. |
| `title` | `{pt, en}` | |
| `teaches` | string[] | Só `loop`, `function` e `conditional` passam pelo **portão de conceito** (A.9). Outros (`sequence`, `turn`, `rail`…) são rótulos pedagógicos. |
| `grid` | `{w, h, tiles[]}` | `h` linhas de `w` caracteres (legenda abaixo). |
| `entities` | objeto[] | Ver seção 3. Nunca dentro de `tiles`. |
| `goal` | `{allActive: [ids]}` | Todos os receptores listados ativos quando o mundo estabilizar (A.6). |
| `allowedCommands` | string[] | `ANDAR GIRAR_ESQ GIRAR_DIR PEGAR SOLTAR ACIONAR REPETIR REPETIR_ATE SE F1 F2 F3` (acentos opcionais: `REPETIR_ATÉ`). |
| `memorySlots` | int | Máximo de blocos do programa (contêineres, chamadas e corpos de funções contam). |
| `parSlots`, `parTicks` | int | Par **esperado**; o solver confere (A.7, A.10). |
| `energyBudget` | int? | Ticks de bateria. Padrão `max(30, 4 × parTicks)`. |
| `predict` | `{enabled, mode?, target?}` | `mode`: `sphereFinalTile` (exige `target: "sphere:N"`) ou `receiversActive`. |
| `referenceSolution` | programa | Ver seção 4. Deve resolver e ter exatamente `parSlots`/`parTicks`. |
| `hints` | `{pt: [3], en: [3]}` | 3 níveis por idioma; passam pelo linter (seção 6). |
| `story` | `{pt, en}` ou `null` | |

Campos desconhecidos são **rejeitados** (pega erros de digitação).

## 2. Terreno (`tiles`) e coordenadas

| Símbolo | Tile | Caminhável pelo Android? |
|---|---|---|
| `.` | chão | sim (se não houver entidade) |
| `#` | parede | não → `PAREDE` |
| `~` | vazio (queda) | não → `VAZIO` |
| `>` `<` `^` `v` | trilho direcional | não → `BLOQUEADO` |
| `B` | batente | não → `BLOQUEADO` |

- x cresce para a direita, y para baixo; a linha 0 é a primeira string de `tiles`.
- Direções: `N` = y−1, `E` = x+1, `S` = y+1, `W` = x−1. GIRAR_DIR: N→E→S→W→N; GIRAR_ESQ é o inverso.
- Fora do grid conta como parede.

## 3. Entidades

| `type` | Campos | Onde pode ficar |
|---|---|---|
| `android` | `x, y, dir` (N/E/S/W) | chão; exatamente 1 na v1 (a lista de robôs já existe para a v2) |
| `sphere` | `x, y, color?` (`none` padrão, `blue/azul`, `red/vermelho`, `green/verde`) | chão ou trilho |
| `receiver` | `x, y, id` (único) | chão |

Duas entidades não podem ocupar o mesmo tile. O índice de uma esfera é a ordem entre as esferas em `entities`
(`sphere:0` é a primeira); é também a ordem de processamento nos trilhos.

### 3.1 Entidades dos Atos 2 e 3

| `type` | Campos | Onde pode ficar | Comportamento |
|---|---|---|---|
| `lever` | `x, y, id, on?` | chão | ACIONAR alterna; é **sinal** (ligada = verdadeiro) |
| `valve` | `x, y, id, open?` | chão | ACIONAR abre/fecha; aberta, o líquido avança no cano |
| `pipe` | `id, valve, path: [[x,y],...]` | sobreposto a qualquer tile (inclusive parede) | o líquido avança 1 célula por tick com a válvula aberta; fechada, para |
| `tank` | `x, y, id, pipe` | chão | **sinal**: cheio quando o cano encheu |
| `gate` | `x, y, id, op: AND/OR/NOT, inputs: [ids]` | chão | **sinal** combinacional; NOT tem 1 entrada, AND/OR 2+ |
| `door` | `x, y, id, input` | chão | aberta (caminhável) enquanto o sinal `input` for verdadeiro; não fecha com algo em cima |
| `lamp` | `x, y, id, input` | chão | acesa enquanto o sinal for verdadeiro; pode ser termo do objetivo |
| `receiver` | `color?` (`red`/`blue`/`green`) | chão | com cor, só aceita esferas daquela cor (outra cor → `COR_ERRADA`); receptor ativo também é **sinal** ("célula de energia") |
| `sphere` | `color?` | chão ou trilho | as cores têm símbolos: vermelho ■, azul ▲, verde ● |

- Alavanca, válvula, tanque, porta lógica, lâmpada, receptor e porta **fechada** bloqueiam o Android (`BLOQUEADO`). Porta aberta é chão.
- Sinais válidos: `lever`, `receiver`, `tank`, `gate`. Entradas inexistentes ou ligações em ciclo são erro.
- Os canos precisam ter células vizinhas em sequência.
- Fase de mundo por tick, em ordem: **trilhos → líquido → corrente/portas lógicas → máquinas** (portas e lâmpadas).
- O estado inicial de portas e lâmpadas já reflete os sinais iniciais.

### 3.2 Objetivo

```json
"goal": {"allActive": ["r1", "k1", "t1"], "deliverAll": true}
```

- `allActive` pode listar receptores (ativos), lâmpadas (acesas) e tanques (cheios).
- Com `deliverAll`, cada esfera também é um termo: precisa terminar consumida num receptor. É o que permite fases de triagem com uma só caixa por cor.

### 3.3 Sensores (SE / REPETIR_ATÉ)

| Sensor | Verdadeiro quando |
|---|---|
| `ESFERA_A_FRENTE` | há esfera no tile à frente |
| `CAMINHO_LIVRE` | ANDAR daria certo |
| `PILHA_VAZIA` | o Android não carrega nada |
| `CANO_CHEIO` | o tile à frente tem célula de cano já com líquido, ou um tanque cheio |
| `COR_AZUL` / `COR_VERMELHO` / `COR_VERDE` | cor da esfera carregada (ou, sem carregar, da esfera à frente) |

`REPETIR_ATÉ` testa o sensor **antes** de cada volta; se já for verdadeiro, o corpo não roda.

## 4. Programas (`referenceSolution`, progresso salvo, fantasmas)

- Comandos simples são strings: `"ANDAR"`, `"F1"`.
- Contêineres são objetos:
  - `{"op":"REPETIR","n":4,"body":[...]}`, com `n` de 2 a 9;
  - `{"op":"REPETIR_ATE","cond":"CAMINHO_LIVRE","body":[...]}`;
  - `{"op":"SE","cond":"ESFERA_A_FRENTE","then":[...],"else":[...]}` (`else` é opcional).
- Um programa é uma lista (só o principal) ou `{"main":[...],"functions":{"F1":[...],"F2":[...]}}`.
- Condições: `ESFERA_A_FRENTE`, `CAMINHO_LIVRE`, `CANO_CHEIO`, `COR_AZUL`, `COR_VERMELHO`, `COR_VERDE`, `PILHA_VAZIA`.

Exemplo: `["PEGAR", {"op":"REPETIR","n":9,"body":["ANDAR"]}, "SOLTAR"]` usa 4 slots (PEGAR, REPETIR, ANDAR, SOLTAR) e 11 ticks.

## 5. Semântica (resumo; regras A.2–A.4)

**Tick.** (a) O Android executa 1 comando de ação. (b) A fase de mundo roda em ordem fixa: trilhos → (Ato 2: líquido, corrente, portas lógicas, máquinas). Blocos de controle custam 0 ticks.

**Falha.** Se a ação falha, a fase de mundo daquele tick não roda e a simulação termina.

**ANDAR.** Só entra em chão `.` sem esfera, receptor ou Android. Os motivos de falha são:
- parede ou fora do grid → `PAREDE`;
- `~` → `VAZIO`;
- trilho, batente ou entidade → `BLOQUEADO`.

**PEGAR.** Pega a esfera no tile à frente (também sobre trilho). Falha com `MAO_CHEIA` se já carrega uma e com `NADA_PARA_PEGAR` se não há esfera.

**SOLTAR.** Depende do tile à frente:
- chão: a esfera fica ali;
- receptor: o receptor fica ativo **para sempre** e a esfera é consumida;
- trilho: a esfera rola já na fase de mundo do mesmo tick.

Falhas:
- `~` → `VAZIO`;
- parede, batente ou tile ocupado → `BLOQUEADO`;
- mão vazia → `NADA_PARA_SOLTAR`.

**Trilhos.** Em cada tick, cada esfera sobre trilho (em ordem de índice) tenta andar 1 tile na direção do trilho. O que acontece depende do próximo tile:

| Próximo tile | A esfera… |
|---|---|
| trilho | move |
| receptor | ativa o receptor e é consumida |
| batente, parede, outra esfera ou Android | permanece e tenta de novo no próximo tick |
| `~` | cai e é destruída |
| chão comum | move e para ali |

**Fim.** Depois do programa, o mundo assenta (até 200 ticks, sem gastar bateria). Só então o objetivo é avaliado.

**Limites.**

| Limite | Resultado |
|---|---|
| mais de 1.000 ticks de programa | `Timeout` |
| mais de 10.000 passos de controle seguidos sem ação | `Timeout` |
| passar de `energyBudget` | `BATERIA_ESGOTADA` (terminar com a bateria exatamente em 0 é permitido) |
| programa maior que `memorySlots` | `MEMORIA_ESTOURADA` |
| recursão com profundidade acima de 32 | `MEMORIA_ESTOURADA` |

## 6. Verificação (`:levelcheck`)

Para cada fase:

1. **Referência.** Resolve com exatamente `parSlots`/`parTicks`. Também é executada 100 vezes para conferir determinismo (mesmo hash final).
2. **Solver A (BFS).** Busca só com comandos de ação, até 2 milhões de estados. Prova que a fase tem solução e dá o menor número de ticks.
3. **Solver B (síntese).** Enumera programas com `REPETIR` (aninhável). O par é o programa de **menos slots**; o desempate é por menos ticks (A.7). A coluna `minimalProven` indica se a busca terminou dentro do tempo.
4. **Portão de conceito.** Com o conceito ensinado proibido, não pode existir solução que caiba em `memorySlots`.
   Com funções ou condicionais na fase, o Solver B faz uma **busca limitada**: F1 com até 4 slots, sem chamadas; SE com ramos de 1 ação; REPETIR_ATÉ com corpo de 1–2 ações. Ela usa a referência como limite, então `minimalProven` = não e o par é o melhor entre a referência e o que a busca achou.
   O portão de conceito só prova algo quando o que sobra sem o conceito é **ações + REPETIR** (busca exaustiva). Por isso, as fases que exigem `function` ou `conditional` não liberam o outro conceito.
5. **Alertas.**
   - `memorySlots > 2 × parSlots`;
   - fase resolvível com 0 comandos;
   - par menor que o declarado (A.10).
6. **Linter de dicas.** Exige 3 dicas por idioma.
   - No máximo 3 nomes de comando seguidos.
   - `?`, `{`, `}` e palavras comuns quebram a sequência; números e pontuação são neutros.
   - `SE`/`IF` só contam em MAIÚSCULAS.
   - Nenhuma dica pode citar exatamente a sequência de comandos da `referenceSolution`.

**O build falha quando:**
- o JSON é inválido;
- a fase não tem solução;
- a referência não atinge o par declarado;
- o par declarado é menor que o possível;
- o portão de conceito é violado ou fica inconclusivo;
- o linter reprova uma dica;
- `levels.lock.json` está desatualizado.

Se o solver achar um par **menor** que o declarado, o build **não** falha: o relatório mostra o programa e o JSON só muda depois de aprovado (A.10).

Saídas:
- `levelcheck/build/levelcheck-report.md`: a tabela por fase;
- `app/src/main/assets/levels.lock.json`: `id`, `hash` (SHA-256 do JSON canônico, 16 hex), `parSlots` e `parTicks` aprovados.

Comandos:

```powershell
.\gradlew.bat :levelcheck:verifyLevels       # confere (roda também no build)
.\gradlew.bat :levelcheck:updateLevelsLock   # regrava o lock depois de editar/aprovar fases
.\gradlew.bat :levelcheck:verifyLevels -Plevelcheck.timeoutSec=120
.\gradlew.bat :levelcheck:verifyLevels --rerun "-Plevelcheck.assetsDir=<pasta>"   # só as fases de <pasta>/levels (o lock dessa pasta não precisa existir)
```

## 7. Capítulos (`chapters/chN.json`)

```json
{
  "chapter": 1, "title": {"pt": "Faísca", "en": "Spark"}, "brainModule": "bulb",
  "terminals": [
    {"id": "t1-1", "unlock": {"type": "levelCompleted", "levelId": "a1-02"}, "text": {"pt": "…", "en": "…"}},
    {"id": "t1-3", "unlock": {"type": "chapterBrilho", "min": 0.60}, "text": {"pt": "…", "en": "…"}}
  ]
}
```

- `brainModule` aceita `bulb`, `eyes`, `antenna`, `memory` ou `empathy`.
- `chapterBrilho` usa o próprio capítulo, a menos que você informe `"chapter"`.
- Um `levelCompleted` que aponta para uma fase inexistente faz o build falhar.
