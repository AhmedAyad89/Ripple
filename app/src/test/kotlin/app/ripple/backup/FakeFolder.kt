package app.ripple.backup

import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import org.robolectric.Robolectric

/** A folder of another app, as Android's file picker hands it over. */
class FakeFolder : DocumentsProvider() {
    private val files: File = Files.createTempDirectory("folder").toFile()

    /** As when it was deleted, or the app it belongs to was removed. */
    var isGone = false

    /** As when there is no room left: what is written ends in an error. */
    var isFull = false

    val tree: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT)

    fun names(): List<String> = files.list()!!.sorted()

    fun file(name: String) = File(files, name)

    override fun onCreate() = true

    override fun isChildDocument(parentDocumentId: String, documentId: String) = true

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        if (isGone) throw FileNotFoundException("Gone")
        // Like Android's own, which never writes over a file that is there.
        val name = generateSequence(0) { it + 1 }
            .map { if (it == 0) displayName else displayName.replace(".zip", " ($it).zip") }
            .first { !file(it).exists() }
        file(name).createNewFile()
        return name
    }

    override fun deleteDocument(documentId: String) {
        if (isGone || !file(documentId).delete()) throw FileNotFoundException("Gone")
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        // Reading only makes every write fail, as a full disk does.
        val access = if (isFull) "r" else mode
        return ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(access))
    }

    override fun queryDocument(documentId: String, projection: Array<String>?): Cursor {
        if (documentId != ROOT && !file(documentId).exists()) throw FileNotFoundException("Gone")
        return MatrixCursor(arrayOf(Document.COLUMN_DISPLAY_NAME)).apply { addRow(arrayOf("Ripple")) }
    }

    override fun queryRoots(projection: Array<String>?): Cursor = throw UnsupportedOperationException()

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<String>?, sortOrder: String?): Cursor =
        throw UnsupportedOperationException()

    companion object {
        private const val AUTHORITY = "made.up.files"
        private const val ROOT = "folder"

        fun setUp(): FakeFolder {
            val info = ProviderInfo().apply {
                authority = AUTHORITY
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
                writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
            }
            return Robolectric.buildContentProvider(FakeFolder::class.java).create(info).get()
        }
    }
}
