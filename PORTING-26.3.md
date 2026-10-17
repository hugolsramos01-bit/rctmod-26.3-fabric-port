# Port de desenvolvimento para Minecraft 26.3

Autores originais: HDainester e demais autores indicados nos arquivos originais.
Alterações de port locais feitas com assistência do Codex. A licença original MCOML continua aplicável.

## Escopo

- Port Fabric/Common de RCT Mod 0.19.2 e RCTAPI 0.16.2.
- Minecraft 26.3, Java 25, Fabric Loader 0.19.5, Fabric API 0.162.0+26.3, Architectury 22.0.5.
- Ambiente isolado: `rctmod-26.3-port`, `rctapi-26.3-port` e `cobblemon-26.3-rct-port`.
- Não é uma versão Alpha publicada. NeoForge e integrações opcionais antigas não foram validados.

## Principais alterações

- Registro de itens/blocos com ResourceKey; tickets de chunks e entidades nas APIs atuais.
- Persistência por SavedDataType/Codec, preservando o conteúdo NBT e leitura dos caminhos antigos.
- Interfaces migradas para GuiGraphicsExtractor e eventos atuais de mouse/teclado.
- Renderizadores de treinadores, associação, spawner, balões e seta migrados para extração/submissão.
- Configuração Fabric atualizada para Forge Config API Port v5.
- Mixins RCTAPI adaptados aos contratos atuais do Cobblemon, incluindo forfeit/fuga e resultados miss/fail.
- Receitas, advancements, loot tables e definições de modelos de itens atualizados para os schemas atuais.
- Empacotamento deixa de incorporar dependências transitivas do Common no JAR do mod.

## Preparação do ambiente local

Defina `JAVA_HOME` para um JDK 25 e adicione seu diretório `bin` ao PATH.

1. Execute `scripts/prepare-cobblemon-runtime.ps1`. O script publica o runtime completo do checkout isolado no Maven local com classifier `dev-runtime`.
2. Em `rctapi-26.3-port`, execute `gradlew.bat publishToMavenLocal :fabric:shadowJar`.
3. Neste checkout, execute `gradlew.bat :common:test :fabric:installableDevJar :fabric:runGameTest`.
4. Execute `gradlew.bat :fabric:runClientGameTest` para validar interface e batalha num mundo descartável.

O runtime completo é necessário: o artefato `dev-slim` não contém sozinho os recursos e bibliotecas exigidos pelo jogo. Os arquivos gerados pelo script ficam em `build/` do checkout isolado do Cobblemon.

## Validação e pendências

- Common e Fabric compilaram; cinco testes unitários do RCT Mod e dois da API passaram.
- Dez GameTests de servidor passaram: registros, receitas, loot, NBT do spawner, codecs de progresso, carregamento de treinadores, criação de NPC, tick de NPC/associação e encerramento por desistência numa batalha real.
- Client GameTest passou com cartão de treinador, gráfico de progresso, início de batalha real, escolha de golpe pela GUI e avanço de turno. A captura agora espera a série BDSP sincronizar, a lista popular e mais um tick de interface; a imagem foi inspecionada com limite de nível 15, total 0 e lista visível sem sobreposição.
- Confirmar visualmente renderização, balões e seta; preservar efeitos do original que não sejam capturados por assertions.
- Confirmar persistência após salvar/reabrir, recompensas, progressão/limite de nível, trocas e batalha completa.
- TBCS é acessado por reflexão; compatibilidade instalada não demonstrada. Mods opcionais de desenvolvimento antigos continuam fora do runtime.

Não interpretar compilação ou geração de JAR como validação de gameplay. Resultados de runtime serão registrados abaixo após execução.

## Resultados de 12/10/2026

