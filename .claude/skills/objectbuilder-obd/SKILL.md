---
name: objectbuilder-obd
description: Formato .obd do ObjectBuilder (v1, v2, v3) e modelo de thing / frame group do cliente Tibia. Use ao ler, gravar ou testar arquivos .obd, ao mexer no modelo Thing/FrameGroup do :core, ou ao calcular índices de sprite, patterns, layers e frames de items, outfits, efeitos e mísseis.
---

# ObjectBuilder e o formato .obd

Fonte: https://github.com/punkice3407/ObjectBuilder (MIT), arquivo `src/otlib/obd/OBDEncoder.as`. Código portado dele leva o aviso de `NOTICE.md`. Na dúvida sobre um detalhe, o encoder é a fonte da verdade: leia o trecho antes de mudar o codec.

## Modelo

Um **thing** é um objeto do cliente com uma **categoria** e um ou mais **frame groups**.

| Categoria | Valor no .obd |
| --- | --- |
| item | 1 |
| outfit | 2 |
| effect | 3 |
| missile | 4 |

Um **frame group** tem:

- `width`, `height`: tamanho em tiles de 32 px. `exactSize` é o tamanho real em px (só gravado se `width > 1 || height > 1`; senão vale 32).
- `layers`: outfit usa 2 (desenho e máscara).
- `patternX`: direções (outfit: 4, na ordem N, L, S, O). `patternY`: addons (outfit: 3, base + addon 1 + addon 2). `patternZ`: montaria (outfit: 2, a pé e montado). Em items, os patterns servem a outras variações (por exemplo, pilhas e fluidos).
- `frames`, e animação quando `frames > 1`: modo (0 assíncrono, 1 síncrono), `loopCount` (int32 com sinal), `startFrame` (int8 com sinal) e duração mínima/máxima por frame (uint32 ms).
- Tipo do grupo: 0 = idle (DEFAULT), 1 = walking. O cliente não conhece outros tipos e o .obd não guarda nome de grupo. O ObjectBuilder lê os grupos pela posição e ignora o byte de tipo. No 45spriteeditor, grupos com nome próprio (por exemplo, "Attack") têm `clientType = null` e ficam fora do .obd; o app avisa quais grupos ficaram de fora.

**Ordem dos tiles** dentro do grupo (índice linear, o mesmo do cliente 10.98):

```
index = ((((((frame % frames) * patternZ + z) * patternY + y) * patternX + x) * layers + layer) * height + h) * width + w
total = width * height * layers * patternX * patternY * patternZ * frames
```

`h` e `w` contam tiles a partir do canto inferior direito (o tile âncora), como no cliente: o tile (0, 0) é o 32×32 do canto inferior direito da célula.

**No 45spriteeditor**, o modelo guarda a **célula inteira** (por exemplo, 64×64) por `(layer, x, y, z, frame)`, igual ao formato 12+ (ver a skill `assets-editor-aec`). O `ObdCodec` divide a célula em tiles ao gravar e junta os tiles ao ler. `exactSize` é gravado como o maior lado da célula.

## Pixels de um sprite

Tile de 32×32, 4 bytes por pixel em **ARGB big-endian** (A, R, G, B), linha a linha: 4096 bytes. Alfa 0 é transparente. O tamanho do tile vem de `SpriteExtent` (32 / 4096 por padrão; servidores com sprites estendidos mudam isso).

## Container

O arquivo inteiro é comprimido com o LZMA do Flash (`ByteArray.compress(LZMA)`): o formato `.lzma` (LZMA-alone), com 5 bytes de propriedades, o tamanho descomprimido em u64 little-endian e o stream sem marcador de fim. O Assets Editor lê e grava `.obd` com esse mesmo cabeçalho. Depois de descomprimir, os números são **little-endian**. O `:core` usa `org.tukaani:xz` (`LZMAInputStream`/`LZMAOutputStream`).

Animação: `loopCount` < 0 é pingue-pongue, 0 é infinito, > 0 é contado. `startFrame` < 0 é início aleatório.

Para detectar a versão, leia o primeiro uint16: 300 = v3, 200 = v2, ≥ 710 = v1 (nesse caso o número já é a versão do cliente).

