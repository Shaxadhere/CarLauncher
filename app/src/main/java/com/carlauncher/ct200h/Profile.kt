package com.carlauncher.ct200h

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The driver's photo: a small square copy, so it stays even if the original is deleted. */
class Profile(private val context: Context) {
    private val file = File(context.filesDir, "profile.jpg")
    var photo by mutableStateOf<ImageBitmap?>(BitmapFactory.decodeFile(file.path)?.asImageBitmap()); private set

    suspend fun set(uri: Uri): Boolean {
        val b = withContext(Dispatchers.IO) { runCatching { load(uri).also { file.outputStream().use { o -> it.compress(Bitmap.CompressFormat.JPEG, 92, o) } } }.getOrNull() } ?: return false
        photo = b.asImageBitmap(); return true
    }

    fun clear() { file.delete(); photo = null }

    private fun load(uri: Uri): Bitmap {
        fun <T> read(f: (java.io.InputStream) -> T): T = context.contentResolver.openInputStream(uri)!!.use(f)
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }; read { BitmapFactory.decodeStream(it, null, size) }
        val shrink = BitmapFactory.Options().apply { inSampleSize = (minOf(size.outWidth, size.outHeight) / 512).coerceAtLeast(1) }
        val b = read { BitmapFactory.decodeStream(it, null, shrink) }!!
        val turn = runCatching { read { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrDefault(1).let { when (it) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f } }
        val side = minOf(b.width, b.height)
        val m = Matrix().apply { postScale(256f / side, 256f / side); postRotate(turn) }
        return Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side, m, true)
    }
}
