# Village Commander 0.6.2 — Minecraft Java 1.12.2 / Forge

Mod experimental de gerenciamento de vila. O ZIP contém **o projeto fonte completo** e `release/villagecommander-0.6.2.jar` já compilado. Remova versões antigas da pasta `mods` antes de instalar a nova e faça backup do mundo antes de atualizar. A versão 0.6.2 preserva mundos 0.6 e obras antigas. Use cliente e servidor na mesma versão devido ao novo formato do pacote de snapshot.

## Abrir no IntelliJ IDEA

1. Extraia o ZIP e abra a pasta interna `village_commander` com **File → Open**; importe como projeto Gradle.
2. Configure **JDK 8** em **Project SDK** e **Gradle JVM**. Use o `gradle-wrapper.properties` do projeto. O primeiro sync precisa baixar Forge e Minecraft.
3. No painel Gradle execute `genIntellijRuns`, recarregue o projeto e execute `runClient`. Alternativamente, no terminal com Java 8: `./gradlew genIntellijRuns` e `./gradlew runClient` (Windows: `gradlew.bat`).
4. Para compilar: `./gradlew build`; resultado em `build/libs/villagecommander-0.6.2.jar`. O JAR de `release/` permite testar diretamente na instalação Forge 1.12.2-14.23.5.2860.

## Teste sugerido

1. Crie um mundo normal em planície com grama e árvores, entre no modo comandante (**F8**), crie três trabalhadores (**N**), e crie o baú (**G** + clique no chão). O baú inicial ganha toras, comida e sementes uma vez por mundo.
2. Selecione um trabalhador com clique direito, abra inspeção (**R**) e mude para Lenhador. Selecione pelo menos um Construtor para obras; **B** alterna entre Cabana, Celeiro, Ferraria, Cabana de Lenhador, Campo Agrícola e Mina. **V** gira a planta em 90° e o contorno e blocos fantasmas indicam a orientação. Clique direito para iniciar a obra.
3. Construa Cabana de Lenhador, marque floresta com **H** e dois cliques (até **32×32**). O lenhador corta, replanta a árvore, procura espaços vazios e usa mudas do baú. Com a área preenchida, cuida das mudas.
4. Construa Campo Agrícola e atribua Agricultor no painel. Com estoque de sementes, ele ara, planta, colhe e cuida dos cultivos em crescimento. Plantas cuidadas ganham uma etapa adicional por ação a cada 100 ticks do trabalhador, desde que tenham luz e solo adequados.
5. Para a Mina, escolha terreno plano com espaço **7×5**, preferencialmente acima de Y=7, sem líquidos nem baús na escavação. Ao terminar, abre escadaria e sala subterrânea de 5×5. Atribua Minerador; ele desce, extrai lotes de 4–8 pontos gerados periodicamente e recolhe pedra na espera. Carvão sai como item, ferro/ouro como minério, diamante/esmeralda como gemas. Os itens vão para os baús da vila.
6. Construa Ferraria e atribua Ferreiro: ferro e carvão provenientes da Mina alimentam a produção de ferramentas. **P** ativa Caminhos; clique em grama/terra para abrir trilha, ou em cascalho/pedregulho existente para registrá-lo. Trabalhadores sobre um caminho registrado ganham **25% de velocidade** enquanto estiverem sobre ele.

| Tecla | Ação |
| --- | --- |
| F8 | Entrar/sair do modo comandante |
| N | Criar até três trabalhadores, respeitando moradias |
| G | Criar depósito |
| H | Selecionar dois cantos da floresta (32×32) |
| B | Selecionar ou alternar planta |
| V | Girar planta 90° antes de confirmar |
| P | Pintar/registrar caminhos |
| R | Inspecionar e trocar profissão do trabalhador focado |
| J / K | Abrir trabalhadores / economia e recursos |
| Alt + clique direito | Adicionar/remover trabalhador do grupo; clique simples seleciona só ele |
| Roda do mouse (em construção) | Aproximar/afastar a prévia panorâmica, de 6 a 48 blocos |
| Y | Alternar entrega automática |
| X / C | Limpar seleção / cancelar ferramenta ativa |

## Organização e regras

- `world/StructureBlueprint.java`: lê os arquivos NBT de estrutura, aplica as rotações de 0/90/180/270° e corrige a altura da superfície; `world/BuildingPlan.java`: conserva as construções antigas; `VillageData.java`: instalações, rotação, estoque, floresta, caminhos e relógio de lotes persistidos em NBT.
- `world/MineController.java`: valida e escava a sala, gera recursos só em pontos finitos; `MineConfig.java`: pesos de extração e intervalo em `config/villagecommander-mine.cfg`. Pesos padrão: pedra 48, carvão 30, ferro 16, ouro 4, diamante 1, esmeralda 1; lotes a cada 1200 ticks após a mina ficar vazia.
- `world/GrowthBoost.java`: crescimento extra localizado sem mudar `randomTickSpeed`; `entity/EntityWorker.java`: fome, IA, inventário, ferramentas, trabalho na mina e modificador temporário de velocidade.
- `network/CommandPacket.java`: ações de girar e construir estradas junto ao pacote de atribuição de profissão; `VillageSnapshotPacket.java`: planta, rotação, mina, trabalhos e estoques enviados a cada meio segundo.
- `client/ClientVisuals.java`: blocos fantasmas e HUD; `ClientControls.java`: teclas e clique; `GuiWorkerInspector.java`: profissão.

