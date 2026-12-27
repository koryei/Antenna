# Antenna

A minimal, D-pad-first Fire TV client for a Stalker/Ministra portal.

**Status:** live TV, guide, search, movies and series are built. It has only been run against a test
portal, never a real one or a Fire TV Stick.

## What it does

- **Home:** continue watching, recent and favourite channels, My List, categories.
- **Live TV:** a row per category, with now and next for the focused channel.
- **Movies and Shows:** paged rows per category, details, seasons and episodes, resume.
- **Search:** channels instantly from the local cache; movies and shows from the portal after 3 letters.
- **Cache:** categories, channels and guide data in Room, with FTS4 channel search.

## Look

The focused channel or film fills the screen behind the controls, and the bar, buttons, keyboard,
player panel and dialogs float over it as glass. Nothing is blurred while it is on screen: each piece
of artwork is painted once into two small pictures, which keeps it cheap on a stick. Over live video
the glass is a tint only, because blurring video would slow playback.

Most portals send only an upright poster or a channel logo, so there is rarely a wide picture to show.
A poster fills the right of the screen and melts into its own colours; a channel is lit in the main
colour of its logo.

The typeface is Archivo, by the Archivo Project Authors, under the SIL Open Font License
(`licenses/Archivo-OFL.txt`).

The walkthrough shows open movies by the Blender Foundation and Blender Studio (CC BY) and public-domain
photographs, and its voice is synthetic. Every credit is in
[`app/src/main/res/raw/credits.txt`](app/src/main/res/raw/credits.txt), which the app shows under Settings → Credits.

## First start and opening

The app opens with a short intro: in full on the first start of the day, and from its big hit onwards on later
starts. Any key skips it. It does not play again when you come back to an app that is still running.

On a new install, a walkthrough follows: how to connect your provider, what the remote does and what is in the
app, read aloud, one page at a time. It moves on by itself; OK or Right goes on, Left goes back, and Back leaves
for Settings. **Settings → How to use Antenna** plays it again. **Opening sound** silences both, and **Credits**
says who made the pictures, sounds and typeface.

## Remote

| Where | Key | Action |
|---|---|---|
| Any tile | hold OK, or Menu | add to or remove from My List / favourites |
| Live player | Up / Down | change channel |
| Live player | Left | back to the last channel watched for 5 seconds or more |
| Guide | OK / hold OK, or Menu | watch the channel / add to or remove from My List |
| Guide | hold Up / Down, or ⏪ ⏩ | move a screen of channels at a time |
| Guide | Back | up to the categories; again to leave |
| Any player | hold OK | captions and audio: Up / Down picks, OK changes, Back closes |
| Any player | Menu (≡) | captions: off, each language, off (remembered) |
| Any player | hold Menu (≡) | next audio language (remembered) |
| Episode | Up / Down | open the episode list and move through it; OK plays, Back closes |
| Next episode countdown | OK / Back | play it now / stop |
| Movie or episode | Left / Right, OK | seek 10 seconds, pause |
| Anywhere | Back | previous screen, focus where you left it |

## Build

Needs JDK 17+ and the Android SDK with platform 37.1.

    ./gradlew testDebugUnitTest assembleRelease

