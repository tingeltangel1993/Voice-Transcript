package app.voicetranscriber

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Static guarantee for the privacy requirement: only the model downloader may use networking APIs,
 * no analytics/tracking/cloud SDKs are present, and Android backups are disabled.
 */
class NetworkIsolationTest {

    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main/java").isDirectory }
    private val sources = File(moduleDir, "src/main/java").walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }.toList()
    private val downloadPackage = "app${File.separator}voicetranscriber${File.separator}models${File.separator}download"

    private val networkApis = listOf(
        "java.net.", "javax.net.", "HttpURLConnection", "URLConnection", "Socket(", "okhttp", "retrofit", "ktor",
        "WebView", "DownloadManager", "Volley", "HttpClient",
    )
    private val forbiddenSdks = listOf(
        "firebase", "crashlytics", "analytics", "com.google.android.gms", "openai", "speech.v1", "SpeechRecognizer",
        "RecognizerIntent", "mixpanel", "sentry", "amplitude", "appcenter",
    )

    @Test fun onlyTheDownloaderUsesNetworkApis() {
        assertTrue(sources.size > 20, "sources not found from ${moduleDir.absolutePath}")
        val offenders = sources.filterNot { it.path.contains(downloadPackage) }.flatMap { f ->
            val text = f.readText()
            networkApis.filter { text.contains(it) }.map { "${f.name}: $it" }
        }
        assertEquals(emptyList(), offenders, "Network APIs outside the model downloader")
    }

    @Test fun downloaderOnlyAllowsGitHubHosts() {
        val dl = sources.first { it.name == "ModelDownloader.kt" }.readText()
        assertTrue(dl.contains("ALLOWED_HOSTS"))
        assertTrue(dl.contains("\"github.com\""))
        assertTrue(!dl.contains("http://"), "cleartext URL in downloader")
    }

    @Test fun noCloudSpeechOrTrackingSdks() {
        val gradle = File(moduleDir, "build.gradle.kts").readText().lowercase()
        val offenders = forbiddenSdks.filter { gradle.contains(it.lowercase()) } +
            sources.flatMap { f -> forbiddenSdks.filter { f.readText().contains(it) }.map { "${f.name}: $it" } }
        assertEquals(emptyList(), offenders)
    }

    @Test fun backupIsDisabledAndCleartextBlocked() {
        val manifest = File(moduleDir, "src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:allowBackup=\"false\""))
        assertTrue(manifest.contains("android:dataExtractionRules"))
        val nsc = File(moduleDir, "src/main/res/xml/network_security_config.xml").readText()
        assertTrue(nsc.contains("cleartextTrafficPermitted=\"false\""))
    }

    @Test fun shareIntentFiltersAreRegistered() {
        val manifest = File(moduleDir, "src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.intent.action.SEND\""))
        assertTrue(manifest.contains("android.intent.action.SEND_MULTIPLE"))
        assertTrue(manifest.contains("android:mimeType=\"audio/*\""))
        assertTrue(manifest.contains("android:mimeType=\"application/ogg\""))
    }
}