As seis plantas novas estão em `src/main/resources/assets/villagecommander/structures/`. Terra e grama capturadas no teste são consideradas terreno: a obra não as cobra nem coloca. Baús do celeiro e fornalha da ferraria são colocados automaticamente nas coordenadas gravadas no NBT. Clique no bloco de chão onde deseja o canto da planta; a prévia indica a frente com marcador amarelo. A cabana usa sua camada de tábuas em Y=1 como nível do chão, com fundação um bloco abaixo. **O arquivo enviado da cabana contém apenas parte do piso em tábuas**, portanto a versão reproduz esse piso parcial. O campo 5×5 usa a grama existente, instala água no centro e o agricultor ara 24 posições. Não há reserva de área para níveis futuros até serem fornecidas as dimensões do nível 3.

A Mina **gera recursos de jogo** em pontos conhecidos; não explora os veios naturais do mundo. A escavação ocorre quando a estrutura termina e substitui blocos naturais previamente validados, portanto faça backup do mundo. O bônus de crescimento só ocorre com cuidado ativo e luz adequada. Caminhos exigem superfície acessível. O pathfinding ainda é o do Minecraft 1.12.2: terreno irregular pode impedir a descida; o painel informa quando o caminho fica bloqueado. O projeto compila com Forge 1.12.2. A integração visual e o comportamento dos trabalhadores devem ser conferidos no cliente Minecraft.

## Interface 0.6.2

No modo comandante, a barra superior mostra população, comida, madeira e modo. J abre uma lista rolável de trabalhadores (clique numa linha para focar, Alt+clique para grupo, R para profissão). K mostra estoques separados entre depósito e celeiros e a **produção acumulada** da mina. Passe o mouse sobre ícones e estados para ver os detalhes. Os marcadores sobre os trabalhadores são vermelhos (caminho bloqueado), laranja (fome crítica) e amarelos (sem ferramenta). Os painéis entram e saem com transição curta e não pausam o jogo.

O alcance de comando é 64 blocos para cliques no mundo. Em construções, a origem da prévia fica inicialmente a 14 blocos na direção horizontal da câmera, projetada no terreno; a roda ajusta de 6 a 48 blocos. O mesmo ponto é enviado ao servidor no clique. Se a projeção não encontrar chão natural carregado, o jogo usa o bloco mirado. A prévia vermelha indica superfície inadequada ou fora do alcance.

A proteção do lenhador combina o perímetro das obras planejadas/concluídas, um registro persistente de troncos colocados manualmente e uma detecção conservadora de tronco vertical com copa de folhas. Árvores muito atípicas podem ser ignoradas. Blocos antigos feitos pelo jogador antes desta versão não têm histórico de origem no mundo salvo; a detecção por copa e materiais adjacentes cobre casos comuns, mas nenhum algoritmo pode determinar a origem exata de todo bloco antigo sem esse histórico.

## Correções 0.6.2

- Lenhadores voltam ao serviço depois de replantar: mudas guardadas na mochila deixam de disparar uma entrega infinita. Árvores naturais de carvalho, bétula, pinheiro e acácia incluem galhos e troncos altos; suas toras rendem carvalho, enquanto a muda conserva a espécie original. Estruturas registradas e madeira marcada continuam protegidas.
- Agricultores limpam vegetação baixa ao arar e reservam individualmente cada célula do campo; outro agricultor escolhe uma célula livre.
- Navegação encontra pontos acessíveis até dois blocos acima/abaixo do objetivo, testa desvios com desníveis e mantém o aviso de caminho bloqueado quando necessário.
- Caminhos removem capim alto, plantas duplas, arbustos e neve fina sobre a terra. Um depósito novo prepara um acesso 3×3 no mesmo nível, respeitando bloqueios.
- Construções toleram até um bloco de variação na superfície: trabalhadores preparam o solo e retiram a terra e a vegetação antes de erguer a planta. Subsolo, líquidos, blocos de edifícios e declives maiores continuam bloqueados.
- Construtores buscam até oito componentes por viagem; lenhadores dispõem de nove espaços para pilhas de materiais.

Para testar, crie um mundo comum com uma encosta de um bloco e grama alta; marque uma floresta mista próxima à cabana do lenhador, construa um campo e coloque dois agricultores. Verifique plantio, colheita independente, caminhos sobre grama alta, obra em leve inclinação e recolha das árvores após replantio.