The APK is `app/build/outputs/apk/release/app-release.apk`. To sign with a stable key, put a
`keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) in the project
root; both it and the keystore are ignored by git. Without it the machine's debug key is used, and the
build warns you: such an APK is for testing, and must not be published, because no update signed with
your own key could be installed over it.

## Pictures of the screens

    ./gradlew testDebugUnitTest -Pscreens

This opens the app on your computer, with no television or emulator, presses the remote's buttons and
saves a picture of every screen in `app/build/screens`. It talks to a pretend portal on the same
computer, whose channels, films and artwork are all invented. The pictures show layout, type and
colour; they cannot show speed, video or how a real television looks.

## Install

    adb connect <stick-ip>:5555
    adb install -r app-release.apk
    adb logcat -s Antenna

## Settings and privacy

Portal address, MAC and device IDs are typed on the device and stored encrypted (AES-GCM, Android
Keystore key). Nothing is built into the app. Logs go through one redacting logger.

"Open into the last channel" is off by default. When on, starting the app plays that channel.

## TV guide

The Guide tab shows channels down and time across, starting from now. Arrows move, OK watches the
channel, holding OK (or ≡) adds it to My List, holding Up or Down (or ⏪ ⏩) jumps a screen of channels
at a time, and Back goes up to the categories. It shows what the portal's short
guide (`get_short_epg`) returns, asks only for the channels on screen, and keeps what it has read.

## Updates

About once a week, starting a week after it is installed, the app asks whether to check for a new version; nothing is requested until you say
yes. If there is one you can choose **Update**, **Later**, **Skip this version** or **Turn off**.
Settings has the on/off switch and **Update now**.

Releases are read from this repository's GitHub releases. To publish one:

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build with `./gradlew assembleRelease`, signed with the same `antenna-sideload.jks` as before. A
   build signed with another key is refused.
3. Create a release tagged `v<versionName>` and attach the APK.

Only the public release list and the APK are requested, with nothing about you or your portal. The
download must match the listed size and SHA-256, carry the same signing key and be newer.

## Data and storage

The channel list is downloaded at most once a day; **Reload channels** in Settings fetches it at once.
Movies and shows are read a page at a time as you browse and are not stored. Pictures are cached up to
64 MB, and video is never saved. A list of 20,000 channels takes about 11 MB on the stick.

## Phone setup

Settings → Set up with your phone shows a QR code and a 6-digit PIN. The TV serves a one-page form on
your home network only while that screen is open (10 minutes at most), closes after one use or five
wrong PINs, and never puts stored details into the page. It is plain HTTP, so on a shared network type
on the TV instead.

## Connection check

Settings → Connection check signs in and tries a few small requests, without asking for a stream or the
channel list. The report hides the portal address, MAC, tokens and IDs, so it can be shared.

## Portal address

`…/c/`, `…/stalker_portal/` and `…/ministra/` become `…/server/load.php`. A URL ending in
`.php` (for example `…/portal.php`) is used exactly as typed.

## Request identity: assumptions

The default User-Agent, X-User-Agent, cookie and query parameters are the values commonly seen
for a MAG250. They were **not** captured from StbEmu. All are editable under
Settings → Advanced request identity (`IdentityDefaults` in the source).

## Scope notes

- `minSdk` is 25 (Fire OS 6) until the stick's version is confirmed.
- Audio uses the device's decoders. The Media3 FFmpeg extension is not included.
- No watchdog/keep-alive requests are sent to the portal.
- `create_link` is called only when you press play or change channel; zapping waits until you stop
  pressing, and the previous stream is released first.
- The channel cache (including each channel's `cmd`) sits unencrypted in the app's private database.
  It is wiped when the portal address or MAC changes.

## Stream handling

H.264 frames are found from access unit delimiters. A stream without them shows no picture, so after
8 seconds the same link is reopened with frames found from slice headers.

## What is kept on the device

- Portal settings, My List, Recently Watched and resume points are encrypted with keys protected by
  the Android Keystore. The cached channel list and guide are not.
- Lists are filed by portal and MAC: changing either hides them, changing back restores them.
- Android backup and device-to-device copy are off.
- Database changes need a migration in `data/Migrations.kt` and the schema file in `app/schemas`.
  There is no fallback that drops tables.

## Reconnecting

After a dropped, ended or silent (20 s) stream the app waits for the network, releases the old item
and asks for one new link, after 2, 5 and 15 seconds. It stops after 3 tries in a row (the run resets
after 60 s of steady play) and never asks for more than 6 links on its own in 10 minutes.

It does not retry a refusal: any portal refusal, a stream status of 401, 403, 429, 456, 458, 509 or
another unexpected 4xx, or an error a new link cannot fix, such as a missing decoder. A paused film
waits for OK.

## Next episode

When an episode ends a 10-second countdown starts the next one, moving on to the next season when
needed. The link is requested only when it starts. After three in a row with no button pressed, it
asks "Still watching?" and waits.

## Captions

Hold OK while watching to choose captions, or press Menu (≡) on remotes that have it. Until you choose, the app follows the television's caption setting, and it
always uses the television's caption size and colours. CEA-608/708, DVB bitmap, WebVTT and embedded
file subtitles are handled. **Teletext subtitles are not** (Media3 has no teletext decoder). Because
many streams carry CEA-608 without saying so, "Captions: On" can be offered on a channel that sends
none.

## Portal behaviour: assumptions

- Images come from the portal: channel `logo` and movie/show `screenshot_uri`. A bare logo file name
  is looked for in the portal's `misc/logos/320/`.
- Guide data comes from `get_short_epg`; its times are read in the timezone from Settings.
- Movies and series are listed with `get_categories` and `get_ordered_list`. Seasons are the entries
  returned for a series' `movie_id`; episodes are played with `create_link&type=vod&series=N`.