- `build/rctmod-runtime12.log`: Common/Fabric, cinco testes unitários e sete GameTests de servidor passaram.
- `build/rctmod-server15.log`: nove GameTests passaram, incluindo NPC e associação mantidos vivos por 20 ticks para exercitar a IA.
- `build/rctmod-server25.log`: todos os dez GameTests obrigatórios passaram (`BUILD SUCCESSFUL`). O cenário adicional usa um jogador simulado conectado e um NPC registrado, inicia a batalha por `TrainerMob.startBattleWith`, envia `ForfeitActionResponse` e confirma vitória do NPC/derrota do jogador. Antes da limpeza da fixture, verifica a remoção dos estados RCTAPI, TrainerManager e BattleRegistry, o treinador sem oponente/batalha e a ausência de progresso ou incremento na memória de derrotas do jogador.
- As rodadas `server21` a `server24` não foram aprovadas. A fixture expôs dois problemas de preparação (equipe acima do limite de nível e jogador fora da área carregada) e uma incompatibilidade de relógios: `GameTestServer.waitUntilNextTick()` executa tarefas sem a espera normal, enquanto `WaitDispatch` do Cobblemon usa tempo real. O teste agora espera aproximadamente 50 ms entre verificações, com limite de 240 ticks/15 segundos; não modifica o ritmo nem os callbacks do jogo de produção.
- Carregamento real: 1.559 treinadores, três séries populadas; NPC criado com nome e ID carregados.
- Receitas dos três itens RCT presentes; loot de berries gerou Oran Berry com contagem válida.
- Gson atual não aceita captura de variável `T` por TypeToken. Corrigido com Type explícito e contexto Gson ativo, com testes de regressão.
- Primeiro Client GameTest encontrou atributo `minecraft:tempt_range` ausente durante o tick de NPC. Adicionado aos atributos de TrainerMob/TrainerAssociation; nove testes de servidor e o cliente passaram depois da correção.
- `build/rctmod-client14.log`: cartão abriu, batalha real iniciou, clique em Splash foi aceito, IA usou Earthquake e turno 2 foi confirmado. A tarefa completa falhou no encerramento por watchdog com threads não daemon remanescentes; não contabilizar como Client GameTest aprovado até corrigir esse encerramento.
- Inspeção de screenshot encontrou UV incorreta no cartão: a imagem PNG original é 256×256, mas a migração usava 224×128 como dimensões da textura. Corrigido sem alterar o layout original.
- Em 26.3, `AbstractStringWidget.setMessage` redimensiona o widget para a largura do texto. Os dois helpers de texto agora preservam os limites definidos pelo layout; o Client GameTest confirma isso e a inspeção visual encontrou labels legíveis sem sobreposição.
- `build/rctmod-client18.log`: Client GameTest aprovado (`BUILD SUCCESSFUL`), incluindo gráfico da série BDSP, Splash selecionado pela GUI e avanço ao turno 2. O empate no fim dessa execução é apenas limpeza da fixture; não comprova uma vitória completa.
- `build/rctmod-client20.log`: nova captura populada e o mesmo fluxo real de batalha passaram usando o launcher configurado no próprio build, sem init script. A compilação dos testes já havia sido concluída em `validation19`; foi reaproveitada para esta execução enquanto um agente corrigia uma fixture de servidor independente.
- `installableDevJar` gerou artefato local de desenvolvimento com Common e cinco bibliotecas aninhadas: JGraphT core/ext, JGraphX, jheaps e apfloat. Inspeção confirmou entradas `fabric.mod.json.jars`, arquivos presentes e ausência de classes Minecraft/Cobblemon incorporadas. O arquivo `dev-shadow` sozinho não é o pacote completo com essas bibliotecas.

### Launcher do Client GameTest

JFR (`build/rct-client16-partial.jfr`) identificou pools não daemon do Architectury Transformer 5.2.92 sobrevivendo ao encerramento automático. A tarefa `runClientGameTest` usa diretamente o Fabric Dev Launch Injector; `runClient` e as demais tarefas mantêm seu launcher normal. O experimento com essa configuração encerrou corretamente tanto diante de uma assertion de UI (`client17`) quanto no sucesso (`client18`).

RCT/Cobblemon não usam os marcadores de transformação dinâmica examinados. Na classpath desta configuração, as classes do Architectury Fabric já transformadas precedem as classes da variante comum. Assim, o teste continua exercitando os mixins e código do mod, mas não testa o runtime transformer de desenvolvimento do Architectury. Se forem introduzidos `@ExpectPlatform` ou equivalentes, essa escolha precisa ser revista.

### Artefatos locais

Use `fabric/build/libs/rctmod-fabric-26.3-0.19.2-beta-mc26.3-dev-dev-installable.jar` e o `dev-shadow.jar` completo da RCTAPI. São builds locais de desenvolvimento. Cobblemon 26.3, Fabric API, Architectury Fabric e Forge Config API Port continuam dependências externas; as bibliotecas do gráfico já estão dentro do JAR instalável do RCT Mod.

