package hk.danie.bpmed.data

import android.annotation.SuppressLint
import android.content.Context

/**
 * Small, local-only preference store for display and announcement options.
 * Kept separate from medication data so it can be changed without touching
 * reminders.
 */
@SuppressLint("ApplySharedPref")
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var largeText: Boolean
        get() = prefs.getBoolean(KEY_LARGE_TEXT, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LARGE_TEXT, value).commit()
        }

    /** Voice read-out is on by default; the user can turn it off in Settings. */
    var voiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_VOICE_ENABLED, value).commit()
        }

    companion object {
        const val PREFS_NAME = "bp_reminder_settings"
        private const val KEY_LARGE_TEXT = "large_text"
        private const val KEY_VOICE_ENABLED = "voice_enabled"
    }
}
