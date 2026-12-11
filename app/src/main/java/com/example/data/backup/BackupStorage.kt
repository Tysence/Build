package com.example.data.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AutoBackupRef(
    val uri: Uri?,
    val file: File?,
    val fileName: String
)

object BackupStorage {

    const val MAX_AUTO_BACKUPS = 7
    const val DOWNLOADS_BUILD_LABEL = "Downloads/Build"
    const val DOWNLOADS_BUILD_AUTO_LABEL = "Downloads/Build/auto"
    const val LEGACY_BACKUPS_DIR_NAME = "backups"

    private const val MIME_JSON = "application/json"
    private const val AUTO_PREFIX = "Build-auto-"
    private const val AUTO_SUFFIX = ".json"

    private val REL_PATH_BUILD = "${Environment.DIRECTORY_DOWNLOADS}/Build"
    private val REL_PATH_AUTO = "${Environment.DIRECTORY_DOWNLOADS}/Build/auto"

    private fun formatStamp(nowMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US)
        return fmt.format(Date(nowMs))
    }

    fun exportFileName(nowMs: Long = System.currentTimeMillis()): String =
        "Build-backup-${formatStamp(nowMs)}.json"

    fun preRestoreFileName(nowMs: Long = System.currentTimeMillis()): String =
        "Build-pre-restore-${formatStamp(nowMs)}.json"

    fun autoBackupFileName(nowMs: Long = System.currentTimeMillis()): String =
        "${AUTO_PREFIX}${formatStamp(nowMs)}${AUTO_SUFFIX}"

    fun getLegacyBackupsDir(context: Context): File {
        val external = context.getExternalFilesDir(LEGACY_BACKUPS_DIR_NAME)
        return external ?: File(context.filesDir, LEGACY_BACKUPS_DIR_NAME)
    }

    /**
     * Initial URI hinting the SAF file picker to open `Downloads/Build` on API 26+.
     */
    fun buildDownloadsBuildInitialUri(): Uri =
        DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            "primary:Download/Build"
        )

    /**
     * API 29+: Saves one-tap manual export directly to `Downloads/Build/Build-backup-YYYY-MM-DD-HHmm.json`
     * using `MediaStore.Downloads` with `IS_PENDING` (zero storage permissions).
     */
    fun writeManualExportToDownloads(
        context: Context,
        json: String,
        nowMs: Long = System.currentTimeMillis(),
        overrideDir: File? = null
    ): BackupExportResult {
        val fileName = exportFileName(nowMs)
        if (overrideDir != null) {
            return writeJsonToDirectory(
                dir = overrideDir,
                fileName = fileName,
                folderLabel = DOWNLOADS_BUILD_LABEL,
                json = json,
                nowMs = nowMs
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return writeToMediaStoreDownloads(
                context = context,
                relativePath = REL_PATH_BUILD,
                folderLabel = DOWNLOADS_BUILD_LABEL,
                fileName = fileName,
                json = json
            )
        }
        return BackupExportResult.Error
    }

    /**
     * API 24-28 SAF export: writes UTF-8 JSON to the user-chosen Document URI using mode `"wt"`.
     */
    fun writeExportToUri(
        context: Context,
        uri: Uri,
        json: String
    ): BackupExportResult {
        return runCatching {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: return@runCatching BackupExportResult.Error
            stream.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val displayName = resolveDisplayName(context, uri) ?: exportFileName()
            BackupExportResult.Saved(
                folderLabel = "",
                fileName = displayName,
                uriString = uri.toString()
            )
        }.getOrDefault(BackupExportResult.Error)
    }

    /**
     * Saves a safety copy (`Build-pre-restore-YYYY-MM-DD-HHmm.json`) before applying an import.
     */
    fun writePreRestoreSafetyCopy(
        context: Context,
        json: String,
        nowMs: Long = System.currentTimeMillis(),
        overrideDir: File? = null
    ): BackupExportResult {
        val fileName = preRestoreFileName(nowMs)
        if (overrideDir != null) {
            return writeJsonToDirectory(
                dir = overrideDir,
                fileName = fileName,
                folderLabel = DOWNLOADS_BUILD_LABEL,
                json = json,
                nowMs = nowMs
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return writeToMediaStoreDownloads(
                context = context,
                relativePath = REL_PATH_BUILD,
                folderLabel = DOWNLOADS_BUILD_LABEL,
                fileName = fileName,
                json = json
            )
        }
        return writeJsonToDirectory(
            dir = getLegacyBackupsDir(context),
            fileName = fileName,
            folderLabel = LEGACY_BACKUPS_DIR_NAME,
            json = json,
            nowMs = nowMs
        )
    }

    /**
     * Writes an automatic backup file to `Downloads/Build/auto/` (API 29+) or
     * `getExternalFilesDir("backups")` (API 24-28), keeping only the newest [keepCount] files.
     */
    fun writeAutoBackup(
        context: Context,
        json: String,
        nowMs: Long = System.currentTimeMillis(),
        keepCount: Int = MAX_AUTO_BACKUPS,
        overrideDir: File? = null
    ): BackupExportResult {
        if (overrideDir != null) {
            return writeAutoBackupToDirectory(
                dir = overrideDir,
                json = json,
                nowMs = nowMs,
                keepCount = keepCount
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val result = writeToMediaStoreDownloads(
                context = context,
                relativePath = REL_PATH_AUTO,
                folderLabel = DOWNLOADS_BUILD_AUTO_LABEL,
                fileName = autoBackupFileName(nowMs),
                json = json
            )
            if (result is BackupExportResult.Saved) {
                pruneMediaStoreAutoBackups(context, keepCount)
            }
            return result
        }
        return writeAutoBackupToDirectory(
            dir = getLegacyBackupsDir(context),
            json = json,
            nowMs = nowMs,
            keepCount = keepCount
        )
    }

    /**
     * Pure directory-based auto-backup writer + newest-[keepCount] retention.
     * Used on API 24-28 and in Robolectric/JVM tests.
     */
    fun writeAutoBackupToDirectory(
        dir: File,
        json: String,
        nowMs: Long = System.currentTimeMillis(),
        keepCount: Int = MAX_AUTO_BACKUPS
    ): BackupExportResult {
        val baseName = autoBackupFileName(nowMs)
        val result = writeJsonToDirectory(
            dir = dir,
            fileName = baseName,
            folderLabel = dir.name,
            json = json,
            nowMs = nowMs,
            ensureUniqueName = true
        )
        if (result is BackupExportResult.Saved) {
            pruneDirectoryAutoBackups(dir, keepCount)
        }
        return result
    }

    fun pruneDirectoryAutoBackups(dir: File, keepCount: Int = MAX_AUTO_BACKUPS) {
        val safeKeep = keepCount.coerceAtLeast(1)
        val files = dir.listFiles { f ->
            f.isFile && f.name.startsWith(AUTO_PREFIX) && f.name.endsWith(AUTO_SUFFIX)
        } ?: return
        if (files.size <= safeKeep) return

        val sortedNewestFirst = files.sortedWith(
            compareByDescending<File> { it.lastModified() }
                .thenByDescending { it.name }
        )
        sortedNewestFirst.drop(safeKeep).forEach { oldFile ->
            runCatching { oldFile.delete() }
        }
    }

    fun findLatestAutoBackup(
        context: Context,
        savedUriString: String = "",
        overrideDir: File? = null
    ): AutoBackupRef? {
        if (overrideDir != null) {
            return findLatestAutoBackupInDirectory(overrideDir)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaMatch = queryLatestMediaStoreAutoBackup(context)
            if (mediaMatch != null) return mediaMatch

            if (savedUriString.isNotBlank()) {
                val parsed = runCatching { Uri.parse(savedUriString) }.getOrNull()
                if (parsed != null && canOpenUri(context, parsed)) {
                    return AutoBackupRef(
                        uri = parsed,
                        file = null,
                        fileName = resolveDisplayName(context, parsed) ?: autoBackupFileName()
                    )
                }
            }
            return null
        }
        return findLatestAutoBackupInDirectory(getLegacyBackupsDir(context))
    }

    fun readAutoBackupText(context: Context, ref: AutoBackupRef): String? {
        return runCatching {
            when {
                ref.file != null -> ref.file.takeIf { it.exists() && it.length() > 0L }
                    ?.readText(Charsets.UTF_8)
                ref.uri != null -> context.contentResolver.openInputStream(ref.uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                else -> null
            }
        }.getOrNull()
    }

    fun deleteAllAutoBackups(context: Context, overrideDir: File? = null) {
        if (overrideDir != null) {
            overrideDir.listFiles { f ->
                f.isFile && f.name.startsWith(AUTO_PREFIX) && f.name.endsWith(AUTO_SUFFIX)
            }?.forEach { runCatching { it.delete() } }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            deleteAllMediaStoreAutoBackups(context)
        } else {
            val dir = getLegacyBackupsDir(context)
            dir.listFiles { f ->
                f.isFile && f.name.startsWith(AUTO_PREFIX) && f.name.endsWith(AUTO_SUFFIX)
            }?.forEach { runCatching { it.delete() } }
        }
    }

    private fun findLatestAutoBackupInDirectory(dir: File): AutoBackupRef? {
        val files = dir.listFiles { f ->
            f.isFile && f.length() > 0L && f.name.startsWith(AUTO_PREFIX) && f.name.endsWith(AUTO_SUFFIX)
        } ?: return null
        val newest = files.maxWithOrNull(
            compareBy<File> { it.lastModified() }.thenBy { it.name }
        ) ?: return null
        return AutoBackupRef(
            uri = Uri.fromFile(newest),
            file = newest,
            fileName = newest.name
        )
    }

    private fun writeJsonToDirectory(
        dir: File,
        fileName: String,
        folderLabel: String,
        json: String,
        nowMs: Long,
        ensureUniqueName: Boolean = false
    ): BackupExportResult {
        return runCatching {
            if (!dir.exists()) dir.mkdirs()
            var target = File(dir, fileName)
            if (ensureUniqueName && target.exists()) {
                val stem = fileName.removeSuffix(AUTO_SUFFIX)
                var suffix = 1
                while (target.exists() && suffix < 1000) {
                    target = File(dir, "${stem}-${suffix}${AUTO_SUFFIX}")
                    suffix++
                }
            }
            target.writeText(json, Charsets.UTF_8)
            target.setLastModified(nowMs)
            BackupExportResult.Saved(
                folderLabel = folderLabel,
                fileName = target.name,
                uriString = Uri.fromFile(target).toString()
            )
        }.getOrDefault(BackupExportResult.Error)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeToMediaStoreDownloads(
        context: Context,
        relativePath: String,
        folderLabel: String,
        fileName: String,
        json: String
    ): BackupExportResult {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, MIME_JSON)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val uri = runCatching {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return BackupExportResult.Error

        return try {
            val stream = resolver.openOutputStream(uri, "wt")
                ?: resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Unable to open MediaStore output stream")
            stream.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val publish = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, publish, null, null)
            val actualName = resolveDisplayName(context, uri) ?: fileName
            BackupExportResult.Saved(
                folderLabel = folderLabel,
                fileName = actualName,
                uriString = uri.toString()
            )
        } catch (_: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            BackupExportResult.Error
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryLatestMediaStoreAutoBackup(context: Context): AutoBackupRef? {
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.DATE_MODIFIED,
            MediaStore.Downloads.SIZE
        )
        val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.IS_PENDING} = 0"
        val args = arrayOf("%Build/auto%", "${AUTO_PREFIX}%${AUTO_SUFFIX}")
        val sortOrder = "${MediaStore.Downloads.DATE_MODIFIED} DESC, ${MediaStore.Downloads._ID} DESC"

        return runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                while (cursor.moveToNext()) {
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: autoBackupFileName()
                    val itemUri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    return@use AutoBackupRef(uri = itemUri, file = null, fileName = name)
                }
                null
            }
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun pruneMediaStoreAutoBackups(context: Context, keepCount: Int) {
        val safeKeep = keepCount.coerceAtLeast(1)
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DATE_MODIFIED
        )
        val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.IS_PENDING} = 0"
        val args = arrayOf("%Build/auto%", "${AUTO_PREFIX}%${AUTO_SUFFIX}")
        val sortOrder = "${MediaStore.Downloads.DATE_MODIFIED} DESC, ${MediaStore.Downloads._ID} DESC"

        val toDelete = mutableListOf<Uri>()
        runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                var index = 0
                while (cursor.moveToNext()) {
                    if (index >= safeKeep) {
                        val id = cursor.getLong(idCol)
                        toDelete.add(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id))
                    }
                    index++
                }
            }
        }
        toDelete.forEach { oldUri ->
            runCatching { resolver.delete(oldUri, null, null) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun deleteAllMediaStoreAutoBackups(context: Context) {
        val resolver = context.contentResolver
        val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%Build/auto%", "${AUTO_PREFIX}%${AUTO_SUFFIX}")
        runCatching {
            resolver.delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI, selection, args)
        }
    }

    private fun canOpenUri(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { true } ?: false
    }.getOrDefault(false)

    private fun resolveDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()
}

/**
 * Custom SAF OpenDocument contract that accepts any MIME type (because file managers label `.json`
 * inconsistently) and hints the system picker to open `Downloads/Build` via `EXTRA_INITIAL_URI`.
 */
class OpenBackupDocumentContract : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        val intent = super.createIntent(context, arrayOf("*/*"))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent.putExtra(
                DocumentsContract.EXTRA_INITIAL_URI,
                BackupStorage.buildDownloadsBuildInitialUri()
            )
        }
        return intent
    }
}