O JAR padrão pequeno da RCTAPI contém os entrypoints Fabric, mas não as classes comuns da API. Para o teste instalado, use especificamente `rctapi-fabric-26.3-0.16.2-beta-mc26.3-dev-dev-shadow.jar`. A execução com esses JARs numa instalação externa ao Gradle ainda precisa ser validada.

### Próxima sequência de validação

1. Vitória do jogador: conferir progresso, memória de derrotas, limite de nível, advancement e loot/recompensa efetivamente entregues. A derrota por desistência não comprova esse caminho positivo.
2. Salvar e reabrir o mundo/servidor descartável: conferir os dados em uma nova instância de armazenamento, sem reutilizar os objetos em cache.
3. Instalação pelos dois JARs locais e dependências externas: inicialização de cliente/servidor e conexão, seguida dos mesmos fluxos de batalha. Validar visualmente NPC, balões e seta; então ampliar para trocas, formatos de batalha e addons opcionais.

## Continuação da validação — 17/10/2026

### Protocolo de rede do RCT Mod

Removidos `ObjectInputStream`/`ObjectOutputStream` dos três fluxos servidor→cliente. `PlayerState` e o snapshot de `TrainerManager` usam JSON com versão explícita; os downloads usam um envelope binário versionado com tamanhos declarados e limites. Os lotes validam tamanho, contagem, sequência e total antes de combinar. O snapshot também limita séries, treinadores e nós e rejeita grafo cíclico antes de ordená-lo. Os comandos opcionais de vitória do TBCS continuam excluídos do snapshot, como eram excluídos da serialização anterior.

O protocolo é incompatível com clientes RCT Mod anteriores: cliente e servidor precisam usar o mesmo build 26.3. Isto é uma mudança do tráfego de rede, não uma migração dos arquivos salvos do mundo.

### Resultados executados

- `:common:compileJava` e `:fabric:compileJava` passaram.
- `:common:test` passou com os testes de fragmentação/ordem, envelope de download, codecs de dados persistentes, recarga de datapack e utilitários. Um teste continua intencionalmente ignorado.
- `:fabric:compileGametestJava`, `:fabric:build` e `:fabric:runGameTest` passaram; o servidor de GameTest inicializou o pacote 26.3 e executou o fluxo de batalha existente.
- Os dois artefatos do RCT foram instalados manualmente numa pasta nova `build/external-install-26.3`, fora do `runServer` do Gradle. O servidor Fabric 0.19.5/Minecraft 26.3 abriu o mundo descartável, carregou Cobblemon, RCTAPI e RCT Mod, registrou 1.559 treinadores e encerrou com `stop`. Evidência: `build/external-install-26.3/logs/latest.log`. Não houve conexão de um cliente real; portanto, a troca dos novos pacotes em socket cliente-servidor ainda não foi demonstrada.

### Addons e plataforma não validados

- **TBCS:** o JAR disponível em cache é `0.15.0-beta` e seu `fabric.mod.json` exige Minecraft `1.21.1`; não deve ser instalado no 26.3. A inspeção de `javap` confirmou que a classe de comandos contém o método `registerWinCommands` esperado pelo RCT, mas isso só verifica a assinatura daquele binário antigo. A integração com TBCS 26.3 continua pendente de um build 26.3 do próprio TBCS; nenhum teste de runtime foi alegado.
- **NeoForge:** o módulo local continua excluído de `settings.gradle`, `enabled_platforms=fabric` e o `neoforge_version=21.1.219` é da geração 1.21.x. Este checkout do Cobblemon fornece artefato Fabric 26.3, não uma dependência NeoForge 26.3. Logo, compilar só o módulo de RCT contra essas coordenadas não validaria uma instalação jogável. O port NeoForge depende primeiro de Cobblemon 26.3 NeoForge e das versões 26.3 correspondentes de RCTAPI e dependências.

### Branches e dependências GitHub

