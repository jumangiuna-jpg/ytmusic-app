package com.ytmusic.app

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class DownloadHelper(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun getDownloadDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        return File(base, "YTMusic").apply { mkdirs() }
    }

    fun listDownloads(): List<File> {
        return getDownloadDir().listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".m4a") || it.name.endsWith(".mp4") || it.name.endsWith(".webm") || it.name.endsWith(".mp3")) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    suspend fun download(
        url: String,
        fileName: String,
        mimeType: String,
        onProgress: (Int) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()
            val resp = client.newCall(req).execute()
            if (!resp.isSuccessful) return@withContext null
            val body = resp.body ?: return@withContext null
            val total = body.contentLength()
            val file = File(getDownloadDir(), fileName)
            var downloaded = 0L
            body.byteStream().use { input ->
                FileOutputStream(file).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0) {
                            onProgress(((downloaded * 100) / total).toInt())
                        }
                    }
                }
            }
            onProgress(100)

            // Copia visible en Downloads/YTMusic para Android 10+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/YTMusic")
                    }
                    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    uri?.let {
                        context.contentResolver.openOutputStream(it)?.use { out ->
                            file.inputStream().use { inp -> inp.copyTo(out) }
                        }
                    }
                } catch (_: Exception) {}
            }
            file
        } catch (_: Exception) {
            null
        }
    }

    fun saveLyrics(baseName: String, lyrics: String): File {
        val file = File(getDownloadDir(), "$baseName.lrc")
        file.writeText(lyrics)
        return file
    }
}
