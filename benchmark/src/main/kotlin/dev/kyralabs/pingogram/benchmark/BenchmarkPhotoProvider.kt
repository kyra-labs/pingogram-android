package dev.kyralabs.pingogram.benchmark

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator

/**
 * Serves the photo `tools/benchmark/photo_editor.py` pushed ([PHONE_PHOTO]) to the app under test, as an app that
 * shares a picture does. It is read through the shell, which owns it, straight into the reader's pipe: this APK keeps
 * no copy, so the photo is gone from the phone once the script has removed its file.
 */
class BenchmarkPhotoProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri) = JPEG

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ) = MatrixCursor(
        arrayOf(OpenableColumns.DISPLAY_NAME),
    ).apply { addRow(arrayOf(PHONE_PHOTO.substringAfterLast('/'))) }

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor =
        InstrumentationRegistry
            .getInstrumentation()
            // UiAutomator's flags: asking with others would reconnect the UiAutomation it is using.
            .getUiAutomation(Configurator.getInstance().uiAutomationFlags)
            .executeShellCommand("cat $PHONE_PHOTO")

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ) = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0
}

/**
 * Shares the photo with the app under test, as any app may: `ACTION_SEND` to its share target. From this APK, not
 * through the shell as `startActivityAndWait` starts activities: only the provider's own app can grant its URI.
 */
internal fun MacrobenchmarkScope.sharePhoto() {
    check(device.executeShellCommand("ls $PHONE_PHOTO").trim() == PHONE_PHOTO) {
        "No photo on the phone. Run this benchmark with tools/benchmark/photo_editor.py (docs/PERFORMANCE.md §9)."
    }
    val context = InstrumentationRegistry.getInstrumentation().context
    context.startActivity(
        Intent(Intent.ACTION_SEND)
            .setPackage(TARGET_PACKAGE)
            .setType(JPEG)
            .putExtra(Intent.EXTRA_STREAM, Uri.parse("content://${context.packageName}.photo/photo.jpg"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/** Where `tools/benchmark/photo_editor.py` puts the photo: a folder no gallery looks in (its `PHONE_PHOTO`). */
private const val PHONE_PHOTO = "/data/local/tmp/pingogram-benchmark-photo.jpg"

private const val JPEG = "image/jpeg"
