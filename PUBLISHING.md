# LogiBot — Checklist de publicação (Google Play)

Marque cada item antes de enviar uma versão.

## Build

- [ ] `.\gradlew.bat build` verde: lint, testes JVM, `:levelcheck:verifyLevels` sem erros e com `levels.lock.json` em dia.
- [ ] Testes instrumentados verdes em pelo menos 1 aparelho físico e 1 emulador (API 26 e a mais recente): `:app:connectedDebugAndroidTest` e `:data:connectedDebugAndroidTest`.
- [ ] Screenshots comparados (`:app:compareRoborazziDebug`), com as diferenças revisadas.
- [ ] `versionCode` incrementado e `versionName` atualizado em `app/build.gradle.kts`.
- [ ] Release minificado testado no aparelho: `:app:installRelease -Plogibot.debugSignRelease=true`. Jogue uma fase de cada ato, incluindo uma com Prever.
- [ ] Banco de dados: se o esquema mudou, `LogiBotDatabase.VERSION` incrementado, `Migration` criada, esquema exportado em `data/schemas/` e teste de migração atualizado.

## Assinatura e envio

- [ ] Keystore de upload criado e guardado fora do repositório, com senha num cofre.
- [ ] `signingConfig` de release configurado via `~/.gradle/gradle.properties` ou variáveis de ambiente, nunca commitado.
- [ ] Gerar **App Bundle**: `.\gradlew.bat :app:bundleRelease`.
- [ ] Enviar o `mapping.txt` do R8 (fica em `app/build/outputs/mapping/release/`) junto com o bundle.
- [ ] Play App Signing ativado.

## Página da loja

- [ ] Título, descrição curta e completa em pt-BR e en (sem citar outros jogos).
- [ ] Ícone 512×512 (derivado de `ic_launcher_foreground`), imagem de destaque 1024×500 e screenshots de celular e tablet.
- [ ] Categoria: Jogos › Quebra-cabeça (ou Educativo).
- [ ] Classificação etária (questionário IARC): sem violência, sem interação entre usuários, sem compras.

## Políticas

- [ ] **Segurança dos dados**: "Nenhum dado coletado" e "Nenhum dado compartilhado"; o app funciona offline.
- [ ] **Política de privacidade** publicada num link público (conteúdo de [PRIVACY.md](PRIVACY.md), com o contato preenchido).
- [ ] **Famílias / público-alvo**: faixas 9–12, 13–15, 16–17 e 18+, conforme o público "10+ anos até adultos". Sem SDKs de anúncios nem de análise.
- [ ] Sem permissões perigosas no manifesto mesclado (conferir com `aapt dump permissions` ou no Android Studio › Merged Manifest).
- [ ] `targetSdk` atende ao requisito anual da Play.

## Acessibilidade (verificar manualmente antes de cada versão)

- [ ] TalkBack: menus, blocos (com as ações mover/remover/ponto de parada), linha do tempo ("tick X de Y" e evento anterior/próximo), Prever (lista de tiles) e vitória.
- [ ] Fonte do sistema em 200%: telas sem corte essencial (o painel do programa rola).
- [ ] Modo daltônico e "reduzir animações" conferidos.
- [ ] Contraste AA nos temas claro e escuro.

## Depois do envio

- [ ] Teste interno → teste fechado (crianças e adultos) → produção.
- [ ] Acompanhar o Android vitals (ANR/crash).
