# Plan: intro and first-run walkthrough

Status: built on `feat/intro-and-walkthrough`, waiting for a try on a real television.

## Intro

- A video (`res/raw/opening.mp4`): the light and reflections are far too much for a TV stick to draw live.
- Full on the first start of the day, from the hit on later starts, never on resume. Any key skips, and that press
  does nothing else.
- The app loads underneath. A video that has not appeared after 1.2 seconds is dropped.
- The last channel, if set to open, waits for the intro, so only one video is decoded at a time.

## Walkthrough

- Pages in the app (`WalkthroughPages.kt`) with still pictures from the approved film, its narration at 1.3x and
  its own timings. No music.
- Shown to new installs only; replayed from Settings.

## Waiting on a real television

- Whether the intro plays smoothly at 60 frames a second and appears within 1.2 seconds.
- Whether the walkthrough's words are readable and the voice is at a comfortable level.
