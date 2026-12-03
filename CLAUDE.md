# 45spriteeditor

Editor de sprites Tibia/OpenTibia para tablets Android. Kotlin + Compose (interface) + OpenGL ES com front buffer (canvas). minSdk 29. Textos da interface em português.

## Módulos

- `:core`: Kotlin puro (modelo, codecs, operações de pixel). Toda lógica testável mora aqui, com testes em `core/src/test`.
- `:app`: Android (interface, canvas, entrada da caneta e toque).

Comandos: `./gradlew :core:test` e `./gradlew :app:assembleDebug`. O Gradle roda com o JBR do Android Studio (Java 25) ou com o JDK 21.

## Origem do código

- **LibreSprite** (GPLv2): referência só de comportamento. Implemente a partir da skill `libresprite-architecture`, com código escrito aqui.
- **ObjectBuilder** e **opentibia-tools** (MIT): a lógica pode ser portada. Arquivos portados levam um comentário de origem, e o aviso fica em `NOTICE.md`.

## Skills do projeto

- `libresprite-architecture`: modelo de documento, ferramentas, desfazer, renderização e estados do editor.
- `objectbuilder-obd`: formato `.obd` e modelo `Thing` / `FrameGroup`.
- `tibia-spritesheets`: layouts das sheets de outfit, máscaras e o mapa de cada script do opentibia-tools para um recurso do editor.

## Modelo

O documento é um `Thing` com categoria (item, outfit, efeito, míssil) e `FrameGroup`s nomeados. Sheets, PNG e `.obd` são formatos de entrada e saída convertidos para esse modelo. Grupos sem `obdType` (por exemplo, "Attack") existem só no projeto e nas sheets.
