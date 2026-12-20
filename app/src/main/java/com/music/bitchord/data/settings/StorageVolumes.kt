package com.music.bitchord.data.settings

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.util.Locale

enum class StorageTarget {
    INTERNAL,
    SD_CARD,
}

/**
 * Resolves internal vs removable SD card storage paths and MediaStore volumes
 * for BitChord's audio cache and downloads without requiring broad SAF prompts.
 */
object StorageVolumes {

    private const val AUDIO_CACHE_DIR = "audio_cache"
    private const val DOWNLOADS_DIR = "downloads"
    private const val OFFLINE_PACKAGES_DIR = "offline-hls"
    private const val BIT_CHORD_FOLDER = "BitChord"

    /** App-private files directory on a mounted removable SD card, or null if absent. */
    fun sdCardAppFilesDir(context: Context): File? {
        val dirs = context.getExternalFilesDirs(null)
        for (i in 1 until dirs.size) {
            val dir = dirs[i] ?: continue
            val mounted = Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED
            val removable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(true)
            if (mounted && removable) return dir
        }
        return null
    }

    fun isSdCardMounted(context: Context): Boolean = sdCardAppFilesDir(context) != null

    /** Root directory of the mounted removable SD card when exposed, else its app files dir. */
    fun sdCardRootDir(context: Context): File? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val manager = context.getSystemService(StorageManager::class.java)
            val sdRoot = manager?.storageVolumes
                ?.firstOrNull { it.isRemovable && !it.isPrimary && it.state == Environment.MEDIA_MOUNTED }
                ?.directory
            if (sdRoot != null) return sdRoot
        }
        val appDir = sdCardAppFilesDir(context) ?: return null
        // Typical layout: /storage/<UUID>/Android/data/<package>/files -> climb 4 levels to <UUID>.
        val candidate = appDir.parentFile?.parentFile?.parentFile?.parentFile
        return candidate?.takeIf { it.exists() } ?: appDir
    }

    fun audioCacheDir(context: Context, target: StorageTarget): File {
        if (target == StorageTarget.SD_CARD) {
            sdCardAppFilesDir(context)?.let { return File(it, AUDIO_CACHE_DIR) }
        }
        return internalAudioCacheDir(context)
    }

    fun internalAudioCacheDir(context: Context): File = File(context.noBackupFilesDir, AUDIO_CACHE_DIR)

    fun sdAudioCacheDir(context: Context): File? = sdCardAppFilesDir(context)?.let { File(it, AUDIO_CACHE_DIR) }

    fun privateDownloadsDir(context: Context, target: StorageTarget): File {
        val base = if (target == StorageTarget.SD_CARD) sdCardAppFilesDir(context) ?: context.filesDir else context.filesDir
        return File(base, DOWNLOADS_DIR)
    }

    fun offlinePackagesDir(context: Context, target: StorageTarget): File {
        val base = if (target == StorageTarget.SD_CARD) sdCardAppFilesDir(context) ?: context.filesDir else context.filesDir
        return File(base, OFFLINE_PACKAGES_DIR)
    }

    fun internalOfflinePackagesDir(context: Context): File = File(context.filesDir, OFFLINE_PACKAGES_DIR)

    fun sdOfflinePackagesDir(context: Context): File? = sdCardAppFilesDir(context)?.let { File(it, OFFLINE_PACKAGES_DIR) }

    @RequiresApi(Build.VERSION_CODES.Q)
    fun sdCardMediaStoreVolume(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val manager = context.getSystemService(StorageManager::class.java)
            val sdName = manager?.storageVolumes
                ?.firstOrNull { it.isRemovable && !it.isPrimary && it.state == Environment.MEDIA_MOUNTED }
                ?.mediaStoreVolumeName
            if (!sdName.isNullOrBlank()) return sdName
        }
        if (!isSdCardMounted(context)) return null
        val volumes = runCatching { MediaStore.getExternalVolumeNames(context) }.getOrNull().orEmpty()
        return volumes.firstOrNull { it != MediaStore.VOLUME_EXTERNAL_PRIMARY }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    fun downloadCollectionUri(context: Context, target: StorageTarget): Uri {
        if (target == StorageTarget.SD_CARD) {
            sdCardMediaStoreVolume(context)?.let { vol ->
                return MediaStore.Audio.Media.getContentUri(vol)
            }
        }
        return MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    @Suppress("DEPRECATION")
    fun legacyMusicDir(context: Context, target: StorageTarget): File {
        val root = if (target == StorageTarget.SD_CARD) {
            sdCardRootDir(context) ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        }
        val musicRoot = if (root.name.equals(Environment.DIRECTORY_MUSIC, ignoreCase = true)) {
            root
        } else {
            File(root, Environment.DIRECTORY_MUSIC)
        }
        return File(musicRoot, BIT_CHORD_FOLDER)
    }

    fun downloadFreeSpacePath(context: Context, target: StorageTarget, exported: Boolean): String {
        if (target == StorageTarget.SD_CARD) {
            val path = if (exported) sdCardRootDir(context)?.path else sdCardAppFilesDir(context)?.path
            if (path != null) return path
        }
        return if (exported) {
            @Suppress("DEPRECATION")
            Environment.getExternalStorageDirectory().path
        } else {
            context.filesDir.path
        }
    }

    fun availableBytes(context: Context, target: StorageTarget): Long? {
        val path = when (target) {
            StorageTarget.INTERNAL -> context.noBackupFilesDir.path
            StorageTarget.SD_CARD -> (sdCardRootDir(context) ?: sdCardAppFilesDir(context))?.path ?: return null
        }
        return runCatching { StatFs(path).availableBytes }.getOrNull()
    }

    fun formatFreeBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            "%.1f GB".format(Locale.ROOT, mb / 1024.0)
        } else {
            "%.0f MB".format(Locale.ROOT, mb)
        }
    }
}