## Layout v3 (o que o app grava)

| Campo | Tipo |
| --- | --- |
| versão do obd (300) | u16 |
| versão do cliente (ex.: 1098) | u16 |
| categoria | u8 |
| posição do início dos frame groups | u32 (offset absoluto) |
| propriedades | lista de flags terminada por 0xFF |
| quantidade de grupos (só outfit) | u8 |
| para cada grupo: tipo (só outfit) | u8. Se houver um único grupo, o ObjectBuilder grava 1 |
| width, height | u8, u8 |
| exactSize (se width > 1 ou height > 1) | u8 |
| layers, patternX, patternY, patternZ, frames | 5 × u8 |
| animação (se frames > 1) | modo u8, loopCount i32, startFrame i8, e para cada frame: min u32, max u32 |
| para cada sprite, na ordem do índice | id u32, tamanho u32, pixels |

O offset depois da categoria permite **pular as propriedades sem interpretá-las**. É assim que o app preserva as propriedades de um .obd v2/v3: guarda os bytes entre o offset da categoria + 5 e o offset gravado, e os devolve iguais ao salvar.

## Diferenças das versões antigas (só leitura; v1 ainda não implementada)

- **v2 (200)**: um único frame group, sem byte de quantidade e sem tipo de grupo. Cada sprite é id u32 + exatamente 4096 bytes, **sem** o campo de tamanho. O resto é igual à v3.
- **v1**: começa direto com a versão do cliente (u16), depois a categoria como **string** (u16 de tamanho + texto), e não tem o offset. As propriedades usam o dialeto da versão do cliente: ≤730, ≤750, ≤772, ≤854, ≤986 e o resto (`ThingSerializer.readProperties1..6` no ObjectBuilder). Um grupo, sem dados de animação: cada frame recebe a duração padrão da categoria. Sprites com id u32 + tamanho u32 + pixels. Para converter v1 em v3, as propriedades precisam ser interpretadas e regravadas no conjunto de flags da v3; não dá para copiar os bytes.

## Flags de propriedade (v2 e v3)

Cada propriedade é um byte de flag seguido do seu conteúdo. A lista termina em `0xFF`. Strings em ISO-8859-1.

| Flag | Nome | Conteúdo |
| --- | --- | --- |
| 0x00 | GROUND | velocidade u16 |
| 0x01–0x07 | GROUND_BORDER, ON_BOTTOM, ON_TOP, CONTAINER, STACKABLE, FORCE_USE, MULTI_USE | nenhum |
| 0x08 | WRITABLE | máx. caracteres u16 |
| 0x09 | WRITABLE_ONCE | máx. caracteres u16 |
| 0x0A–0x15 | FLUID_CONTAINER, FLUID, UNPASSABLE, UNMOVEABLE, BLOCK_MISSILE, BLOCK_PATHFIND, NO_MOVE_ANIMATION, PICKUPABLE, HANGABLE, HOOK_SOUTH, HOOK_EAST, ROTATABLE | nenhum |
| 0x16 | HAS_LIGHT | nível u16, cor u16 |
| 0x17, 0x18 | DONT_HIDE, TRANSLUCENT | nenhum |
| 0x19 | HAS_OFFSET | x i16, y i16 |
| 0x1A | HAS_ELEVATION | u16 |
| 0x1B, 0x1C | LYING_OBJECT, ANIMATE_ALWAYS | nenhum |
| 0x1D | MINI_MAP | cor u16 |
| 0x1E | LENS_HELP | u16 |
| 0x1F, 0x20 | FULL_GROUND, IGNORE_LOOK | nenhum |
| 0x21 | CLOTH | slot u16 |
| 0x22 | MARKET_ITEM | categoria u16, tradeAs u16, showAs u16, nome (u16 + texto), profissão u16, nível u16 |
| 0x23 | DEFAULT_ACTION | u16 |
| 0x24–0x26 | WRAPPABLE, UNWRAPPABLE, TOP_EFFECT | nenhum |
| 0xFC–0xFE | HAS_CHARGES, FLOOR_CHANGE, USABLE | nenhum |

Uma flag desconhecida torna o restante ilegível. O leitor deve falhar com uma mensagem que diga a flag e a posição.
