package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.example.ui.theme.DeepPlumSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private object DrawableBitmapCache {
    val bitmaps = ConcurrentHashMap<Int, ImageBitmap>()
}

@Composable
fun AsyncDrawableImage(
    @DrawableRes resId: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderColor: Color = DeepPlumSurface
) {
    val context = LocalContext.current
    val cached = DrawableBitmapCache.bitmaps[resId]

    val imageBitmap by produceState<ImageBitmap?>(initialValue = cached, resId) {
        if (value == null) {
            val decoded = withContext(Dispatchers.IO) {
                DrawableBitmapCache.bitmaps[resId] ?: BitmapFactory.decodeResource(
                    context.resources,
                    resId
                )?.asImageBitmap()?.also { bmp ->
                    DrawableBitmapCache.bitmaps[resId] = bmp
                }
            }
            value = decoded
        }
    }

    val bmp = imageBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale
        )
    } else {
        Box(modifier = modifier.background(placeholderColor))
    }
}
