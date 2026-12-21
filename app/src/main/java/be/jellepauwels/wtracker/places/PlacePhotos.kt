package be.jellepauwels.wtracker.places

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Photos of saved places. Each photo is stored in the app (filesDir/places) as a smaller JPEG,
 * so it works offline and does not depend on the gallery. Camera photos also go to the gallery
 * (Pictures/wtracker), so they are not lost when the app is removed.
 */
object PlacePhotos {
    private const val DIR = "places"
    private const val MAX_SIDE = 2048
    private const val QUALITY = 85

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

    fun file(context: Context, name: String) = File(dir(context), name)

    /** A fresh file + content Uri for the camera app to write into. */
    fun cameraTarget(context: Context): Pair<File, Uri> {
        val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "capture.jpg")
        file.delete()
        return file to FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    /** Stores the camera photo in [captured] and copies it to the gallery. Returns the stored name, or null. */
    suspend fun fromCamera(context: Context, captured: File): String? = withContext(Dispatchers.IO) {
        if (!captured.exists() || captured.length() == 0L) return@withContext null
        val name = store(context, { captured.inputStream() })
        runCatching { copyToGallery(context, captured) }
        captured.delete()
        name
    }

    /** Stores a photo picked from the gallery. Returns the stored name, or null. */
    suspend fun fromGallery(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        store(context, { context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("Cannot open $uri") })
    }

    fun delete(context: Context, name: String?) {
        if (name != null) file(context, name).delete()
    }

    /** Loads a stored photo, about [maxSide] pixels on its longest side. Not on the main thread. */
    suspend fun load(context: Context, name: String, maxSide: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = file(context, name)
        if (!file.exists()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
        BitmapFactory.decodeFile(file.path, options)
    }

    /** Reads the photo twice (size, then pixels), turns it upright, makes it smaller and saves it as JPEG. */
    private fun store(context: Context, open: () -> InputStream): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE) }
        var bitmap = open().use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val rotation = open().use { ExifInterface(it).rotationDegrees() }
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height))
        if (rotation != 0 || scale < 1f) {
            val matrix = Matrix().apply {
                postScale(scale, scale)
                postRotate(rotation.toFloat())
            }
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        val name = "${UUID.randomUUID()}.jpg"
        file(context, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        name
    }.getOrNull()

    private fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= maxSide) sample *= 2
        return sample
    }

    private fun ExifInterface.rotationDegrees() = when (getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }

    /** Full-size copy in Pictures/wtracker. Android 10+ only: older versions would need a storage permission. */
    private fun copyToGallery(context: Context, photo: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "wtracker_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/wtracker")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { out -> photo.inputStream().use { it.copyTo(out) } }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }

    /**
     * Shares the photos of [places] through the share menu (Drive, mail, Quick Share, ...).
     * Copies get the name of the place as file name, so they are easy to recognise.
     */
    suspend fun share(context: Context, places: List<be.jellepauwels.wtracker.data.PlaceWithTags>, title: String) {
        val uris = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "share/places")
            dir.deleteRecursively()
            dir.mkdirs()
            val used = HashSet<String>()
            val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT)
            ArrayList(places.mapNotNull { p ->
                val photo = p.place.photo?.let { file(context, it) }?.takeIf { it.exists() } ?: return@mapNotNull null
                val base = p.place.name.ifBlank { date.format(java.util.Date(p.place.createdAt)) }
                    .replace(Regex("""[\/:*?"<>|]"""), "_").take(60)
                var name = "$base.jpg"
                var n = 2
                while (!used.add(name)) name = "$base ($n).jpg".also { n++ }
                val copy = File(dir, name)
                photo.copyTo(copy, overwrite = true)
                FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
            })
        }
        if (uris.isEmpty()) return
        val send = android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, uris)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(send, title))
    }
}
