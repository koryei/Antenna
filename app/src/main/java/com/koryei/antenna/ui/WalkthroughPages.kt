package com.koryei.antenna.ui

import com.koryei.antenna.R

/*
 * What the walkthrough shows and when. The words and pictures are those of the approved film, and the times are
 * its own, at 1.3 times the speed. To change a sentence on screen, change it here; the voice is in res/raw.
 */
internal val walkthroughPages = listOf(
    WalkPage(
        "welcome", durationMs = 3077, voice = R.raw.walk_welcome, title = "Welcome to Antenna.", logoAtMs = 0,
    ),
    WalkPage(
        "what", durationMs = 5641, voice = R.raw.walk_what,
        cues = listOf(
            Cue(0, R.drawable.walk_what_0),
            Cue(1256, caption = "Live TV,"),
            Cue(2551, R.drawable.walk_what_1, caption = "Live TV, movies"),
            Cue(3167, caption = "Live TV, movies and shows."),
            Cue(3295, R.drawable.walk_what_2),
        ),
    ),
    WalkPage(
        "none", durationMs = 3590, voice = R.raw.walk_none,
        cues = listOf(
            Cue(0, R.drawable.walk_none_0),
            Cue(308, caption = "No channels of its own."),
        ),
    ),
    WalkPage(
        "provider", durationMs = 4103, voice = R.raw.walk_provider,
        cues = listOf(
            Cue(0, R.drawable.walk_provider_0),
            Cue(308, caption = "Your provider supplies them."),
            Cue(513, R.drawable.walk_provider_1),
            Cue(1154, R.drawable.walk_provider_2),
        ),
    ),
    WalkPage(
        "t1", durationMs = 1538, chapter = 1, title = "Getting started",
    ),
    WalkPage(
        "ask", durationMs = 11795, chapter = 1, voice = R.raw.walk_ask,
        cues = listOf(
            Cue(0, R.drawable.walk_night),
            Cue(308, caption = "Ask your provider for two things."),
            Cue(2949, R.drawable.walk_ask_0),
            Cue(6308, R.drawable.walk_ask_1),
        ),
    ),
    WalkPage(
        "setup", durationMs = 6667, chapter = 1, voice = R.raw.walk_setup, hint = setOf(RemoteKey.Ok),
        cues = listOf(
            Cue(0, R.drawable.walk_setup_0),
            Cue(308, caption = "Got both? Press OK."),
            Cue(1359, key = RemoteKey.Ok),
            Cue(1385, R.drawable.walk_setup_1),
            Cue(3038, caption = "A QR code and a PIN."),
        ),
    ),
    WalkPage(
        "scan", durationMs = 7179, chapter = 1, voice = R.raw.walk_scan,
        cues = listOf(
            Cue(0, R.drawable.walk_scan_0),
            Cue(308, caption = "Phone on the same Wi-Fi."),
            Cue(436, R.drawable.walk_scan_1),
            Cue(4346, caption = "Point the camera at the code."),
            Cue(6013, R.drawable.walk_scan_2),
        ),
    ),
    WalkPage(
        "type", durationMs = 7692, chapter = 1, voice = R.raw.walk_type,
        cues = listOf(
            Cue(0, R.drawable.walk_type_0),
            Cue(308, caption = "A page opens on your phone."),
            Cue(2397, caption = "Type the PIN, portal and MAC address."),
            Cue(3000, R.drawable.walk_type_1),
            Cue(4833, R.drawable.walk_type_2),
            Cue(5872, R.drawable.walk_type_3),
        ),
    ),
    WalkPage(
        "send", durationMs = 5128, chapter = 1, voice = R.raw.walk_send,
        cues = listOf(
            Cue(0, R.drawable.walk_send_0),
            Cue(308, caption = "Tap Send to TV."),
            Cue(2051, R.drawable.walk_arrive_0, caption = "Antenna loads your channels."),
            Cue(3333, R.drawable.walk_arrive_1),
        ),
    ),
    WalkPage(
        "t2", durationMs = 1538, chapter = 2, title = "Your remote",
    ),
    WalkPage(
        "arrows", durationMs = 3590, chapter = 2, voice = R.raw.walk_arrows, hint = setOf(RemoteKey.Up, RemoteKey.Down, RemoteKey.Left, RemoteKey.Right),
        cues = listOf(
            Cue(0, R.drawable.walk_arrows_0),
            Cue(308, caption = "Move with the arrows."),
            Cue(385, key = RemoteKey.Down),
            Cue(410, R.drawable.walk_arrows_1),
            Cue(821, key = RemoteKey.Right),
            Cue(846, R.drawable.walk_arrows_2),
            Cue(1256, key = RemoteKey.Right),
            Cue(1282, R.drawable.walk_arrows_3),
            Cue(1692, key = RemoteKey.Down),
            Cue(1718, R.drawable.walk_arrows_4),
            Cue(2128, key = RemoteKey.Right),
            Cue(2154, R.drawable.walk_arrows_5),
            Cue(2564, key = RemoteKey.Up),
            Cue(2590, R.drawable.walk_arrows_6),
        ),
    ),
    WalkPage(
        "open", durationMs = 3077, chapter = 2, voice = R.raw.walk_open, hint = setOf(RemoteKey.Ok),
        cues = listOf(
            Cue(0, R.drawable.walk_open_0),
            Cue(308, caption = "Press OK to open."),
            Cue(1731, key = RemoteKey.Ok),
            Cue(1756, R.drawable.walk_open_1),
        ),
    ),
    WalkPage(
        "back", durationMs = 3590, chapter = 2, voice = R.raw.walk_back, hint = setOf(RemoteKey.Back),
        cues = listOf(
            Cue(0, R.drawable.walk_open_1),
            Cue(308, caption = "Press Back to go back."),
            Cue(1795, key = RemoteKey.Back),
            Cue(1821, R.drawable.walk_back_1),
        ),
    ),
    WalkPage(
        "hold", durationMs = 7179, chapter = 2, voice = R.raw.walk_hold, hint = setOf(RemoteKey.Ok),
        cues = listOf(
            Cue(0, R.drawable.walk_hold_0),
            Cue(308, caption = "Hold OK to save it."),
            Cue(2590, key = RemoteKey.Ok, holdMs = 615),
            Cue(3205, R.drawable.walk_hold_0),
            Cue(3936, caption = "Saved in My List."),
            Cue(4013, key = RemoteKey.Up),
            Cue(4038, R.drawable.walk_hold_2),
            Cue(4397, key = RemoteKey.Right),
            Cue(4423, R.drawable.walk_hold_3),
            Cue(4782, key = RemoteKey.Right),
            Cue(4808, R.drawable.walk_hold_4),
            Cue(5167, key = RemoteKey.Ok),
            Cue(5192, R.drawable.walk_hold_5),
            Cue(5679, key = RemoteKey.Down),
            Cue(5705, R.drawable.walk_hold_6),
        ),
    ),
    WalkPage(
        "t3", durationMs = 1538, chapter = 3, title = "What you’ll find",
    ),
    WalkPage(
        "live", durationMs = 3590, chapter = 3, voice = R.raw.walk_live,
        cues = listOf(
            Cue(0, R.drawable.walk_live_0),
            Cue(308, caption = "Your channels: Live TV."),
            Cue(1192, R.drawable.walk_live_1),
            Cue(2385, R.drawable.walk_live_2),
        ),
    ),
    WalkPage(
        "guide", durationMs = 4103, chapter = 3, voice = R.raw.walk_guide,
        cues = listOf(
            Cue(0, R.drawable.walk_guide_0),
            Cue(308, caption = "Guide: what’s on now and next."),
            Cue(1359, R.drawable.walk_guide_1),
            Cue(2731, R.drawable.walk_guide_2),
        ),
    ),
    WalkPage(
        "films", durationMs = 3590, chapter = 3, voice = R.raw.walk_films,
        cues = listOf(
            Cue(0, R.drawable.walk_films_0),
            Cue(308, caption = "Movies and shows, too."),
            Cue(1192, R.drawable.walk_films_1),
            Cue(2385, R.drawable.walk_films_2),
        ),
    ),
    WalkPage(
        "search", durationMs = 6154, chapter = 3, voice = R.raw.walk_search,
        cues = listOf(
            Cue(0, R.drawable.walk_search_0),
            Cue(308, caption = "Open Search and type the name."),
            Cue(1538, R.drawable.walk_search_1),
            Cue(3077, R.drawable.walk_search_2),
            Cue(4615, R.drawable.walk_search_3),
        ),
    ),
    WalkPage(
        "resume", durationMs = 5128, chapter = 3, voice = R.raw.walk_resume,
        cues = listOf(
            Cue(0, R.drawable.walk_resume_0),
            Cue(308, caption = "Carry on where you left off."),
            Cue(2192, R.drawable.walk_resume_1),
            Cue(2962, R.drawable.walk_resume_2),
        ),
    ),
    WalkPage(
        "t4", durationMs = 1538, chapter = 4, title = "While you’re watching",
    ),
    WalkPage(
        "change", durationMs = 5641, chapter = 4, voice = R.raw.walk_change, hint = setOf(RemoteKey.Up, RemoteKey.Down),
        cues = listOf(
            Cue(0, R.drawable.walk_change_0),
            Cue(308, caption = "Up or Down: change the channel."),
            Cue(2513, key = RemoteKey.Up),
            Cue(2821, R.drawable.walk_change_1),
            Cue(4051, key = RemoteKey.Up),
            Cue(4359, R.drawable.walk_change_2),
        ),
    ),
    WalkPage(
        "last", durationMs = 3590, chapter = 4, voice = R.raw.walk_last, hint = setOf(RemoteKey.Left),
        cues = listOf(
            Cue(0, R.drawable.walk_last_0),
            Cue(308, caption = "Left: the channel you were on."),
            Cue(628, key = RemoteKey.Left),
            Cue(667, R.drawable.walk_last_1),
        ),
    ),
    WalkPage(
        "pause", durationMs = 4615, chapter = 4, voice = R.raw.walk_pause, hint = setOf(RemoteKey.Ok),
        cues = listOf(
            Cue(0, R.drawable.walk_pause_0),
            Cue(308, caption = "Press OK to pause."),
            Cue(2218, key = RemoteKey.Ok),
            Cue(2256, R.drawable.walk_pause_1),
            Cue(3500, key = RemoteKey.Ok),
            Cue(3538, R.drawable.walk_pause_2),
        ),
    ),
    WalkPage(
        "skip", durationMs = 5128, chapter = 4, voice = R.raw.walk_skip, hint = setOf(RemoteKey.Left, RemoteKey.Right),
        cues = listOf(
            Cue(0, R.drawable.walk_skip_0),
            Cue(308, caption = "Left or Right: ten seconds."),
            Cue(641, key = RemoteKey.Left),
            Cue(679, R.drawable.walk_skip_1),
            Cue(2628, key = RemoteKey.Right),
            Cue(2667, R.drawable.walk_skip_2),
        ),
    ),
    WalkPage(
        "episodes", durationMs = 4103, chapter = 4, voice = R.raw.walk_episodes, hint = setOf(RemoteKey.Down),
        cues = listOf(
            Cue(0, R.drawable.walk_episodes_0),
            Cue(308, caption = "Press Down for episodes."),
            Cue(1782, key = RemoteKey.Down),
            Cue(1808, R.drawable.walk_episodes_1),
            Cue(2808, key = RemoteKey.Down),
            Cue(2833, R.drawable.walk_episodes_2),
        ),
    ),
    WalkPage(
        "next", durationMs = 4615, chapter = 4, voice = R.raw.walk_next,
        cues = listOf(
            Cue(0, R.drawable.walk_next_0),
            Cue(308, caption = "The next one starts by itself."),
            Cue(1154, R.drawable.walk_next_1),
            Cue(2308, R.drawable.walk_next_2),
            Cue(3462, R.drawable.walk_next_3),
        ),
    ),
    WalkPage(
        "words", durationMs = 6667, chapter = 4, voice = R.raw.walk_words, hint = setOf(RemoteKey.Ok),
        cues = listOf(
            Cue(0, R.drawable.walk_words_0),
            Cue(308, caption = "Hold OK: captions and audio."),
            Cue(2667, key = RemoteKey.Ok, holdMs = 615),
            Cue(3282, R.drawable.walk_words_1),
            Cue(4205, key = RemoteKey.Ok),
            Cue(4231, R.drawable.walk_words_2),
        ),
    ),
    WalkPage(
        "settings", durationMs = 4615, voice = R.raw.walk_settings,
        cues = listOf(
            Cue(0, R.drawable.walk_settings_0),
            Cue(308, caption = "Settings: top corner."),
            Cue(2308, R.drawable.walk_settings_1),
        ),
    ),
    WalkPage(
        "enjoy", durationMs = 6667, voice = R.raw.walk_enjoy, title = "That’s everything. Enjoy the show.", logoAtMs = 3039, credit = true,
    ),
)
