package io.github.fate_grand_automata.ui.pref_support

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fate_grand_automata.SupportImageKind
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.util.StorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Downloads servant/CE support image packs from the manifest URL in
 * [PrefsCore.supportImageDownloadUrl], so users don't have to crop images themselves.
 *
 * Manifest format (JSON):
 * ```json
 * {
 *   "servants": [{"name": "Castoria", "url": "https://example.com/castoria.png"}],
 *   "ces":      [{"name": "Kscope",   "url": "https://example.com/kscope.png"}]
 * }
 * ```
 * Each entry's `name` is the support entry's identity: servants go to their own sub-folder
 * (`servant/<name>/`), CEs to `ce/<name>.png`, the same layout Support Image Maker and the
 * default asset extraction write. Files with the same name overwrite existing ones. A failing
 * entry is logged and skipped, so one bad image doesn't abort the whole pack.
 */
@HiltViewModel
class DownloadSupportImagesViewModel @Inject constructor(
    private val prefsCore: PrefsCore,
    private val storageProvider: StorageProvider,
) : ViewModel() {
    sealed class DownloadState {
        data object Idle : DownloadState()

        data class Downloading(val current: String) : DownloadState()

        data class Success(val count: Int, val failed: Int) : DownloadState()

        data class Error(val message: String) : DownloadState()
    }

    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state

    private val httpClient =
        OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

    fun download() {
        val url = prefsCore.supportImageDownloadUrl.get().trim()
        if (url.isBlank()) return

        viewModelScope.launch {
            _state.value = DownloadState.Downloading("")
            try {
                val (count, failed) = withContext(Dispatchers.IO) { fetchAndWrite(url) }
                _state.value = DownloadState.Success(count, failed)
            } catch (e: Exception) {
                Timber.e(e, "Support image download failed")
                _state.value = DownloadState.Error(e.message ?: e.toString())
            }
        }
    }

    private data class ImageEntry(val name: String, val url: String, val kind: SupportImageKind)

    private fun fetchAndWrite(manifestUrl: String): Pair<Int, Int> {
        val manifest = JSONObject(httpGet(manifestUrl))

        val entries = manifestEntries(manifest, "servants", SupportImageKind.Servant) +
            manifestEntries(manifest, "ces", SupportImageKind.CE)

        if (entries.isEmpty()) return 0 to 0

        storageProvider.createNoMediaFile()

        var count = 0
        var failed = 0
        for (entry in entries) {
            _state.value = DownloadState.Downloading(entry.name)
            try {
                val bytes = httpGetBytes(entry.url)
                storageProvider.writeSupportImage(entry.kind, entry.storagePath(entry.url))
                    .use { it.write(bytes) }
                count++
            } catch (e: Exception) {
                failed++
                Timber.e(e, "Failed to download support image '${entry.name}' from ${entry.url}")
            }
        }

        return count to failed
    }

    /**
     * The file name inside the support folder: servants are folders holding one or more images,
     * CEs are a single `.png` next to the folder's other CE images.
     */
    private fun ImageEntry.storagePath(imageUrl: String): String {
        val fileName = imageUrl.substringAfterLast('/').takeIf { it.endsWith(".png") }
            ?: "$name.png"

        return when (kind) {
            SupportImageKind.Servant -> "$name/$fileName"
            else -> fileName
        }
    }

    private fun manifestEntries(manifest: JSONObject, key: String, kind: SupportImageKind): List<ImageEntry> {
        val array = manifest.optJSONArray(key) ?: return emptyList()

        return (0 until array.length())
            .mapNotNull { i ->
                try {
                    val obj = array.getJSONObject(i)
                    ImageEntry(obj.getString("name"), obj.getString("url"), kind)
                } catch (e: Exception) {
                    Timber.e(e, "Skipping malformed $key entry $i in support image manifest")
                    null
                }
            }
    }

    private fun httpGet(url: String): String {
        val request = Request.Builder().url(url).build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} for $url")
            response.body?.string() ?: error("Empty body for $url")
        }
    }

    private fun httpGetBytes(url: String): ByteArray {
        val request = Request.Builder().url(url).build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} for $url")
            response.body?.bytes() ?: error("Empty body for $url")
        }
    }
}
