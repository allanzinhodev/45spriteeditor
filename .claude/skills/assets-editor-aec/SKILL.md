---
name: assets-editor-aec
description: Formato .aec do Assets Editor (objetos exportados do cliente Tibia 12+, em protobuf Appearances com sprites PNG embutidos). Use ao ler, gravar ou testar arquivos .aec, ao mexer no AecCodec ou no ProtoWire do :core, ou ao converter objetos entre .aec, .obd e as sheets.
---

# Assets Editor e o formato .aec

Assets Editor: https://github.com/Arch-Mina/Assets-Editor. O repositório **não tem licença**, então todos os direitos são reservados. O 45spriteeditor implementa o formato a partir desta descrição, com código próprio (`core/format/AecCodec.kt`). Para um detalhe novo, estude o comportamento do Assets Editor, registre-o aqui com palavras e então implemente.

## Container

Um `.aec` é a mensagem protobuf `Appearances` do cliente (schema `appearances.proto`, proto2), gravada diretamente no arquivo, sem compressão e sem cabeçalho.

| Campo de `Appearances` | Conteúdo |
| --- | --- |
| 1 `object` | items |
| 2 `outfit` | outfits |
| 3 `effect` | efeitos |
| 4 `missile` | mísseis |
| 5 `special_meaning_appearance_ids` | ids especiais do cliente. O app guarda como campo cru |

## Appearance

| Campo | Tipo | Uso no app |
| --- | --- | --- |
| 1 `id` | uint32 | `Thing.id` |
| 2 `frame_group` | repetido | um por `FrameGroup` com `clientType` |
| 3 `flags` | `AppearanceFlags` | guardado cru em `Thing.aecFlags` e devolvido igual |
| 4 `name`, 5 `description` | string | `Thing.name`, `Thing.description` |
| 6 `appearance_type` | enum | não gravado; a categoria vem do campo de `Appearances` |
| 7 `sprite_data` | bytes repetido | **um PNG por sprite**, na ordem em que os `sprite_id` aparecem nos frame groups do objeto |

O Assets Editor ignora os valores de `sprite_id` ao importar: ele usa o `sprite_data` em sequência e cria ids novos. Ao exportar, numera os sprites a partir de 0, seguindo pelo arquivo inteiro. O app faz igual.

## FrameGroup e SpriteInfo

`FrameGroup`: 1 `fixed_frame_group` (0 outfit idle, 1 outfit andando, 2 objeto inicial), 2 `id`, 3 `sprite_info`.

`SpriteInfo`:

| Campo | Significado |
| --- | --- |
| 1 `pattern_width` | patternX (outfit: 4 direções) |
| 2 `pattern_height` | patternY (outfit: base + 2 addons) |
| 3 `pattern_depth` | patternZ (outfit: a pé e montado) |
| 4 `layers` | outfit: 2 (desenho e máscara) |
| 5 `sprite_id` | repetido. Pode vir empacotado ou não; o app lê os dois e grava sem empacotar (padrão do proto2) |
| 6 `animation` | `SpriteAnimation` |
| 7 e 8, 9, 10–16 | `bounding_square`, `is_opaque`, `bounding_box_per_direction` e campos extras do Assets Editor. Guardados crus em `FrameGroup.aecExtra` e devolvidos iguais |

`SpriteAnimation`: 1 `default_start_phase`, 2 `synchronized`, 3 `random_start_phase`, 4 `loop_type` (-1 pingue-pongue, 0 infinito, 1 contado; o -1 vai como varint de 10 bytes), 5 `loop_count`, 6 `sprite_phase` repetido (1 `duration_min`, 2 `duration_max`, em ms), 7 `animation_mode` (0 assíncrono, 1 síncrono). A quantidade de frames é o número de `sprite_phase`; sem animação, é 1 frame.

## Sprites e diferenças para o .obd

- Na versão 12+, um sprite é a **célula inteira**: 32×32, 32×64, 64×32 ou 64×64. Ele não é dividido em tiles de 32. O modelo do app usa a célula inteira, e o `.obd` divide e junta os tiles na leitura e na gravação.
- A ordem dos sprites é a do `.obd` sem os eixos de tile: `(((frame * patternZ + z) * patternY + y) * patternX + x) * layers + layer`.
- As flags do `.aec` (protobuf) e as propriedades do `.obd` (flags de byte) são formatos diferentes. Cada uma é preservada só no próprio formato. Um objeto vindo de `.obd` e gravado em `.aec` sai sem flags, e vice-versa.
- Os grupos sem `clientType` (por exemplo, "Attack") não vão para o `.aec`.

## Conferência

`SampleFilesTest` grava `core/build/samples/outfit.aec`. Importar esse arquivo no Assets Editor é a prova de compatibilidade; os testes de ida e volta do `:core` não substituem essa conferência.
