# Village Commander 0.5.0 — arquitetura e contratos

## Visão geral

Forge 1.12.2, Java 8, servidor como autoridade. O cliente envia **intenção** (`CommandPacket`); `CommandSessions` valida sessão, distância, chunk, espaço e recursos; `VillageData` persiste o mundo em `WorldSavedData`; cada `EntityWorker` persiste sua fila/carga/ferramenta/fome em NBT. O pacote `VillageSnapshotPacket` envia HUD e estado de construção periodicamente. O cliente só desenha a prévia; nunca decide a construção.

| Componente | Contrato |
| --- | --- |
| `BuildingPlan` | Planta local determinística, conversão de coordenadas e lista de tarefas de bloco |
| `CommandSessions` | Validação da ordem, modo `ROAD`, rotação por jogador, colocação de edifícios |
| `VillageData` | Locais completos, orientação, prazo da mina, floresta, estradas e filas NBT |
| `MineController` | Escavação finita validada, escadaria, sala e 4–8 pontos de recursos |
| `MineConfig` | Pesos relativos e intervalo configuráveis em `config/villagecommander-mine.cfg` |
| `EntityWorker` | Máquina de tarefas, fome preemptiva, ferramentas, mineração e bônus de estrada |
| `FarmingPlanner`, `GrowthBoost` | Rega/cuidado ativo de campo e mudas, crescimento extra limitado |
| `ClientControls`, `ClientVisuals` | Teclas, seleção, HUD e blocos fantasmas no mundo |
| `CommandPacket`, `VillageSnapshotPacket` | Mensagens de intenção e sincronização apenas da sessão correspondente |

## Mina

`MINE` ocupa 7×7×5 na superfície. Os construtores posicionam a moldura mantendo aberta a entrada; ao concluir o último bloco, `VillageData.blockPlaced` chama `MineController.open`. A sala escavada ocupa as células locais `x=1..5`, `z=2..5`, `y=-4..-2`; uma escadaria `z=0..4` desce um bloco por degrau. A validação rejeita Y insuficiente, chunks ausentes, cavernas abertas sob a estrutura, líquidos, blocos inquebráveis e entidades de bloco; o volume inteiro acima da estrutura também deve estar livre. A mina é um **Site** persistente da vila, não um TileEntity: não há ticking automático em chunks descarregados.

`VillageData.mineJob` controla a geração somente quando um minerador visita o posto e a sala está carregada. Se não há nós ativos e o relógio chegou ao vencimento, `MineController.populate` escolhe de 4 a 8 posições distintas e sorteia um bloco por posição. Se não há minério e o relógio ainda não venceu, um ponto separado de pedra é recriado para trabalho regular. Alvos em curso são reservados; no carregamento, a fila NBT de cada trabalhador carregado impede atribuir o mesmo alvo novamente. Mineradores descem até `MineController.entry` antes de quebrar um nó. O resultado vai para o inventário do trabalhador e depois para baús; carvão, diamante e esmeralda são itens, ferro e ouro são minério, pedra vira pedregulho.

```java
// MineConfig: pesos relativos; não são porcentagens obrigatórias.
Block[] outputs = { Blocks.STONE, Blocks.COAL_ORE, Blocks.IRON_ORE,
                    Blocks.GOLD_ORE, Blocks.DIAMOND_ORE, Blocks.EMERALD_ORE };
int[] weights = { 48, 30, 16, 4, 1, 1 };
int total = 0;
for (int weight : weights) total += weight;
int draw = random.nextInt(total);
for (int i = 0; i < weights.length; i++) {
    draw -= weights[i];
    if (draw < 0) return outputs[i];
}
```

O intervalo padrão é 1200 ticks (60 segundos), mas a primeira rodada acontece 200 ticks após a obra. Configurações do servidor são as que valem em multiplayer. A produção é renovável por design e não consome veios naturais ao redor; só altera o volume da própria sala ao concluir a obra.

## Silvicultura 32×32

`CommandSessions.harvestArea` e `ClientVisuals.validForest` aceitam diferenças entre cantos de até 31 em X e Z. `VillageData.findTree` mantém prioridade sobre plantar; quando não encontra tronco, `findPlantingSpot` percorre uma grade com espaçamento de 3 blocos e testa solo, ar, luz do céu, chunk carregado e reservas. `EntityWorker` puxa muda compatível de sua carga ou do depósito. O novo trabalho `REFOREST` persiste posição e espécie em `WorkerTask.variant`. Depois que a grade está ocupada, `FOREST_TEND` visita mudas existentes.

O trabalho antigo `REPLANT` continua recolocando uma muda da mesma espécie na raiz cortada. Reservas são liberadas ao completar, ao trocar de profissão e ao morrer. O replantio evita árvores coladas umas às outras; a busca não tenta abrir uma clareira derrubando construções nem plantar sob a copa.

