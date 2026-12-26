package com.koryei.antenna.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

/** Whether to ask about updates, when to ask next, and the version the viewer passed over. */
class UpdatePreference(context: Context) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    /** Zero asks at the next chance. */
    var nextAsk: Long
        get() = prefs.getLong("nextAsk", 0)
        set(value) = prefs.edit().putLong("nextAsk", value).apply()

    /** False on a new install, until a first time to ask has been set. */
    val scheduled: Boolean get() = prefs.contains("nextAsk")

    var skipped: String
        get() = prefs.getString("skipped", "").orEmpty()
        set(value) = prefs.edit().putString("skipped", value).apply()
}

/** Hands a downloaded APK to the system, which asks the viewer before installing anything. */
object Installer {
    fun installedVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    fun folder(context: Context): File = File(context.cacheDir, "updates").apply { mkdirs() }

    /** Removes downloads. An hour's grace at start-up leaves alone one the system may still be reading. */
    fun clear(context: Context, olderThanMs: Long = 0) {
        val cutoff = System.currentTimeMillis() - olderThanMs
        folder(context).listFiles()?.filter { it.lastModified() <= cutoff }?.forEach { it.delete() }
    }

    /** Why [file] must not be installed over this app, or null if it may. */
    @Suppress("DEPRECATION") // The newer signature call misreads files that are not yet installed.
    fun problemWith(context: Context, file: File): String? {
        val manager = context.packageManager
        val offered = manager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES)
            ?: return "The download is not a valid app."
        val installed = manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        return when {
            offered.packageName != context.packageName -> "The download is a different app."
            offered.signatures.isNullOrEmpty() ||
                offered.signatures?.toSet() != installed.signatures?.toSet() ->
                "The download was not signed by the same key as this app."
            PackageInfoCompat.getLongVersionCode(offered) <= PackageInfoCompat.getLongVersionCode(installed) ->
                "The download is not newer than this app."
            else -> null
        }
    }

    fun open(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
