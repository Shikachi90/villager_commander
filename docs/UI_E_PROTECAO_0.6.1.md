# Atualização 0.6.1 — seleção, árvores e interface

A versão 0.6.0 foi entregue com as seis plantas NBT. Esta revisão recebe 0.6.1 para identificar os novos pacotes de rede e o novo JAR sem colisão de nomes.

## Proteção da madeira

- `VillageData.findTree` só reserva uma raiz se `TreeClassifier.isTree` confirmar solo natural, coluna vertical de 3 a 11 troncos da mesma espécie e pelo menos cinco folhas perto da copa. Troncos encostados a tábuas, baús, cercas, portas e fornalhas são recusados.
- `VillageData.isProtectedWood` abrange toda a projeção tridimensional de obras em andamento ou prontas, com altura da fundação e profundidade da mina. `placedWood` registra troncos colocados por jogadores fora do modo comandante e é persistido em NBT.
- `EntityWorker.harvest` recusa alvos protegidos mesmo depois que a tarefa foi criada. Se a raiz ainda existe, repete a classificação antes de cortar. Uma decisão conservadora pode deixar árvores de copas atípicas intocadas. Blocos colocados antes da versão 0.6.1 não têm proveniência registrada: não há garantia absoluta de distingui-los de árvores antigas com aparência idêntica.

## Alcance e seleção

- `CommanderRaycast.trace` percorre até 64 blocos da câmera, testa a colisão com trabalhadores e respeita o bloco mais próximo. Esse resultado substitui o `objectMouseOver` curto do jogo apenas no modo comandante.
- `CommandSessions` verifica a distância novamente no servidor; seleção pelo mundo também requer linha de visão. A interface de gestão permite selecionar os trabalhadores recebidos no snapshot até 96 blocos para localizar e gerenciar quem está atrás de uma construção.
- `SELECT` limpa o grupo e seleciona/foca o aldeão clicado. `SELECT_ADD` alterna a presença do aldeão no grupo. `SELECT_MENU` e `SELECT_ADD_MENU` têm a mesma semântica nas linhas da GUI. Os quatro valores foram **anexados ao fim** do enum para conservar os ordinais anteriores. Cliente e servidor precisam estar na mesma versão.

## Prévia e HUD

- `CommanderRaycast.panorama` projeta uma âncora no terreno entre 6 e 48 blocos à frente; a distância inicial é 14. O clique envia exatamente a âncora calculada no cliente; o servidor ainda valida alcance, área e blocos livres. A roda do mouse não muda mais o item selecionado enquanto a ferramenta de obra está ativa.
- `ClientVisuals` mantém a prévia NBT, o contorno da área e os contornos de seleção. As tarefas do fantasma só são recriadas quando âncora, planta ou rotação mudam. A barra superior usa ícones de itens vanilla e barras compactas. Alertas são marcadores de cor acima de entidades próximas: vermelho para caminho bloqueado, laranja para fome crítica, amarelo para ausência de ferramenta.
- `GuiVillagePanel` (`GuiScreen`, não pausa o jogo) contém abas Trabalhadores e Recursos, lista rolável, seleção individual e em grupo, tooltips e animação curta de entrada/saída. `GuiWorkerInspector` conserva a troca de profissão por `R`.
- `VillageSnapshotPacket` acrescenta estoque de comida e madeira por depósito/celeiros e produção **acumulada** da mina. `VillageData` persiste contadores de pedra e minérios extraídos. Estoque de minérios continua nos baús, sem rastreamento de origem após a entrega.

## Teste manual sugerido

1. Instale somente o JAR 0.6.1 no cliente e servidor. Abra um mundo da 0.6.0. Crie um celeiro e uma cabana de lenhador dentro de uma área de floresta, com árvores naturais próximas; nenhum bloco de madeira das obras deve ser cortado.
2. Teste uma coluna de toras artificiais sobre terra e uma árvore natural com folhas. Fora do modo comandante, coloque outro tronco manualmente e salve/reabra o mundo. Apenas a árvore deve ser reservada para corte.
3. A 20–50 blocos de um trabalhador, selecione por clique simples e Alt+clique. Confirme que o servidor nunca aceita um clique por trás de uma parede no raycast mundial.
4. Em `B`, gire com `V`, ajuste a distância com a roda, observe o fantasma e clique. Confira que a obra construída coincide com a prévia nos quatro ângulos.
5. Pressione `J` e `K`, percorra o menu com a roda, passe o mouse nos ícones e confirme os contadores de depósito/celeiro e produção acumulada. Verifique as cores de alerta e as transições de abertura/fechamento.
