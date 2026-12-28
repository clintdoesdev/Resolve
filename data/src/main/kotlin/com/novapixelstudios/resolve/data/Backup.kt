package com.novapixelstudios.resolve.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Everything the app knows, as one object. */
@Serializable
internal data class Backup(
    val version: Int,
    val savedAt: Long,
    val settings: SettingsRow,
    val goals: List<GoalRow> = emptyList(),
    val targets: List<TargetRow> = emptyList(),
    val steps: List<StepRow> = emptyList(),
    val days: List<DayRow> = emptyList(),
    val items: List<ItemRow> = emptyList(),
    val proofs: List<ProofRow> = emptyList(),
    val gains: List<GainRow> = emptyList(),
    val rings: List<RingRow> = emptyList(),
) {
    companion object {
        const val VERSION = 1
    }
}

class BadBackup(message: String) : Exception(message)

/** What was in a file that was just restored. */
data class Restored(val savedAt: Long, val items: Int, val goals: Int)

/**
 * One file with everything in it: `data.json`, which anyone can read, and the photos kept as proof.
 * It is a normal zip, so a backup is never locked inside this app.
 */
class Backups(context: Context, private val store: Store) {
    private val photos = photoFolder(context)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    suspend fun save(to: OutputStream) = withContext(Dispatchers.IO) {
        val backup = store.export()
        ZipOutputStream(to.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(json.encodeToString(Backup.serializer(), backup).encodeToByteArray())
            zip.closeEntry()
            for (name in backup.proofs.mapNotNull { it.photo }.distinct()) {
                val file = File(photos, name).takeIf { it.isFile } ?: continue
                zip.putNextEntry(ZipEntry(PHOTOS + name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Replaces everything with what is in the file. The file is read to the end before anything is changed. */
    suspend fun restore(from: InputStream): Restored = withContext(Dispatchers.IO) {
        var backup: Backup? = null
        val waiting = File(photos.parentFile, "restoring").apply { deleteRecursively(); mkdirs() }
        try {
            ZipInputStream(from.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    // Only the file name is used, so a file can never be written outside the photo folder.
                    val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                    when {
                        entry.name == DATA -> backup = json.decodeFromString(Backup.serializer(), zip.readBytes().decodeToString())
                        entry.name.startsWith(PHOTOS) && name.isNotEmpty() -> File(waiting, name).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            val b = backup ?: throw BadBackup("This is not a RESOLVE backup")
            if (b.version > Backup.VERSION) throw BadBackup("This backup is from a newer version of RESOLVE. Update the app first")
            store.restore(b)
            photos.mkdirs()
            waiting.listFiles()?.forEach { it.copyTo(File(photos, it.name), overwrite = true) }
            Restored(b.savedAt, b.items.size, b.goals.size)
        } catch (e: BadBackup) {
            throw e
        } catch (e: Exception) {
            throw BadBackup("This file could not be read")
        } finally {
            waiting.deleteRecursively()
        }
    }

    companion object {
        const val MIME = "application/zip"
        private const val DATA = "data.json"
        private const val PHOTOS = "photos/"

        fun photoFolder(context: Context) = File(context.filesDir, "photos")
        fun fileName(date: java.time.LocalDate) = "resolve-$date.zip"
    }
}