## Crescimento ativo

`FarmingPlanner` prioriza colheita, preparo do solo, plantio e então `FARM_TEND`. A cada 100 ticks do trabalhador que chegou perto do alvo, `GrowthBoost.tend` confere profissão, campo/floresta, solo e luminosidade. Um cultivo recebe exatamente uma etapa com `BlockCrops.grow`; uma muda recebe três tentativas `BlockSapling.updateTick`, preservando as verificações naturais de estágio, luz e espaço. O método não mexe em `randomTickSpeed` nem em todas as plantas do mundo.

```java
if (role == WorkerRole.FARMER && insideField && light >= 9
        && block instanceof BlockCrops && soil == Blocks.FARMLAND) {
    ((BlockCrops) block).grow(world, cropPos, state);
}
```

## Caminhos

`P` muda a sessão para `ROAD`. No clique direito o servidor registra somente grama/terra, `GRASS_PATH`, cascalho ou pedregulho, respeitando chunk, alcance, entidades de bloco e limite de 16.384 posições por vila; grama/terra viram `GRASS_PATH`. As posições são persistidas; um bloco substituído deixa de produzir bônus, mesmo que seu endereço ainda esteja no registro. Um UUID fixo evita acumular modificadores.

```java
BlockPos floor = new BlockPos(Math.floor(posX),
    Math.floor(getEntityBoundingBox().minY) - 1, Math.floor(posZ));
boolean road = onGround && village.isRoad(world, floor);
IAttributeInstance speed = getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED);
AttributeModifier old = speed.getModifier(ROAD_BONUS);
if (road && old == null)
    speed.applyModifier(new AttributeModifier(ROAD_BONUS, "Village road bonus", 0.25D, 1).setSaved(false));
else if (!road && old != null) speed.removeModifier(old);
```

A operação 1 do modificador dá um multiplicador de 1,25 sobre a velocidade base. A verificação roda no servidor a cada tick e não salva o bônus na entidade.

## Rotação e prévia

`R` já é o atalho de inspeção da versão 0.4.0; `V` gira a planta selecionada. `CommandSessions.Session.rotation` é um inteiro de 0 a 3, sincronizado em `VillageSnapshotPacket`. `CommandPacket.Action.ROTATE` atualiza a sessão no servidor; `Action.BLOCK` manda só o chão apontado. O servidor usa a mesma transformação que gerou o preview, valida **a área rotacionada inteira** e só então cria tarefas. Celeiro e Ferraria também recuperam posições de baús/forno por `BuildingPlan.at`, de acordo com a orientação salva em NBT. Versões antigas sem campo de rotação recebem 0.

```java
// x,z locais; origem fixa no canto noroeste da área já rotacionada.
switch (rotation & 3) {
    case 1: return base.add(depth - 1 - z, y, x);
    case 2: return base.add(width - 1 - x, y, depth - 1 - z);
    case 3: return base.add(z, y, width - 1 - x);
    default: return base.add(x, y, z);
}
```

`ClientVisuals` percorre `BuildingPlan.jobs(base, rotation)` e desenha uma caixa preenchida com alfa 0,30 em cada bloco planejado, com cor para materiais e vermelho em local inválido. O contorno marca a área total; a entrada fica destacada. A prévia subterrânea indica a entrada da mina. O render acontece em `RenderWorldLastEvent` com translação pelo `RenderManager.viewerPos*`, blend alfa e restauração de estado OpenGL. O cliente não usa seus testes locais como autorização; validação e escavação são servidoras.

## Compatibilidade, rede e limites

- `WorkerRole.MINER` é adicionado ao fim do enum; NBT guarda nomes. `WorkerTask.Kind` acrescenta `MINE_ORE`, `MINE_STONE`, `REFOREST`, `FOREST_TEND`, `FARM_TEND` ao fim para preservar a semântica dos valores anteriores.
- `VillageData.Site` adiciona `rotation` e `nextMineBatch`; a lista `roads` persiste separadamente. Tarefas, carga e profissão continuam no NBT da entidade.
- `CommandPacket` conserva seu formato de bytes, com novas ações `ROTATE` e `ROAD`. `VillageSnapshotPacket` ganha `rotation` e `mines`: cliente e servidor precisam usar ambos a versão 0.5.0.
- Uma simulação de mineração só roda quando um trabalhador visita uma mina carregada. Sem espaço nos baús ou com fome, o trabalho pausa normalmente. A ferramenta acelera coleta; sem picareta o trabalhador usa metade da cadência.
- Caminhos e árvores não são protegidos contra alterações externas; o servidor confere o bloco atual no momento de trabalhar. Mineradores dependem da navegação terrestre padrão para descer a escada; terrenos alterados depois da obra podem exigir intervenção.
