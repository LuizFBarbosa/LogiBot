# LogiBot

Puzzle de programação visual (sem digitar código): você programa um pequeno Android numa fábrica
abandonada. Cada bloco tem consequência visível: esferas rolam, canos enchem, fios acendem.
Offline, sem anúncios, sem compras, pt-BR e en.

## O que tem na v1

- **54 fases em 3 capítulos**:
  - Faísca (20): sequência, giros, REPETIR (inclusive um dentro do outro), trilhos, vazios;
  - Corrente (20): alavancas, portas, válvulas e canos, AND/OR/NOT/XOR, células de energia, funções;
  - Memória (14): SE/SENÃO, REPETIR_ATÉ, sensores, cores.

  Todas são verificadas por um solver no build.
- **Tabuleiro "fábrica à noite"** com grid nítido, robô no estilo do mascote do Android (a cabeça acende ao cumprir o objetivo) e **caminho previsto** numerado antes de executar.
- **Painel simples:** Comandos, Passos e Objetivo, cada um com a meta ⭐.
- **Editor de blocos**:
  - um comando por linha, colorido por tipo;
  - **X em cada bloco** com Desfazer;
  - REPETIR/SE em forma de "C", com "− 4× +" no próprio bloco;
  - toque na paleta insere na linha de inserção; toque longo e arrastar move;
  - funções F1–F3 e limite de memória;
  - ações de TalkBack em cada bloco.
- **Depurador visual**:
  - linha do tempo com marcadores e breakpoints;
  - inspetor de sensores;
  - diagnóstico da falha com salto para o tick.
- **Cérebro de Luz**:
  - Memória, Bateria e Brilho ao vivo;
  - Luz, estrelas e Brilho do capítulo;
  - módulos da cabeça que evoluem e terminais narrativos.
- **Replay fantasma** (Melhor/Referência) e painel **Comparar** (diff de blocos e tick comum).
- **Modo Prever**: preveja onde a esfera para ou o que acende; acerto vale +10 Luz e há um ponto de surpresa.
- **Dicas em 3 níveis** com fusíveis, **conquistas**, **mapa de capítulos** e **configurações**:
  - som, vibração, velocidade;
  - modo daltônico e reduzir animações;
  - Prever e idioma.

## Módulos

| Módulo | Tipo | Papel |
|---|---|---|
| `:app` | Android app | UI Compose (Material 3), Navigation, ViewModels (Hilt) |
| `:engine` | Kotlin/JVM puro | Simulação determinística por ticks, interpretador, fases, métricas, Prever |
| `:data` | Android library | Room (progresso, perfil, conquistas), DataStore (configurações), fases dos assets |
| `:levelcheck` | Kotlin/JVM | Verificador/solver de fases; roda no `build`/CI, não vai no APK |

## Requisitos

- JDK 21 ou superior para executar o Gradle (o JBR do Android Studio serve).
- Android SDK com a plataforma 36 (`local.properties` com `sdk.dir`, ou `ANDROID_HOME`).

## Comandos

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio1\jbr"   # ajuste o caminho
.\gradlew.bat build                            # compila, lint, todos os testes e :levelcheck:verifyLevels
.\gradlew.bat :app:installDebug                # instala no aparelho/emulador
.\gradlew.bat :app:connectedDebugAndroidTest   # testes de UI (aparelho desbloqueado)
.\gradlew.bat :data:connectedDebugAndroidTest  # testes do Room/migração no aparelho
.\gradlew.bat :levelcheck:verifyLevels         # só as fases -> levelcheck/build/levelcheck-report.md
.\gradlew.bat :levelcheck:updateLevelsLock     # regrava levels.lock.json depois de editar/aprovar fases
.\gradlew.bat :levelcheck:verifyLevels --rerun "-Plevelcheck.assetsDir=C:\pasta\com\levels"   # testa fases novas isoladas
.\gradlew.bat :app:recordRoborazziDebug        # regrava os screenshots de referência
.\gradlew.bat :app:installRelease -Plogibot.debugSignRelease=true   # testar o release minificado (R8)
```

## Documentos

- [LEVEL_FORMAT.md](LEVEL_FORMAT.md): formato JSON das fases, semântica do motor e verificação.
- [DECISIONS.md](DECISIONS.md): decisões tomadas onde a especificação deixava margem (etapas 1–12).
- [PUBLISHING.md](PUBLISHING.md): checklist de publicação na Play Store.
- [PRIVACY.md](PRIVACY.md): política de privacidade (LGPD, Play Families).
