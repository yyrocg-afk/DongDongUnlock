package com.dongdong.unlock

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

/**
 * 1.7.4 (003): the media library lives on ordinary storage and the scanner walks it with [File],
 * so the SAF folder picker's tree URI is converted back to a real path. Only the external storage
 * provider is understood; anything else resolves to null and the page asks for another folder.
 */
internal object MediaRootPicker {
    /** Result code handed to [Activity.onActivityResult]; the wizard and the media page share it. */
    const val REQUEST = 1002

    private const val AUTHORITY = "com.android.externalstorage.documents"

    /** Opens the platform picker on [currentRoot] (or the storage root when it is not eligible). */
    fun launch(activity: Activity, currentRoot: File) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            treeIdFor(currentRoot)?.let { id ->
                runCatching {
                    putExtra(
                        DocumentsContract.EXTRA_INITIAL_URI,
                        DocumentsContract.buildTreeDocumentUri(AUTHORITY, id),
                    )
                }
            }
        }
        @Suppress("DEPRECATION")
        activity.startActivityForResult(intent, REQUEST)
    }

    /** The filesystem folder behind a picked tree, or null when it is not plain storage. */
    fun resolve(treeUri: Uri): File? {
        val id = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val parts = splitTreeId(id) ?: return null
        val base = if (parts.first == "primary") {
            Environment.getExternalStorageDirectory()
        } else {
            File("/storage", parts.first)
        }
        return File(base, parts.second)
    }

    /**
     * Splits a tree document id: "primary:ES-DE/downloaded_media" -> ("primary",
     * "ES-DE/downloaded_media"). A bare volume ("primary:") means the storage root, which the
     * media library must not use, so it is rejected.
     */
    internal fun splitTreeId(id: String): Pair<String, String>? {
        val separator = id.indexOf(':')
        if (separator <= 0 || separator >= id.length - 1) return null
        val volume = id.substring(0, separator)
        val relative = id.substring(separator + 1).trim('/')
        if (volume.isEmpty() || relative.isEmpty()) return null
        return volume to relative
    }

    private fun treeIdFor(file: File): String? {
        val storageRoot = Environment.getExternalStorageDirectory().absolutePath + "/"
        val path = file.absolutePath + "/"
        if (!path.startsWith(storageRoot)) return null
        val relative = path.removePrefix(storageRoot).trim('/')
        return if (relative.isEmpty()) null else "primary:$relative"
    }
}
