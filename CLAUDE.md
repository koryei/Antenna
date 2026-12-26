# Antenna: project context

A Fire TV client for Stalker/Ministra portals. Kotlin, Jetpack Compose with androidx.tv, driven only by
a remote. What it does and why is in `README.md`.

## Rules for this project

- Never run it against a real portal or a real Fire TV Stick. Use invented data only, screenshots included.
- The repository is public: every font, sound and picture in it must be licensed for that, and credited.
- It must stay quick on a Fire TV Stick. Glass is painted once per artwork, never blurred live.
- Glass is for floating controls. No glass on glass, and posters stay sharp.

## Seeing the design

`./gradlew testDebugUnitTest -Pscreens` saves every screen in `app/build/screens`. These are drawn on a
computer: they say nothing about speed, video or a real television.

## Status

- Work on the brand and design is on `feat/brand-and-design`.
- Done: the screenshot tests, and design fixes that do not depend on the brand.
- Waiting: the choice between three brand directions (Rooftop, Loop, Ears).
- Next, once chosen: apply it everywhere, write `DESIGN.md`, then a short opening animation with sound
  built from the mark. It must be skippable, never delay loading, and not replay when the app is resumed.
