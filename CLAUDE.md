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
- Decided: the night-blue and warm-light colours, and Archivo.
- The first redesign of every screen is in, with an episode list inside the player.
- Paused: the interface is now being designed on Doop with live feedback. Make no more visual changes
  here until the approved design arrives, then implement that.
- Decided: the logo, a circle cut in four with one square corner, and the lowercase name beside it. Off-white
  `#ECEDEF` on near-black `#0A0A0B`, no other colour. It is in the top bar, the launcher icon and the TV banner.
  The shapes are final: `drawable/logo.xml` holds them.
- `fix/review-findings` holds fixes from a code review, ahead of a first try on a real Google TV. It adds a
  plain captions-and-audio card (hold OK in the player), which the Doop design still needs to cover.
- `fix/review-findings-2`, on top of it, fixes the rest of the review. In the Guide, Back now goes to the
  categories and a held Up or Down pages; no hint on screen says so, which the Doop design should.
- Licence: MIT. Release builds are signed with the owner's own key, kept outside git
  (`keystore.properties`, ignored); a build without it falls back to the debug key and must not be published.
- `feat/intro-and-walkthrough`, on top of `fix/review-findings-2`, adds the approved intro and first-run walkthrough,
  and a Credits page. Decided: full intro on the first start of the day, the cut from the hit after that; the
  walkthrough is pages in the app with the approved narration at 1.3x, no music; "Portal address", not "Portal URL".
  Its pictures and voice are cut from the approved film by a script kept with the film, outside git. A changed screen
  means a re-shot picture. Not yet seen on a real television.
- Then: `DESIGN.md`.
