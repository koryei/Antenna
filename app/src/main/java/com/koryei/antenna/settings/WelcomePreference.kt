package com.koryei.antenna.settings

import android.content.Context
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** How the app should open this time. */
enum class Opening {
    /** The whole intro: the first start of the day. */
    Full,

    /** The intro from its big hit onwards: any later start that day. */
    Short,

    /** Just the logo, held for a moment: the television has animations turned off. */
    Still,

    /** Skipped or finished, and on its way out. */
    Leaving,
}

/**
 * What the app remembers about welcoming the viewer. Kept apart from the portal settings, which have
 * to be unlocked first: the intro must not wait for that.
 */
class WelcomePreference(private val context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val preferences = context.getSharedPreferences("welcome", Context.MODE_PRIVATE)

    var sound: Boolean
        get() = preferences.getBoolean("sound", true)
        set(on) = preferences.edit().putBoolean("sound", on).apply()

    var walkthroughSeen: Boolean
        get() = preferences.getBoolean("walkthroughSeen", false)
        set(seen) = preferences.edit().putBoolean("walkthroughSeen", seen).apply()

    fun opening(): Opening = when {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f -> Opening.Still
        preferences.getString("fullIntroOn", null) == today() -> Opening.Short
        else -> Opening.Full
    }

    /** Called once the whole intro is on the screen, so one that never appeared does not count. */
    fun fullIntroShown() = preferences.edit().putString("fullIntroOn", today()).apply()

    /** The date here, not java.time: that needs a newer Android than the oldest stick has. */
    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now()))
}
