package com.example.dupelicate

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlin.math.roundToInt

// Every look is shown in a 4:5 frame (width / height)
const val FRAME_ASPECT = 0.8f

// The part of the original photo that is visible
data class PhotoCrop(val x: Float, val y: Float, val w: Float, val h: Float)

fun computeCrop(imageAspect: Float, zoom: Float, panX: Float, panY: Float): PhotoCrop {
    // The biggest region with the frame's shape that fits inside the photo
    val baseW: Float
    val baseH: Float
    if (imageAspect > FRAME_ASPECT) {
        baseH = 1f
        baseW = FRAME_ASPECT / imageAspect
    } else {
        baseW = 1f
        baseH = imageAspect / FRAME_ASPECT
    }
    // Zooming in shrinks the visible region, and panning slides it around
    val visW = baseW / zoom
    val visH = baseH / zoom
    return PhotoCrop(x = panX * (1f - visW), y = panY * (1f - visH), w = visW, h = visH)
}

// The Cloudinary link for the positioned photo. The original photo is kept untouched.
fun positionedUrl(url: String, crop: PhotoCrop): String {
    if (crop.w >= 0.999f && crop.h >= 0.999f) return url
    return croppedUrl(
        url,
        crop.x.coerceIn(0f, 0.998f),
        crop.y.coerceIn(0f, 0.998f),
        crop.w.coerceAtMost(0.999f),
        crop.h.coerceAtMost(0.999f)
    )
}

// Drag the photo to move it and use the slider to zoom. Reports the result through onCropChange.
@Composable
fun PhotoPositioner(photo: Any, onCropChange: (PhotoCrop) -> Unit) {
    var imageAspect by remember(photo) { mutableStateOf(0.75f) }
    var zoom by remember(photo) { mutableStateOf(1f) }
    var panX by remember(photo) { mutableStateOf(0.5f) }
    var panY by remember(photo) { mutableStateOf(0.5f) }
    var frame by remember { mutableStateOf(IntSize(1, 1)) }
    val density = LocalDensity.current

    val crop = computeCrop(imageAspect, zoom, panX, panY)
    LaunchedEffect(crop) { onCropChange(crop) }

    Column {
        Text(stringResource(R.string.position_hint))
        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(FRAME_ASPECT)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.LightGray)
                .onSizeChanged { frame = it }
                .pointerInput(imageAspect, zoom, frame) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val rangeX = 1f - crop.w
                        val rangeY = 1f - crop.h
                        if (rangeX > 0.001f) {
                            panX = (panX - (drag.x / frame.width) * crop.w / rangeX).coerceIn(0f, 1f)
                        }
                        if (rangeY > 0.001f) {
                            panY = (panY - (drag.y / frame.height) * crop.h / rangeY).coerceIn(0f, 1f)
                        }
                    }
                }
        ) {
            if (frame.width > 1 && frame.height > 1) {
                val imageWidthPx = frame.width / crop.w
                val imageHeightPx = frame.height / crop.h
                AsyncImage(
                    model = photo,
                    contentDescription = stringResource(R.string.position_photo),
                    contentScale = ContentScale.FillBounds,
                    onSuccess = { state ->
                        val size = state.painter.intrinsicSize
                        if (size.width > 0f && size.height > 0f) imageAspect = size.width / size.height
                    },
                    modifier = Modifier
                        .requiredSize(
                            width = with(density) { imageWidthPx.toDp() },
                            height = with(density) { imageHeightPx.toDp() }
                        )
                        .offset {
                            IntOffset(
                                (-crop.x * imageWidthPx).roundToInt(),
                                (-crop.y * imageHeightPx).roundToInt()
                            )
                        }
                )
            }
        }

        Slider(
            value = zoom,
            onValueChange = { zoom = it },
            valueRange = 1f..3f
        )
    }
}
