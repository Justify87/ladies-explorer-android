package de.justify87.ladiesexplorer.ui

import androidx.compose.material3.Text
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

// Records PNGs under app/build/outputs/roborazzi (CI runs with -Proborazzi.test.record=true and uploads them).
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShellScreenshotTest {
    @Test
    fun headerLight() = capture("shell-header-light.png", darkTheme = false)

    @Test
    fun headerDark() = capture("shell-header-dark.png", darkTheme = true)

    private fun capture(name: String, darkTheme: Boolean) {
        captureRoboImage("build/outputs/roborazzi/$name") {
            LadiesTheme(darkTheme = darkTheme) {
                ShellHeaderSurface { Text("Entdecken") }
            }
        }
    }
}
