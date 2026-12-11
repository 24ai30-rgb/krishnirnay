package com.krishinirnay.core.common

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.krishinirnay.core.gov.launch

/** Android's own share sheet with a file. The farmer chooses where it goes. */
fun Context.shareFile(file: Uri, mimeType: String): Boolean = launch(
    Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType(mimeType).putExtra(Intent.EXTRA_STREAM, file)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", file) },
        null,
    ),
)

fun Context.shareText(text: String): Boolean =
    launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
