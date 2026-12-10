package app.jianpao.session

import app.jianpao.service.ServiceTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ServiceContractTest {
    @Test
    fun oneServiceCarriesRunAndMetronomeTogether() {
        val both = ServiceTypes.mask(tracking = true, metronome = true, sdkInt = 34)
        assertTrue(both and ServiceTypes.LOCATION != 0)
        assertTrue(both and ServiceTypes.SPECIAL != 0)
        assertEquals(ServiceTypes.LOCATION, ServiceTypes.mask(true, false, 34))
        assertEquals(ServiceTypes.SPECIAL, ServiceTypes.mask(false, true, 34))
    }

    @Test
    fun olderPlatformsDoNotInventASecondType() {
        assertEquals(ServiceTypes.LOCATION, ServiceTypes.mask(true, true, 30))
        assertEquals(0, ServiceTypes.mask(false, true, 28))
    }

    @Test
    fun notificationMentionsBothJobsInOneLine() {
        val body = StatusText.body(Phase.RUNNING, 3420.0, 28 * 60_000L + 11_000L, 2.96, true, 180)
        assertTrue(body.contains("3.42"))
        assertTrue(body.contains("节拍 180"))
        assertEquals("节拍器", StatusText.title(Phase.IDLE, true))
        assertTrue(StatusText.body(Phase.IDLE, 0.0, 0L, 0.0, true, 180).contains("音乐继续播放"))
    }

    @Test
    fun singleProcessAndNoFocusStealing() {
        val root = listOf(File("."), File("..")).first { File(it, "src/main/AndroidManifest.xml").exists() || File(it, "app/src/main/AndroidManifest.xml").exists() }
        val manifest = listOf(
            File(root, "src/main/AndroidManifest.xml"),
            File(root, "app/src/main/AndroidManifest.xml"),
        ).first { it.exists() }.readText()
        assertFalse(manifest.contains("android:process"))
        assertEquals(1, Regex("<service").findAll(manifest).count())
        assertEquals(1, Regex("<activity").findAll(manifest).count())
        assertFalse(manifest.contains("INTERNET"))

        val sources = (File(root, "src/main/java").takeIf { it.exists() } ?: File(root, "app/src/main/java"))
            .walk()
            .filter { it.extension == "kt" }
            .toList()
        val text = sources.joinToString("\n") { it.readText() }
        assertFalse(Regex("""requestAudioFocus\s*\(""").containsMatchIn(text))
        assertTrue(text.contains("USAGE_MEDIA"))
        assertFalse(text.contains("USAGE_ASSISTANCE_SONIFICATION"))
        assertFalse(text.contains("WebView"))
        assertFalse(text.contains("com.google.android.gms"))
        assertFalse(text.contains("TYPE_STEP_COUNTER"))
        assertFalse(text.contains("android:process"))

        val gradle = listOf(File(root, "build.gradle.kts"), File(root, "app/build.gradle.kts"))
            .filter { it.exists() }
            .joinToString("\n") { it.readText() }
        assertFalse(gradle.contains("play-services"))
        assertFalse(gradle.contains("com.google.android.gms"))
        assertFalse(gradle.contains("maps"))
    }
}
