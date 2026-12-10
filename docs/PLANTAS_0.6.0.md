# Plantas autorais 0.6.0

Os seis arquivos `.nbt` enviados estão em `src/main/resources/assets/villagecommander/structures/`. A origem de cada planta é o menor X/Z da captura; o marcador amarelo da prévia mostra o lado frontal em X=0. `V` gira a planta em incrementos de 90 graus. O clique de obra é no **bloco de chão** que ocupará o canto X/Z da planta.

| Planta | Arquivo | Tamanho NBT | Camada alinhada ao chão | Elementos funcionais |
| --- | --- | --- | --- | --- |
| Cabana | `house_lvl_1.nbt` | 5×5×4 | Y=1 (tábuas) | Moradia ao terminar |
| Lenhador | `lumber_lvl_1.nbt` | 5×5×4 | Y=0 | Posto do lenhador |
| Celeiro | `barn_lvl_1.nbt` | 5×5×4 | Y=0 | Baús `(1,1,2)` e `(3,1,2)` |
| Ferraria | `blacksmith_lvl_1.nbt` | 5×5×5 | Y=0 | Fornalha `(3,1,3)` |
| Campo | `farm_lvl_1.nbt` | 5×5×1 | Y=0 | Água central `(2,0,2)` |
| Mina | `mines_lvl_1.nbt` | 7×6×5 | Y=2 | Escadaria e sala rasa abaixo |

A camada de terra e grama capturada no mundo de construção é uma máscara de terreno, e não um bloco a construir. Exige-se superfície plana natural, espaço livre acima e ausência de blocos protegidos ou inventários no local. As tábuas, toras, baús, fornalha e água são tarefas de construção. A orientação dos troncos, baús e fornalha é rotacionada com a estrutura. A mina preserva os dois primeiros degraus autorais ao escavar e mantém o gerador de lotes da 0.5.

O arquivo da cabana só contém 11 tábuas na camada Y=1, além de duas toras. A integração não completa automaticamente as partes sem tábuas: o piso resultante corresponde ao NBT. Caso queira um assoalho integral, inclua os blocos no arquivo e gere uma nova captura com a mesma origem. O campo conserva a grama existente, troca o centro por água e o agricultor prepara os outros 24 canteiros no nível acima.

Mundos 0.5 continuam legíveis: uma instalação salva sem a chave `authored` usa posições e geometria antigas. Não há reserva de espaço para níveis 2/3 neste pacote. Quando essas plantas chegarem, as dimensões máximas poderão ser usadas como reserva desde o nível 1, com migração explícita das obras atuais.
