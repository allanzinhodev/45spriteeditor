# 45spriteeditor

Editor de sprites Tibia/OpenTibia para tablets Android. Kotlin + Compose (interface) + OpenGL ES com front buffer (canvas). minSdk 29. Textos da interface em português.

## Módulos

- `:core`: Kotlin puro (modelo, codecs, operações de pixel). Toda lógica testável mora aqui, com testes em `core/src/test`.
- `:app`: Android (interface, canvas, entrada da caneta e toque).

Comandos: `./gradlew :core:test` e `./gradlew :app:assembleDebug`. O Gradle roda com o JBR do Android Studio (Java 25) ou com o JDK 21.

## Origem do código

- **LibreSprite** (GPLv2) e **Assets Editor** (sem licença): referência só de comportamento e de formato. Implemente a partir das skills `libresprite-architecture` e `assets-editor-aec`, com código escrito aqui.
- **ObjectBuilder** e **opentibia-tools** (MIT): a lógica pode ser portada. Arquivos portados levam um comentário de origem, e o aviso fica em `NOTICE.md`.
- **.aseprite**: escrito a partir da especificação pública do formato (`docs/ase-file-specs.md` do Aseprite).

## Skills do projeto

- `libresprite-architecture`: modelo de documento, ferramentas, desfazer, renderização e estados do editor.
- `objectbuilder-obd`: formato `.obd` e modelo `Thing` / `FrameGroup`.
- `assets-editor-aec`: formato `.aec` (protobuf do cliente 12+ com sprites PNG).
- `tibia-spritesheets`: layouts das sheets de outfit, máscaras e o mapa de cada script do opentibia-tools para um recurso do editor.

## Modelo e formatos

O documento é um `Thing` com categoria (item, outfit, efeito, míssil) e `FrameGroup`s nomeados. Cada sprite é a célula inteira (por exemplo, 64×64). Grupos sem `clientType` (por exemplo, "Attack") existem só no projeto, nas sheets e no `.aseprite`.

| Formato | Código | Lê | Grava |
| --- | --- | --- | --- |
| `.obd` | `format/ObdCodec` | v2, v3 | v3 |
| `.aec` | `format/AecCodec` | sim | sim |
| `.aseprite` (arquivo de edição do Montar Outfit) | `format/Aseprite` + `outfit/OutfitLayouts.toAseprite/fromAseprite` | sim | sim |
| sheet de outfit (1024 de largura) | `outfit/OutfitLayouts.exportSheet/importSheet` | sim | sim |
| PNG | `io/Png` | sim | sim |

`SampleFilesTest` grava amostras em `core/build/samples` para conferência no Aseprite, no ObjectBuilder e no Assets Editor. Conferência no Aseprite, com o próprio `Montar Outfit.lua` montando a sheet a partir do `.aseprite` gerado:

```
Aseprite.exe -b --script-param mode=library --script-param lib="<scripts>/Montar Outfit.lua" --script-param edit=<outfit_edicao.aseprite> --script-param sheet=<outfit_sheet.png> --script check.lua
```
