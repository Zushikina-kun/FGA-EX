package io.github.fate_grand_automata.util

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.BuildConfig
import io.github.fate_grand_automata.IStorageProvider
import io.github.fate_grand_automata.SupportImageKind
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.lib_automata.Pattern
import timber.log.Timber
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageProvider @Inject constructor(val prefsCore: PrefsCore, @param:ApplicationContext val context: Context) :
    IStorageProvider {
    fun DocumentFile?.getOrCreateDir(name: String) = this?.findFile(name)?.takeIf { it.isDirectory }
        ?: this?.createDirectory(name)
        ?: throw KnownException(KnownException.Reason.CouldNotCreateDirectory(name))

    fun DocumentFile?.getOrCreateFile(name: String, mime: String = mimeAny) =
        this?.findFile(name)?.takeIf { !it.isDirectory }
            ?: this?.createFile(mime, name)
            ?: throw KnownException(KnownException.Reason.CouldNotCreateFile(name))

    val resolver: ContentResolver = context.contentResolver
    private var dirRoot: DocumentFile? = null

    val mimeAny = "*/*"
    val mimePng = "image/png"

    val rootDirName
        get() = dirRoot?.name

    val rootUri
        get() = dirRoot?.uri

    private val recordingFile: DocumentFile
        get() {
            val sdf = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.getDefault())
            val timeString = sdf.format(Date())
            return dirRoot.getOrCreateFile("record-$timeString.mp4")
        }

    val recordingFileDescriptor
        get() = resolver.openFileDescriptor(recordingFile.uri, "rw")
            ?: throw KnownException(KnownException.Reason.CouldNotOpenFileForRecording)

    private val persistablePermission =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    fun setRoot(rootUri: Uri) {
        prefsCore.dirRoot.get().let { prevDir ->
            // Don't release permission if user picked the same directory again
            if (prevDir.isNotBlank() && prevDir != rootUri.toString()) {
                try {
                    resolver.releasePersistableUriPermission(prevDir.toUri(), persistablePermission)
                } catch (e: Exception) {
                    Timber.e(e, "Error on releasing persistable URI")
                }
            }
        }

        // The new folder may contain support images from an older app version
        if (prefsCore.dirRoot.get() != rootUri.toString()) {
            prefsCore.supportImagesExtractedVersion.resetToDefault()
        }

        prefsCore.dirRoot.set(rootUri.toString())
        resolver.takePersistableUriPermission(rootUri, persistablePermission)

        dirRoot = DocumentFile.fromTreeUri(context, rootUri)
    }

    init {
        prefsCore.dirRoot.get().let { dir ->
            if (dir.isNotBlank()) {
                dirRoot = DocumentFile.fromTreeUri(context, dir.toUri())
            }
        }
    }

    override val supportImageTempDir: File by lazy {
        File(context.cacheDir, "support").apply {
            mkdirs()
        }
    }

    private val supportFolderName = "support"

    val shouldExtractSupportImages
        get() = dirRoot?.findFile(supportFolderName) == null

    /**
     * True when the support images were extracted by a different app version,
     * which might not have contained all default support images.
     */
    val areSupportImagesOutdated
        get() = prefsCore.supportImagesExtractedVersion.get() != BuildConfig.VERSION_CODE &&
            !shouldExtractSupportImages

    fun markSupportImagesExtracted() = prefsCore.supportImagesExtractedVersion.set(BuildConfig.VERSION_CODE)

    private val supportImageFolder
        get() = dirRoot.getOrCreateDir(supportFolderName)

    private val supportServantFolder
        get() = supportImageFolder.getOrCreateDir("servant")

    private val supportCEFolder
        get() = supportImageFolder.getOrCreateDir("ce")

    private val supportFriendFolder
        get() = supportImageFolder.getOrCreateDir("friend")

    private val SupportImageKind.imageFolder
        get() = when (this) {
            SupportImageKind.Servant -> supportServantFolder
            SupportImageKind.CE -> supportCEFolder
            SupportImageKind.Friend -> supportFriendFolder
        }

    fun supportImageWriter(kind: SupportImageKind) = SupportImageWriter(resolver, kind, kind.imageFolder.uri)

    override fun writeSupportImage(kind: SupportImageKind, name: String): OutputStream =
        supportImageWriter(kind).write(name)

    override fun readSupportImage(kind: SupportImageKind, name: String): List<InputStream> {
        val file = kind.imageFolder.findFile(name)
            ?: throw KnownException(
                KnownException.Reason.CouldNotOpenSupportFileForReading(kind, name),
            )

        val files: List<DocumentFile> = if (file.isDirectory) {
            file.listFiles()
                .filter { !it.isDirectory && it.name?.lowercase()?.contains("nomedia") == false }
                .ifEmpty { throw KnownException(KnownException.Reason.SupportFolderIsEmpty(kind, name)) }
        } else {
            listOf(file)
        }

        return files.map {
            resolver.openInputStream(it.uri)
                ?: throw KnownException(
                    KnownException.Reason.CouldNotOpenSupportFileForReading(kind, name),
                )
        }
    }

    override fun list(kind: SupportImageKind) = kind.imageFolder
        .listFiles()
        .mapNotNull { it.name }
        .filterNot { it.lowercase().contains("nomedia") }

    private val dropsFolder
        get() = dirRoot.getOrCreateDir("drops")

    /** `<root>/configs/` — created on first access. Each battle config lives here as `<uuid>.json`. */
    val configsDir: DocumentFile
        get() = dirRoot.getOrCreateDir("configs")

    override fun dropScreenshot(patterns: List<Pattern>) {
        val sdf = SimpleDateFormat("yyyy-MM-dd-hh-mm-ss", Locale.getDefault())
        val timeString = sdf.format(Date())

        try {
            for ((i, pattern) in patterns.withIndex()) {
                val dropFileName = "$timeString.$i.png"

                val file = dropsFolder.createFile(mimePng, dropFileName)
                    ?: throw KnownException(KnownException.Reason.CouldNotCreateDropScreenshotFile)

                resolver.openOutputStream(file.uri)?.use { stream ->
                    pattern.save(stream)
                }
            }
        } finally {
            // Also the copies after a failed one, which the loop never reached
            patterns.forEach { it.close() }
        }
    }

    private val bondFolder
        get() = dirRoot.getOrCreateDir("bond")

    override fun dropBondScreenShot(pattern: Pattern, server: GameServer) {
        val sdf = SimpleDateFormat("yyyy-MM-dd-hh-mm-ss", Locale.getDefault())
        val timeString = sdf.format(Date())

        val dropFileName = "bond-${server.simple.uppercase()}-$timeString.png"

        pattern.use {
            val file = bondFolder.createFile(mimePng, dropFileName)
                ?: throw KnownException(KnownException.Reason.CouldNotCreateDropScreenshotFile)

            resolver.openOutputStream(file.uri)?.use { stream ->
                pattern.save(stream)
            }
        }
    }

    override fun dump(name: String, image: Pattern) {
        image.use {
            if (BuildConfig.DEBUG) {
                val file = dirRoot
                    .getOrCreateDir("dump")
                    .getOrCreateFile(name)

                resolver.openOutputStream(file.uri)?.use { stream ->
                    image.save(stream)
                }
            }
        }
    }

    override fun createNoMediaFile() {
        supportImageFolder.getOrCreateFile(".nomedia")
    }

    private val historyFolderName = "history"

    fun getOrCreateHistoryDir() = dirRoot.getOrCreateDir(historyFolderName)

    fun findHistoryDir() = dirRoot?.findFile(historyFolderName)?.takeIf { it.isDirectory }

    private val debugFolderName = "debug"

    /** Same debug-capture write via the internal-storage fallback, used when the storage folder is unavailable. */
    private fun saveDebugCaptureToInternal(
        pngName: String,
        jsonName: String,
        screenshotPng: Pattern,
        sidecarJson: String,
    ) {
        val debugDir = File(context.filesDir, debugFolderName).also { it.mkdirs() }

        File(debugDir, pngName).outputStream().use { stream ->
            screenshotPng.save(stream)
        }

        File(debugDir, jsonName).writeText(sidecarJson, Charsets.UTF_8)
    }

    override fun saveDebugCapture(wave: Int, turn: Int, timestamp: Long, screenshotPng: Pattern, sidecarJson: String) {
        try {
            val pngName = "w${wave}_t${turn}_$timestamp.png"
            val jsonName = "w${wave}_t${turn}_$timestamp.json"
            val debugDir = dirRoot.getOrCreateDir(debugFolderName)

            val pngFile = debugDir.createFile(mimePng, pngName)
                ?: throw KnownException(KnownException.Reason.CouldNotCreateDropScreenshotFile)
            // A null stream is a failed write, not a skipped one — treating it as success
            // would leave a JSON sidecar with no PNG, which looks like a complete capture.
            val pngStream = resolver.openOutputStream(pngFile.uri)
                ?: throw KnownException(KnownException.Reason.CouldNotCreateDropScreenshotFile)
            pngStream.use { stream -> screenshotPng.save(stream) }

            val jsonFile = debugDir.createFile("application/json", jsonName)
                ?: throw KnownException(KnownException.Reason.CouldNotCreateDropScreenshotFile)
            val jsonStream = resolver.openOutputStream(jsonFile.uri)
                ?: throw KnownException(KnownException.Reason.CouldNotCreateDropScreenshotFile)
            jsonStream.use { stream ->
                stream.write(sidecarJson.toByteArray(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            Timber.w(e, "Storage folder unavailable for debug capture — writing to internal storage")
            try {
                saveDebugCaptureToInternal(
                    pngName = "w${wave}_t${turn}_$timestamp.png",
                    jsonName = "w${wave}_t${turn}_$timestamp.json",
                    screenshotPng = screenshotPng,
                    sidecarJson = sidecarJson,
                )
            } catch (inner: Exception) {
                Timber.w(inner, "Failed to write debug capture to internal storage")
            }
        } finally {
            screenshotPng.close()
        }
    }
}