Os três projetos permanecem em repositórios separados e nenhum passo desta trilha usa `main`. RCTAPI e RCT Mod usam `codex/minecraft-26.3`. No Cobblemon, `codex/minecraft-26.3` foi avançado por fast-forward para `e7aaa66553`, o mesmo commit de `codex/pokemon-model-culling-26.3`; os nomes das branches remotas estão alinhados. Um checkout local antigo do Cobblemon ainda tem alterações não publicadas e ficou três commits atrás da referência remota; preserve-o e integre essas alterações antes de voltar a publicar por aquele checkout. As coordenadas em uso são Cobblemon `1.8.2+26.3`, RCTAPI `0.16.2-beta-mc26.3-dev` e RCT Mod `0.19.2-beta-mc26.3-dev`.

## Cartão, skin de NPC e geometria dos Pokémon — 13/10/2026

### Cartão do treinador

O botão esquerdo nativo de 26.3 vale `InputConstants.MOUSE_BUTTON_LEFT` (1), e o direito vale 3. O literal 1 do port fechava o cartão em todo clique esquerdo. Agora a Screen despacha aos widgets antes de fechar pelo botão direito em área vazia. O gráfico também usa a constante nativa para iniciar/terminar arraste. A lista inicia a rolagem nativa e só seleciona treinador em um clique esquerdo numa linha; clicar/arrastar a barra não reaproveita a seleção anterior. A área da barra decorativa sem rolagem é incluída no hit test.

`build/card-input-baseline02.log` reproduziu a tela fechando ao clicar na barra. O helper `TrainerCardInputGameTestSupport` exercita eventos reais da Screen: clique em controle, roda, arraste/soltura da barra, mudança de tipo, botão direito em área vazia, inventário e ESC. O teste verifica que a barra não seleciona uma linha por engano.

### Skin de Brendan

A textura original estava presente. O render state herdava `AvatarRenderState`, fazendo o dispatcher nativo escolher o renderizador de jogadores na fase de submissão, apesar do registro correto do renderer do NPC. `TrainerRenderState` agora herda `HumanoidRenderState`; `TrainerModel` conserva a malha wide original de jogador, overlays e animação humanoide. O renderer próprio continua resolvendo a textura pelo ID do treinador.

`build/skin-baseline02.log` reproduziu a seleção incorreta do renderer pelo dispatcher. O teste novo extrai o estado pelo dispatcher real e confere o renderer e a textura de dois NPCs, com ID atribuído antes e depois de adicionar a entidade. A captura final mostra ambos com a skin própria, vistos de frente.

### Geometria e evidências

O runtime Cobblemon isolado recebeu a restauração de back-face culling somente no passe base dos Pokémon; detalhes em seu `PORTING-26.3.md`. O teste visual separado (`-PrctClientFocus=visual`) exige culling no pipeline real e captura Solosis, Ponyta de Galar e Braviary em mundo descartável. A Hatterene não foi alterada.

Validação integrada: `:common:test :fabric:installableDevJar :fabric:runGameTest :fabric:runClientGameTest` passou em 2m04s (`build/final-regression01.log`): cinco testes unitários, dez GameTests obrigatórios de servidor, cartão/gráfico, batalha com golpe pela GUI e turno seguinte, sincronização e despacho de skin de Brendan. A rodada visual `build/visual-cull-fixed01.log` passou em 1m04s; as imagens inspecionadas mostram a casca de Solosis translúcida e ausência das listras evidentes de Ponyta nos frames capturados. Isso não prova ausência de flicker intermitente nem todos os modelos de espécies.

Uma nova órbita de oito ângulos por espécie passou em 1m06s (`build/visual-cull-fixed03.log`). Solosis foi elevado para enquadrar o rosto: a captura frontal mostra olhos e boca através da casca. Capturas preservadas em `build/evidence-visual-fixes-2026-10-13/`. O pacote local atualizado inclui os dois JARs regenerados e as mesmas dependências do teste anterior. Não atualiza automaticamente a instalação pessoal ou o servidor; não é uma publicação Alpha.

O teste visual foi ampliado para Braviary em pose `FLY` sincronizada, oito ângulos e oito frames adicionais de animação. Passou em 1m14s (`build/visual-cull-flight-fixed01.log`). Os frames inspecionados mostram asas abertas sem as listras de faces sobrepostas; a câmera próxima recorta partes das asas em alguns ângulos. Trata-se de amostragem visual, não de detecção automática de flicker nem ensaio de todas as GPUs/espécies.

