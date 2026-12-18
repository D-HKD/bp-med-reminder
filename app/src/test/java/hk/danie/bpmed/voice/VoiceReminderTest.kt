package hk.danie.bpmed.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceReminderTest {

    @Before
    fun resetTts() {
        ShadowTextToSpeech.reset()
    }

    @Test
    fun speak_readsTheMedicationText() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reminder = VoiceReminder(context)

        reminder.speak("食藥時間到了。請食血壓藥，1 粒。")

        val engine = ShadowTextToSpeech.getLastTextToSpeechInstance()
        assertNotNull(engine)
        // Robolectric does not call the engine callback until it is asked to.
        shadowOf(engine).onInitListener.onInit(TextToSpeech.SUCCESS)
        assertEquals(
            "食藥時間到了。請食血壓藥，1 粒。",
            shadowOf(engine).lastSpokenText
        )
        reminder.shutdown()
    }
}
