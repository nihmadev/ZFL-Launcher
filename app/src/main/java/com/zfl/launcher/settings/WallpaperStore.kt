package com.zfl.launcher.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import androidx.core.content.edit
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Only a downsampled copy survives the picker grant. Never persist the URI or original metadata. */
class WallpaperStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("glass_source", Context.MODE_PRIVATE)
    private val _choice = MutableStateFlow(prefs.getString("source", null))
    val choice: StateFlow<String?> = _choice
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision
    private val _hasCopy = MutableStateFlow(prefs.getBoolean("copy", false))
    val hasCopy: StateFlow<Boolean> = _hasCopy
    @Volatile private var generation = 0L
    private val image by lazy { AtomicFile(File(context.noBackupFilesDir, "glass.jpg")) }

    fun select(source: WallpaperSource) {
        generation++
        prefs.edit { putString("source", source.name) }
        _choice.value = source.name
        _revision.value++
    }

    suspend fun importImage(uri: Uri): Boolean {
        val request = ++generation
        val success = withContext(Dispatchers.IO) {
            runCatching {
                val input = ImageDecoder.createSource(context.contentResolver, uri)
                val bitmap = ImageDecoder.decodeBitmap(input) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val largest = maxOf(info.size.width, info.size.height)
                    if (largest > MAX_SIDE) {
                        val scale = MAX_SIDE.toDouble() / largest
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                }
                synchronized(image) {
                    if (generation != request) return@withContext false
                    val stream = image.startWrite()
                    try {
                        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream))
                        image.finishWrite(stream)
                    } catch (error: Throwable) {
                        image.failWrite(stream)
                        throw error
                    }
                }
            }.isSuccess
        }
        if (success) {
            prefs.edit { putBoolean("copy", true) }
            _hasCopy.value = true
            if (request == generation) select(WallpaperSource.Private)
        }
        return success
    }

    suspend fun deleteImage() {
        if (choice.value == WallpaperSource.Private.name) select(WallpaperSource.Restricted)
        val request = ++generation
        withContext(Dispatchers.IO) {
            synchronized(image) { if (request == generation) image.delete() }
        }
        if (request == generation) {
            prefs.edit { remove("copy") }
            _hasCopy.value = false
        }
    }

    internal fun read(): Bitmap? = synchronized(image) {
        runCatching { image.openRead().use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }

    private companion object {
        const val MAX_SIDE = 1600
    }
}
