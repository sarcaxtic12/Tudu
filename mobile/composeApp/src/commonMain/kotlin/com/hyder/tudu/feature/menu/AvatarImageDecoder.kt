package com.hyder.tudu.feature.menu

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Decodes a base64 `data:image/...;base64,...` URI into a Compose [ImageBitmap],
 * returning `null` if unavailable or invalid so callers render the monogram fallback cleanly.
 */
expect fun decodeAvatarImageBitmap(dataUri: String?): ImageBitmap?
