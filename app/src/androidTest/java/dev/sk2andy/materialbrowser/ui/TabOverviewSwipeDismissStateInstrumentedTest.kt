package dev.sk2andy.materialbrowser.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class TabOverviewSwipeDismissStateInstrumentedTest {
    @Test
    fun drawerSnapTicksOncePerDragEvenWhenDismissalIsUnavailable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val feedback = mutableListOf<Int>()
            val view = object : View(instrumentation.targetContext) {
                override fun performHapticFeedback(feedbackConstant: Int): Boolean {
                    feedback += feedbackConstant
                    return true
                }
            }
            val scope = CoroutineScope(Dispatchers.Main.immediate)
            val state = TabOverviewSwipeDismissState()
            fun drag(distance: Float) {
                state.update(distance, 128f, 50, view, scope)
            }
            val tick = HapticFeedbackConstants.SEGMENT_TICK

            drag(127f)
            assertEquals(emptyList<Int>(), feedback)
            drag(128f)
            assertEquals(listOf(tick), feedback)
            drag(140f)
            drag(120f)
            drag(128f)
            state.stop(view)
            assertEquals(listOf(tick), feedback)

            state.reset(view)
            drag(140f)
            assertEquals(listOf(tick, tick), feedback)
            assertEquals(0f, state.rawDistance, 0f)
        }
    }
}
