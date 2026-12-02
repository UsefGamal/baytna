package com.baytna.app.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.ReceiptEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Receipt photos, kept on this phone only: in the app's private storage, never synced, never in backups or the
 * cloud (the app does not allow Android backup either). Photos are shrunk to at most [MAX_SIDE] pixels and saved as
 * JPEG, so a receipt is usually 150-400 KB. A photo is first staged in the cache, then attached once its transaction
 * is saved, so cancelling a new transaction leaves nothing behind.
 */
class ReceiptStore(private val context: Context, private val db: BaytnaDatabase) {
    private val dao = db.currencyDao()
    private val dir: File get() = File(context.filesDir, DIR).apply { mkdirs() }
    private val stagingDir: File get() = File(context.cacheDir, STAGING).apply { mkdirs() }

    fun observe(transactionId: String): Flow<List<ReceiptEntity>> = dao.observeReceipts(transactionId)

    /** Ids of transactions that have at least one receipt on this phone. */
    fun observeTransactionIds(): Flow<Set<String>> = dao.observeTransactionsWithReceipts().map { it.toSet() }

    fun file(receipt: ReceiptEntity): File = File(dir, receipt.fileName)

    /** A file the camera app can write a new photo to, and the content Uri to hand it. */
    fun newCameraTarget(): Pair<Uri, File> {
        val f = File(stagingDir, "camera-${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.receipts", f) to f
    }

    /** Copies a picked or captured image into the staging area, upright and shrunk. Null if it cannot be read. */
    suspend fun stage(source: Uri): File? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val decoded = resolver.openInputStream(source)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching null
            val rotation = resolver.openInputStream(source)?.use { input ->
                when (ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
            val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height))
            val m = Matrix().apply { postScale(scale, scale); postRotate(rotation) }
            val upright = if (scale < 1f || rotation != 0f) Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true) else decoded
            val out = File(stagingDir, "${UUID.randomUUID()}.jpg")
            out.outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            if (upright !== decoded) upright.recycle()
            decoded.recycle()
            out
        }.getOrNull()
    }

    /** Moves staged photos into private storage and links them to [transactionId]. */
    suspend fun attach(transactionId: String, staged: List<File>) = withContext(Dispatchers.IO) {
        staged.forEach { f ->
            if (!f.exists()) return@forEach
            val id = UUID.randomUUID().toString()
            val name = "$id.jpg"
            val target = File(dir, name)
            if (!f.renameTo(target)) { f.copyTo(target, overwrite = true); f.delete() }
            dao.insertReceipt(ReceiptEntity(id, transactionId, name, System.currentTimeMillis()))
        }
    }

    suspend fun remove(receiptId: String) = withContext(Dispatchers.IO) {
        val r = dao.getReceipt(receiptId) ?: return@withContext
        File(dir, r.fileName).delete()
        dao.deleteReceipt(receiptId)
    }

    /** Empties the staging area (photos picked for a transaction that was never saved). */
    fun clearStaging() {
        stagingDir.listFiles()?.forEach { it.delete() }
    }

    companion object {
        private const val DIR = "receipts"
        private const val STAGING = "receipt-staging"
        const val MAX_SIDE = 1600
        private const val QUALITY = 80
    }
}
