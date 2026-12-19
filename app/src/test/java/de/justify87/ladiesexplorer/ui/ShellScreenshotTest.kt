package de.justify87.ladiesexplorer.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

// Records PNGs under app/build/outputs/roborazzi (CI runs with -Proborazzi.test.record=true and uploads them).
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShellScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun headerLight() = capture(darkTheme = false)

    @Test
    fun headerDark() = capture(darkTheme = true)

    private fun capture(darkTheme: Boolean) {
        compose.setContent {
            LadiesTheme(darkTheme = darkTheme) {
                ShellHeaderSurface { Text("Entdecken") }
            }
        }
        compose.onRoot().assertIsDisplayed().captureRoboImage()
    }
}
