---
name: libresprite-architecture
description: Como o LibreSprite (fork GPL do Aseprite) é montado, descrito por comportamento e conceitos, para servir de referência ao 45spriteeditor. Use ao projetar ou implementar no editor o modelo de documento (sprite, layer, cel, frame, tag, seleção), as ferramentas de desenho (ink, controller, point shape, intertwine, trace policy), desfazer/refazer, a renderização do canvas (onion skin, preview do traço, zoom) ou os estados do editor.
---

# Arquitetura do LibreSprite

Referência de **comportamento**. O 45spriteeditor implementa estes conceitos com código próprio em Kotlin. Quando precisar de um detalhe que esta skill não cobre, estude o comportamento no LibreSprite (https://github.com/LibreSprite/LibreSprite) e descreva-o aqui com palavras antes de implementar. Esta skill e o repositório contêm só descrições e o código escrito no projeto. Os pontos onde o 45spriteeditor diverge estão marcados com **No 45spriteeditor**.

## Mapa do sistema

Camadas, de baixo para cima. Cada uma só conhece as de baixo.

| Camada | Papel |
| --- | --- |
| `base`, `gfx` | utilitários, geometria (ponto, retângulo, região), cores |
| `doc` | modelo do documento, independente de interface |
| `undo` | histórico de desfazer genérico |
| `render` | composição das layers numa imagem final (fundo xadrez, onion skin, zoom) |
| `filters` | efeitos de imagem (substituir cor, convolução, matiz/saturação) |
| `she` | plataforma: janela, eventos, superfícies (SDL2/SDL3) |
| `ui` | toolkit de widgets próprio, guiado por mensagens |
| `app` | aplicação: comandos, ferramentas, editor, formatos de arquivo, scripts |

**No 45spriteeditor**: `doc`, `undo`, `render` e as ferramentas ficam no `:core` (Kotlin puro, testável sem Android). `she` e `ui` são substituídos por Android + Compose + OpenGL ES no `:app`.

## Modelo do documento

- **Sprite**: largura e altura fixas para todos os frames, formato de pixel (RGB, tons de cinza ou indexado), cor transparente (no modo indexado), paleta(s), lista de frames com duração em ms cada, árvore de layers e lista de tags.
- **Layer**: nó de uma árvore. Pode ser de imagem ou pasta. Tem nome e flags: visível, editável, movimento travado, fundo (opaca, sempre embaixo, sem reordenar) e contínua (ao copiar, prefere criar cels vinculados). Layers de imagem têm modo de mistura e opacidade.
- **Cel**: o conteúdo de uma layer num frame. Guarda posição (offset dentro do sprite), opacidade e uma imagem que pode ser **menor que o sprite**: só a área usada. Um frame sem cel naquela layer é vazio.
- **Cels vinculados (linked cels)**: vários cels apontam para os mesmos dados (imagem + posição). Editar um altera todos. "Desvincular" cria uma cópia própria.
- **Frame tag**: nome, cor, intervalo de frames e direção de animação (para frente, para trás, pingue-pongue). É como o LibreSprite marca animações dentro de um sprite.
- **Máscara (seleção)**: bitmap de 1 bit com origem própria. Ferramentas de desenho respeitam a máscara quando ela existe.
- **Paleta**: lista de cores. Pode mudar ao longo dos frames.

**No 45spriteeditor**: o documento é um `Thing` com `FrameGroup`s nomeados, no lugar das tags. A grade de patterns (direção, addon, montaria) e as layers de desenho e máscara vêm do cliente Tibia (skills `objectbuilder-obd` e `tibia-spritesheets`). Cels vinculados viram o vínculo das direções derivadas: Leste e Oeste apontam para Sul e Norte transpostos até serem desvinculados.

## Ferramentas de desenho

Toda ferramenta é a **composição de cinco peças**, escolhidas por configuração. Os botões esquerdo e direito podem usar peças diferentes.

| Peça | Responde | Opções |
| --- | --- | --- |
| **Controller** | como a entrada vira pontos | mão livre, um ponto, dois pontos (arrastar), quatro pontos (curva), ponto a ponto (polígono) |
| **Intertwine** | o que liga os pontos | linhas, retângulos, elipses, bézier, ou nada |
| **Point shape** | o que é desenhado em cada ponto | pixel, pincel, flood fill, spray |
| **Ink** | o que acontece com os pixels | pintar, apagar, trocar cor, selecionar, pegar cor, mover, rolar, sombrear, borrar, embaralhar |
| **Trace policy** | como os passos se acumulam | acumular (o traço soma), último (cada movimento redesenha a forma do zero, como linha e retângulo), sobrepor (lê o próprio resultado, como spray) |

Exemplos:

| Ferramenta | Controller | Point shape | Intertwine | Ink | Trace |
| --- | --- | --- | --- | --- | --- |
| lápis | mão livre | pincel | linhas | pintar | acumular |
| borracha | mão livre | pincel | linhas | apagar (direito: trocar a cor da frente pela de fundo) | acumular |
| balde | um ponto | flood fill | — | pintar | acumular |
| conta-gotas | mão livre | pixel | — | pegar cor da frente (direito: de fundo) | — |
| linha | dois pontos | pincel | linhas | pintar | último |
| retângulo | dois pontos | pincel | retângulos | pintar | último |
| seleção retangular | dois pontos | pixel | retângulos | selecionar | último |
| varinha mágica | um ponto | flood fill | — | selecionar | acumular |
| mover | mão livre | — | — | mover | — |

**Ciclo de um traço** (tool loop):

1. Ao tocar, o editor cria um contexto com tudo que o traço precisa: ferramenta, pincel, layer, frame, cores primária e secundária (a ordem depende do botão), opacidade, tolerância, se o flood fill é contíguo, máscara e zoom.
2. Esse contexto mantém duas imagens: a **origem** (o cel como estava, só leitura) e o **destino** (onde o ink escreve). Só a região que o traço toca é copiada da origem para o destino (validação preguiçosa por região).
3. Cada movimento: controller → pontos; intertwine → pixels entre os pontos; point shape → linhas horizontais de cada ponto; ink → escreve essas linhas no destino. A união das áreas tocadas forma a **região suja**, e só ela é redesenhada.
4. Com a política "último", o destino é restaurado antes de cada passo, e a forma é desenhada de novo.
5. Ao soltar, a diferença entre origem e destino vira **um único passo de desfazer**. Apertar o outro botão durante o traço cancela tudo.

Detalhes de comportamento que valem copiar:

- **Pixel perfect** no mão livre: remove os cantos em "L" do traço, para linhas de 1 px limpas.
- **Shift** liga o último ponto ao novo com uma linha. Com o ângulo travado, a linha encaixa nos ângulos de pixel art: 0°, 2:1 (≈26,6°), 45°, 1:2 (≈63,4°) e 90°, escolhidos por faixas de 18°. Em retângulos e elipses, a trava força proporção quadrada.
- **Simetria** horizontal e/ou vertical em torno de um eixo móvel.
- A pressão da caneta chega ao controller e pode alterar o tamanho do pincel.

## Desfazer e refazer

- Toda mudança no documento é um **comando** atômico, com executar, desfazer e refazer, e informa quanta memória usa. Existem comandos pequenos e específicos (adicionar cel, adicionar frame, mudar nome de layer, aplicar patch numa região de imagem, mudar a seleção...).
- Uma **transação** agrupa comandos numa operação com nome ("Lápis", "Girar"). Ela só entra no histórico se for confirmada. Uma falha no meio desfaz o que já foi feito.
- Os comandos guardam **identificadores** dos objetos, nunca referências diretas. Assim, refazer recria o objeto com o mesmo id.
- O histórico é uma **árvore**: desfazer e depois fazer algo novo cria um ramo, sem apagar o antigo. A interface só expõe a linha principal.
- Um traço de pincel salva só o **patch** da região alterada (antes e depois), não a imagem inteira.

**No 45spriteeditor**: a mesma ideia, com histórico linear (sem árvore) no MVP e limite de memória configurável.

## Renderização do canvas

- As layers visíveis são compostas de baixo para cima, cada uma com o seu modo de mistura e opacidade. O cel ainda é multiplicado pela própria opacidade.
- O fundo transparente aparece como um **xadrez** de duas cores, com tamanho de quadrado configurável.
- **Onion skin**: desenha frames anteriores e posteriores com opacidade decrescente, opcionalmente tingidos de vermelho (anteriores) e azul (posteriores), e opcionalmente só dentro da tag atual.
- **Preview do traço**: durante o tool loop, a imagem de destino toma o lugar do cel na composição, então o usuário vê o traço antes de ele virar um comando.
- **Extra cel**: camada temporária por cima, para o preview do pincel sob o cursor e para pixels sendo movidos.
- **Zoom** em escalas fixas, com amostragem por vizinho mais próximo. Só a região suja é recomposta e reenviada para a tela.

**No 45spriteeditor**: a composição é feita na CPU por tile (sprites são pequenos), e a imagem resultante vai para uma textura OpenGL com atualização só do retângulo sujo. Escala, grade e xadrez são feitos no shader. O preview do traço usa a renderização em front buffer.

O LibreSprite rasteriza a interface inteira na CPU, e a GPU só faz o envio final. Esse é o gargalo dele em telas grandes de tablet. No 45spriteeditor a interface é Compose (GPU), e a CPU fica só com os pixels do sprite.

## Estados do editor

O editor é uma **máquina de estados**. Cada estado recebe os eventos de entrada e decide o próximo estado:

| Estado | Quando |
| --- | --- |
| standby | padrão: decide o que um toque inicia, conforme a ferramenta e o que está sob o ponteiro (alça de seleção, pixels selecionados, canvas) |
| drawing | durante um tool loop |
| scrolling / zooming | pan e zoom (barra de espaço, botão do meio, ferramentas de mão e zoom) |
| moving pixels | pixels selecionados flutuando, com alças de escala e rotação. Confirma ao trocar de ferramenta ou clicar fora |
| moving cel | arrastar o cel inteiro |
| select box | arrastar um retângulo para escolher uma área (por exemplo, a grade) |
| play | animação tocando |

Estados **temporários**, como o pan com espaço, voltam ao anterior ao terminar. Os estados ficam numa pilha.

**No 45spriteeditor**: o toque mapeia para os mesmos estados. Caneta desenha. Dois dedos fazem pan e zoom e nunca desenham. Toque de dois dedos desfaz, toque de três refaz. Um dedo sozinho desenha só quando não há caneta em uso (rejeição de palma). Esse é o modelo que o LibreSprite usa na versão web.

## Formatos de arquivo

O LibreSprite lê e grava `.ase/.aseprite` (formato nativo, com layers, frames, tags e paleta), PNG, GIF, BMP, JPEG, TGA, PCX, ICO, FLI/FLC, QOI e WebP, além de sequências de imagens numeradas e paletas (`.gpl`, `.pal`, `.act`). Na exportação de spritesheet, os frames vão para uma grade, com dados opcionais em JSON.

**No 45spriteeditor**: projeto próprio (zip com JSON e PNGs), PNG, sheets de outfit nos layouts do `tibia-spritesheets`, `.obd`, e `.gpl` para paletas.
