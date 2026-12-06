package be.jellepauwels.wtracker.places

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.PlaceWithTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports photos of places to a folder the user picked once (on the phone, or a cloud folder
 * when the cloud app allows it), with one subfolder per tag. Files that are already there are skipped,
 * so exporting again only adds new photos. The app itself needs no internet for this.
 */
object PlaceExport {
    private const val PREFS = "places"
    private const val KEY_FOLDER = "export_folder"

    data class Result(val added: Int, val skipped: Int, val failed: Int)

    /** The remembered folder, if its permission is still there. */
    fun folder(context: Context): Uri? {
        val uri = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_FOLDER, null)?.let(Uri::parse)
            ?: return null
        val granted = context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        return uri.takeIf { granted }
    }

    /** Remembers the folder chosen in the system folder picker (also after a restart of the phone). */
    fun remember(context: Context, uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(uri, flags)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_FOLDER, uri.toString()).apply()
    }

    /**
     * Opens the export folder in the app that owns it (the Files app, or Google Drive).
     * Not every app can show a folder from outside; then the owning app is just opened. False when nothing works.
     */
    fun open(context: Context, tree: Uri): Boolean {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(doc, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(view) }.isSuccess) return true
        val owner = context.packageManager.resolveContentProvider(tree.authority ?: return false, 0)?.packageName ?: return false
        val launch = context.packageManager.getLaunchIntentForPackage(owner)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return false
        return runCatching { context.startActivity(launch) }.isSuccess
    }

    /** A readable name of the folder, e.g. "wtracker" (best effort). */
    fun folderName(context: Context, tree: Uri): String = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: tree.lastPathSegment.orEmpty()

    /** Copies the photos of [places] into [tree]: one subfolder per tag, "zonder tag" without tags. */
    suspend fun export(context: Context, tree: Uri, places: List<PlaceWithTags>): Result = withContext(Dispatchers.IO) {
        val withPhoto = places.filter { it.place.photo != null }
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val names = ExportNames.fileNames(withPhoto.associate { it.place.id to (date.format(Date(it.place.createdAt)) to it.place.name) })
        val noTag = context.getString(R.string.places_export_no_tag)
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        // Per tag folder: its Uri and the names already in it (listed once).
        val folders = HashMap<String, Pair<Uri, MutableSet<String>>?>()
        var added = 0
        var skipped = 0
        var failed = 0
        for (p in withPhoto) {
            val source = PlacePhotos.file(context, p.place.photo!!)
            if (!source.exists()) { failed++; continue }
            val name = names.getValue(p.place.id)
            for (tag in p.tags.ifEmpty { listOf(noTag) }) {
                val folderName = ExportNames.safe(tag)
                val entry = folders.getOrPut(folderName) {
                    runCatching { childFolder(context, tree, root, folderName) }.getOrNull()
                        ?.let { it to names(context, tree, it).toMutableSet() }
                }
                if (entry == null) { failed++; continue }
                val (folder, existing) = entry
                if (name in existing) { skipped++; continue }
                val ok = runCatching {
                    val file = DocumentsContract.createDocument(context.contentResolver, folder, "image/jpeg", name)!!
                    context.contentResolver.openOutputStream(file)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
                }.isSuccess
                if (ok) { added++; existing.add(name) } else failed++
            }
        }
        Result(added, skipped, failed)
    }

    /** The subfolder [name] of [parent], made when it does not exist yet. */
    private fun childFolder(context: Context, tree: Uri, parent: Uri, name: String): Uri =
        child(context, tree, parent, name)
            ?: DocumentsContract.createDocument(context.contentResolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, name)!!

    /** Names of the children of [parent]. */
    private fun names(context: Context, tree: Uri, parent: Uri): Set<String> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        val result = HashSet<String>()
        context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { c -> while (c.moveToNext()) result.add(c.getString(0)) }
        return result
    }

    /** The child of [parent] called [name], or null. */
    private fun child(context: Context, tree: Uri, parent: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        context.contentResolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        return null
    }
}
