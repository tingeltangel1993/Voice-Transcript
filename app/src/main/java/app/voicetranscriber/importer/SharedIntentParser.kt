package app.voicetranscriber.importer

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Parcelable

/** Extracts the audio URIs from share / open intents (ACTION_SEND, ACTION_SEND_MULTIPLE, ACTION_VIEW). */
object SharedIntentParser {

    fun isAudioIntent(intent: Intent?): Boolean =
        intent != null && intent.action in setOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE, Intent.ACTION_VIEW) &&
            extractUris(intent).isNotEmpty()

    fun extractUris(intent: Intent): List<Uri> {
        val result = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                parcelable<Uri>(intent, Intent.EXTRA_STREAM)?.let(result::add)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                parcelableList<Uri>(intent, Intent.EXTRA_STREAM)?.let(result::addAll)
            }
            Intent.ACTION_VIEW -> intent.data?.let(result::add)
        }
        // Some apps (including WhatsApp on some versions) only fill ClipData.
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(result::add)
        }
        return result.filter { it.scheme == "content" || it.scheme == "file" }
    }

    @Suppress("DEPRECATION")
    private inline fun <reified T : Parcelable> parcelable(intent: Intent, key: String): T? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(key, T::class.java)
        else intent.getParcelableExtra(key) as? T

    @Suppress("DEPRECATION")
    private inline fun <reified T : Parcelable> parcelableList(intent: Intent, key: String): List<T>? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(key, T::class.java)
        else intent.getParcelableArrayListExtra<T>(key)
}
