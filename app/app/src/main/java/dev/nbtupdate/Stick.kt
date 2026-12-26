package dev.nbtupdate

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The update file for iDrive's Settings > Software update, and how to get in after it. See stick.py. */
data class UpdateFile(val file: File, val name: String, val sha256: String, val access: WifiAccess)

/** A USB stick in the phone. */
data class Drive(val id: String, val name: String)

/** drive: what is plugged in right now. uncoded: the car needs the way around the coding, SRM. file: where the update file
 *  went, to replace it without asking the user for the place again. */
data class StickState(
    val drive: Drive? = null, val writing: Boolean = false, val written: Boolean = false, val trouble: String? = null,
    val uncoded: Boolean = false, val file: Uri? = null,
)

/** The installer's USB_BIN. iDrive looks for UPD and five digits. */
const val UPDATE_FILE = "UPD12345.BIN"

/** Android's own provider for the files on the phone and on what is plugged into it. */
private const val STORAGE = "com.android.externalstorage.documents"

fun findDrive(context: Context): Drive? = context.getSystemService(StorageManager::class.java).storageVolumes
    .firstOrNull { it.isRemovable && it.state == Environment.MEDIA_MOUNTED && it.uuid != null }
    ?.let { Drive(it.uuid!!, it.getDescription(context)) }

/** Android's "save as" page, opened on the stick and with the name filled in. */
fun saveOn(drive: Drive?, name: String): Intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
    .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name).apply {
        if (drive != null) {
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri(STORAGE, "${drive.id}:"))
        }
    }

/** Writes the file where the user said and reads it back. iDrive only looks at the top folder and for this very name. */
suspend fun put(context: Context, update: UpdateFile, target: Uri) = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val drives = context.getSystemService(StorageManager::class.java).storageVolumes.filter { it.isRemovable }.mapNotNull { it.uuid }
    val place = if (target.authority == STORAGE) DocumentsContract.getDocumentId(target) else ""
    if (drives.none { place == "$it:${update.name}" }) {
        // Android has just made it for us, empty. Anything else is the user's and stays.
        val empty = resolver.openFileDescriptor(target, "r")?.use { it.statSize == 0L } == true
        if (empty) DocumentsContract.deleteDocument(resolver, target)
        throw IOException(
            if (place.substringAfterLast(':').substringAfterLast('/') == update.name) {
                tr("файл должен лежать на самой флешке, не в папке и не в памяти телефона",
                    "the file has to be on the USB stick itself, not in a folder and not in the phone's memory")
            } else {
                tr("файл должен называться ${update.name}. Если такой уже есть, выбери его и замени",
                    "the file has to be called ${update.name}. If there is one already, choose it and replace it")
            },
        )
    }
    val descriptor = resolver.openFileDescriptor(target, "rwt") ?: throw IOException(tr("файл не открылся", "the file did not open"))
    descriptor.use {
        FileOutputStream(it.fileDescriptor).use { out ->
            update.file.inputStream().use { source -> source.copyTo(out) }
            out.fd.sync()
        }
    }
    val digest = MessageDigest.getInstance("SHA-256")
    resolver.openFileDescriptor(target, "r")!!.use {
        FileInputStream(it.fileDescriptor).use { source ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = source.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
    }
    if (digest.digest().joinToString("") { "%02x".format(it) } != update.sha256) {
        throw IOException(tr("флешка записала не то, что нужно. Попробуй другую", "the stick did not keep what was written. Try another one"))
    }
}
