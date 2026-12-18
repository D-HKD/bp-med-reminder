package hk.danie.bpmed.ui

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatActivity
import hk.danie.bpmed.data.SettingsStore

/**
 * Applies the optional extra-large text scale to every screen and keeps the
 * current screens in sync when the setting changes in SettingsActivity.
 */
abstract class BaseActivity : AppCompatActivity() {

    private var appliedLargeText: Boolean? = null

    override fun attachBaseContext(newBase: Context) {
        val largeText = SettingsStore(newBase).largeText
        appliedLargeText = largeText
        super.attachBaseContext(if (largeText) scaledContext(newBase) else newBase)
    }

    override fun onResume() {
        super.onResume()
        val current = SettingsStore(this).largeText
        if (appliedLargeText != null && appliedLargeText != current) {
            recreate()
        }
    }

    private fun scaledContext(base: Context): Context {
        val configuration = Configuration(base.resources.configuration)
        configuration.fontScale *= LARGE_TEXT_SCALE
        return base.createConfigurationContext(configuration)
    }

    companion object {
        const val LARGE_TEXT_SCALE = 1.25f
    }
}
