package com.heyvye.hgmini

import android.content.Context
import android.content.Intent
import android.widget.Toast

/** Android Sharesheet chooser carrying the official drama link as plain text. */
internal fun dramaShareChooser(title: String, url: String): Intent {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, url)
    }
    return Intent.createChooser(send, "分享到")
}

internal fun shareDrama(context: Context, title: String, url: String) {
    try {
        context.startActivity(dramaShareChooser(title, url))
    } catch (_: Exception) {
        Toast.makeText(context, "没有可用的分享应用", Toast.LENGTH_SHORT).show()
    }
}
