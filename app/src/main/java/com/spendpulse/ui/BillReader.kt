package com.spendpulse.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.spendpulse.parser.BillGuess
import com.spendpulse.parser.BillPiece
import com.spendpulse.parser.QuickAddParser
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Reads a full-size bill photo on the phone. The photo is deleted as soon as it has been read. */
internal object BillReader {
    /** The text reader is a one-time download by Google Play services, and it is not on the phone yet. */
    class NotReady : Exception()

    /** Always the same file, so a photo is still found if Android restarted the app behind the camera. */
    private fun photo(ctx: Context) = File(ctx.cacheDir, "scan/bill.jpg")

    /** An empty place for the camera to save into. */
    fun newPhoto(ctx: Context): Uri {
        val file = photo(ctx)
        file.parentFile?.mkdirs()
        file.delete()
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    }

    fun hasPhoto(ctx: Context): Boolean = photo(ctx).length() > 0

    fun clear(ctx: Context) { photo(ctx).delete() }

    private val reader: TextRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /**
     * Asks for the text reader's download. Google only fetches it by itself for Play Store installs,
     * and this app is installed from a link.
     */
    fun prepare(ctx: Context) {
        try {
            ModuleInstall.getClient(ctx)
                .installModules(ModuleInstallRequest.newBuilder().addApi(reader).build())
        } catch (_: Exception) {
        }
    }

    suspend fun isReady(ctx: Context): Boolean = try {
        ModuleInstall.getClient(ctx).areModulesAvailable(reader).await().areModulesAvailable()
    } catch (_: Exception) {
        true // Can't tell on this phone, so let the reader itself try.
    }

    suspend fun read(ctx: Context): BillGuess {
        withTimeoutOrNull(60_000) { while (!isReady(ctx)) delay(1_500) } ?: throw NotReady()
        val picture = withContext(Dispatchers.IO) { upright(photo(ctx)) }
        val text = reader.process(InputImage.fromBitmap(picture, 0)).await()
        val pieces = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            // Clockwise from the text's own top left.
            val c = line.cornerPoints?.takeIf { it.size == 4 } ?: return@mapNotNull null
            BillPiece(
                line.text,
                (c[0].x + c[3].x) / 2f, (c[0].y + c[3].y) / 2f,
                (c[1].x + c[2].x) / 2f, (c[1].y + c[2].y) / 2f,
                hypot((c[3].x - c[0].x).toFloat(), (c[3].y - c[0].y).toFloat())
            )
        }
        return QuickAddParser.parseBill(QuickAddParser.billRows(pieces))
    }

    /** The photo the right way up, shrunk to a size that keeps small print sharp without filling memory. */
    private fun upright(file: File): Bitmap {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        var shrink = 1
        while (maxOf(size.outWidth, size.outHeight) / shrink > 3200) shrink *= 2
        val bmp = checkNotNull(BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = shrink }))
        val turn = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bmp
        }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(turn) }, true)
    }

    private suspend fun <T> Task<T>.await(): T = suspendCoroutine { c ->
        addOnCompleteListener { done ->
            if (done.isSuccessful) c.resume(done.result) else c.resumeWithException(done.exception ?: IllegalStateException())
        }
    }
}
