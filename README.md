# 45 Sprite Editor

Pixel art editor for Android tablets, built for Tibia / OpenTibia sprites: outfits (directions, addons, mounts, color masks, frame groups), with items, effects and missiles planned. Reads and writes ObjectBuilder `.obd` files and Tibia outfit spritesheets.

Status: early development. Nothing usable yet.

## Stack

Kotlin, Jetpack Compose for the interface, OpenGL ES with front-buffered rendering for the canvas. Android 10 (API 29) or newer.

| Module | Contents |
| --- | --- |
| `core` | Pure Kotlin: document model, file codecs, pixel operations. Unit tested on the JVM. |
| `app` | Android app: interface, canvas, input. |

## Build

Open the folder in Android Studio, or:

```
./gradlew :core:test :app:assembleDebug
```

## Roadmap

1. Editor core: canvas, pencil, eraser, bucket, eyedropper, selection, undo, layers, frames, PNG, project file.
2. Outfits: native model, frame groups, outfit sheet import/export, mask generation, derived East/West.
3. `.obd`: read v1/v2/v3, write v3.
4. Palette unification.
5. Wall tiled preview.
6. Reduced sheet layouts (South/West, 512x576, 4/8 columns).

## License

GNU GPL v3, see `LICENSE`. Third-party notices are in `NOTICE.md`.
