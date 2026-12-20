package com.hyder.tudu.feature.menu

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

actual fun decodeAvatarImageBitmap(dataUri: String?): ImageBitmap? {
    if (dataUri.isNullOrBlank()) return null
    val commaIdx = dataUri.indexOf(',')
    if (commaIdx < 0 || commaIdx >= dataUri.lastIndex) return null
    val header = dataUri.substring(0, commaIdx)
    if (!header.startsWith("data:image/", ignoreCase = true) || !header.contains(";base64", ignoreCase = true)) {
        return null
    }
    return runCatching {
        val base64Payload = dataUri.substring(commaIdx + 1)
        val bytes = Base64.decode(base64Payload, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}