### Limites dos addons opcionais (preservados)

Os 1.559 arquivos de treinadores foram preservados. Sem Mega Showdown instalado, 200 referências a seus itens usam alternativas Cobblemon previstas nos dados originais. Sete usos não têm alternativa: blue_orb (Lorelei 004e), red_orb (Terry 01b6/01b7/01b8), steel_memory (Zeph 05ea), rusted_sword (Bruno 0050/0051). Os treinadores continuam registrados, mas esses slots ficam sem o efeito do item. Não foram substituídos ou removidos silenciosamente. A compatibilidade desse addon com 26.3 continua pendente.

## Vitórias no cartão e fim da rolagem — 14/10/2026

A leitura dos dados salvos do mundo pessoal confirmou uma vitória sobre `bird_keeper_jacob_0135` e uma sobre `ranger_beth_0255`, com série `empty`. Não houve alteração nesses dados. O filtro marcado inclui treinadores ainda não derrotados; desmarcá-lo revela os dois nomes com contagem 1 e total 2. Linhas vermelhas indicam hover, não vitória. Os números da lista são posições ordenadas, não sufixos dos IDs.

`TrainerDataWidget.getContentHeight()` agora inclui o arredondamento para cima e o padding superior/inferior usados no desenho. Antes, a última linha excedia o limite visível em 8 pixels mesmo no fim da rolagem. Linhas parcialmente visíveis durante posições intermediárias continuam sendo comportamento normal.

O novo cenário `card-progress` valida sincronização de duas vitórias, total, nomes revelados, filtro e última linha nas páginas inicial/final. `build/card-progress-baseline.log` reproduziu o corte; `build/card-progress-fixed.log` passou após a correção. `:common:test :fabric:runClientGameTest :fabric:installableDevJar` passou em 1m56s (`build/card-progress-final-suite.log`).

A rodada com Repurposed Structures e MidnightLib também passou em 1m19s (`build/card-progress-structures-combined.log`), conferindo que `village_birch` e `village_bamboo` estão registrados junto ao RCT. Esses dois mods estavam ausentes do perfil instalado e foram adicionados. O log pessoal após reiniciar confirmou o carregamento e `/locate` encontrou ambas as estruturas. Isso não comprova a geração completa, colocação ou integração de Pokécenters.

## Revisão integrada e recompensa por vitória real — 15/10/2026

Acrescentado GameTest que vence uma batalha real por `TrainerMob.startBattleWith` e Showdown. Contra `rival_2_player_chose_gible_0609` (Unbound), quatro ataques derrotaram dois Pokémon com HP naturais 51/54. O teste observou `cobblemon:guard_spec` ×1 no chão, memória 0→1, progresso de série, advancement `rctmod:trainers/defeat_any` e limpeza dos estados ativos. Não chama manualmente a distribuição; só controla a semente do loot em subclasse de teste.

Os 11 GameTests de servidor passaram na rodada `C:/dev/migration-review-2026-10-15/rct-integrated-final04.log`. O teste espera a limpeza normal agendada para SERVER_POST e escolhe um treinador conectado à série: nodes isolados não avançam campanha. Itens continuam seguindo tabelas probabilísticas e são soltos perto do NPC. Não foi necessário alterar a lógica de recompensas de produção. Essa cobertura não prova todas as tabelas, rematches, trocas forçadas ou conexão dedicada. O teste histórico via GUI e os testes sintéticos de cartão têm escopos distintos.

A base usada foi regenerada no Maven local após cinco correções Cobblemon (sherds, pre-evolução, TM, HUD de scanner e packs). Detalhes e evidências em `C:/dev/migration-review-2026-10-15/REVISAO-ANALISE-26.3.md`. Nenhuma atualização do perfil pessoal/servidor ou publicação foi feita nesta revisão.

A validação integrada final `:common:test :fabric:runGameTest :fabric:runClientGameTest :fabric:installableDevJar --no-parallel --console=plain` passou em 2m40s, incluindo os 11 GameTests de servidor e a suíte client padrão de cartão/progresso, gráfico, batalha via GUI e skins. Evidência: `C:/dev/migration-review-2026-10-15/rct-integrated-final04.log`. O JAR instalável foi regenerado localmente; não copiado para perfil pessoal/servidor.
