package com.novapixelstudios.resolve

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.novapixelstudios.resolve.data.Backups
import com.novapixelstudios.resolve.data.Now
import com.novapixelstudios.resolve.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Writes a backup into the folder the user picked, once a week.
 *
 * It runs when the app is used and not on a timer of its own: a week in which the app was never opened has nothing new to save.
 */
class Weekly(private val context: Context, private val settings: SettingsStore, private val now: Now, private val backups: () -> Backups) {
    suspend fun ifDue() {
        val s = settings.now
        if (s.backupFolder == null || now.ms() - s.lastBackup < WEEK) return
        // The folder was removed, or this is a new phone. Then it is off again, and Settings says so.
        if (!save()) settings.update { it.copy(backupFolder = null) }
    }

    suspend fun save(): Boolean = withContext(Dispatchers.IO) {
        val tree = settings.now.backupFolder?.toUri() ?: return@withContext false
        runCatching {
            val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val file = checkNotNull(DocumentsContract.createDocument(context.contentResolver, folder, Backups.MIME, Backups.fileName(now.today())))
            checkNotNull(context.contentResolver.openOutputStream(file)).use { backups().save(it) }
            settings.update { it.copy(lastBackup = now.ms()) }
        }.isSuccess
    }

    private companion object {
        const val WEEK = 7 * 24 * 60 * 60 * 1000L
    }
}
