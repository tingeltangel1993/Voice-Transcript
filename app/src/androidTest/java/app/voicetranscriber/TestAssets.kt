package app.voicetranscriber

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

object TestAssets {
    /** Copies an androidTest asset into the target app's cache (like an imported file). */
    fun file(name: String): File {
        val testCtx = InstrumentationRegistry.getInstrumentation().context
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val out = File(target.cacheDir, "test-$name")
        testCtx.assets.open("audio/$name").use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }
}
