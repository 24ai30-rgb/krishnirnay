package com.krishinirnay.core.photo

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

/** [camera] is false when the phone has no camera app to open. */
class PhotoPicker(val camera: () -> Boolean, val gallery: () -> Unit)

/** The phone's own camera app and photo picker: neither needs a permission. */
@Composable
fun rememberPhotoPicker(onPhoto: (Uri) -> Unit): PhotoPicker {
    val context = LocalContext.current
    // Saveable: the camera app may push this one out of memory on a small phone.
    var target by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) target?.let(onPhoto) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(onPhoto) }
    return PhotoPicker(
        camera = {
            val uri = sharedFile(context, "photo_${System.currentTimeMillis()}.jpg").also { target = it }
            runCatching { camera.launch(uri) }.isSuccess
        },
        gallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
}

/** A cache file other apps may read or write through a link. Files older than a day are cleared on the way. */
fun sharedFile(context: Context, name: String): Uri = uriFor(context, newSharedFile(context, name))

fun newSharedFile(context: Context, name: String): File {
    val folder = File(context.cacheDir, "shared").apply { mkdirs() }
    folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3_600_000L }?.forEach { it.delete() }
    return File(folder, name)
}

fun uriFor(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
