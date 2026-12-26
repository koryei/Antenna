package com.koryei.antenna.log

/** The only logger in the app: `adb logcat -s Antenna`. */
object AppLog {
    const val TAG = "Antenna"

    enum class Level { INFO, WARN, ERROR }

    /** Replaced in unit tests, where android.util.Log is not available. */
    @Volatile
    var sink: (Level, String) -> Unit = { level, message ->
        val priority = when (level) {
            Level.INFO -> android.util.Log.INFO
            Level.WARN -> android.util.Log.WARN
            Level.ERROR -> android.util.Log.ERROR
        }
        android.util.Log.println(priority, TAG, message)
    }

    fun i(message: String) = write(Level.INFO, message, null)
    fun w(message: String, error: Throwable? = null) = write(Level.WARN, message, error)
    fun e(message: String, error: Throwable? = null) = write(Level.ERROR, message, error)

    private fun write(level: Level, message: String, error: Throwable?) {
        // Raw stack traces are never passed on: exception messages often contain URLs.
        val causes = generateSequence(error) { it.cause }.take(5)
            .joinToString("") { " <- ${it.javaClass.simpleName}: ${it.message.orEmpty()}" }
        sink(level, Redactor.redact(message + causes))
    }
}
