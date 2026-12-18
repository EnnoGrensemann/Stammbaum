package com.stammbaum.app.ui.sheets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.min

@Composable
fun ImageCropDialog(
    sourceBitmap: Bitmap,
    onDismiss: () -> Unit,
    onConfirmCrop: (Bitmap) -> Unit
) {
    val cropBoxSizeDp = 260.dp
    val density = LocalDensity.current
    val cropBoxPx = with(density) { cropBoxSizeDp.toPx() }

    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }

    // Calculate base scale so the shorter side fills the circular crop area
    val baseScale = remember(sourceBitmap, cropBoxPx) {
        val minDim = min(sourceBitmap.width, sourceBitmap.height).toFloat().coerceAtLeast(1f)
        cropBoxPx / minDim
    }

    fun clampPan(candidate: Offset, currentZoom: Float): Offset {
        val displayW = sourceBitmap.width * baseScale * currentZoom
        val displayH = sourceBitmap.height * baseScale * currentZoom
        val maxOffsetX = ((displayW - cropBoxPx) / 2f).coerceAtLeast(0f)
        val maxOffsetY = ((displayH - cropBoxPx) / 2f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxOffsetX, maxOffsetX),
            y = candidate.y.coerceIn(-maxOffsetY, maxOffsetY)
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    text = "Bildausschnitt wählen",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Verschieben & zoomen für den Profil-Ausschnitt",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(cropBoxSizeDp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, panChange, zoomChange, _ ->
                                val newZoom = (zoom * zoomChange).coerceIn(1f, 20f)
                                val newPan = clampPan(pan + panChange, newZoom)
                                zoom = newZoom
                                pan = newPan
                            }
                        }
                ) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "Bildausschnitt",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            }
                    )

                    // Circular crop overlay mask
                    val ringColor = MaterialTheme.colorScheme.primary
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radius = size.minDimension / 2f
                        val overlayPath = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                            addOval(
                                androidx.compose.ui.geometry.Rect(
                                    center.x - radius,
                                    center.y - radius,
                                    center.x + radius,
                                    center.y + radius
                                )
                            )
                        }
                        drawPath(overlayPath, color = Color.Black.copy(alpha = 0.55f))
                        drawCircle(
                            color = ringColor,
                            radius = radius,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Slider(
                    value = zoom,
                    onValueChange = { newZ ->
                        zoom = newZ
                        pan = clampPan(pan, newZ)
                    },
                    valueRange = 1f..20f,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Abbrechen")
                    }
                    Button(
                        onClick = {
                            val cropped = renderCroppedSquareBitmap(
                                source = sourceBitmap,
                                cropBoxPx = cropBoxPx,
                                zoom = zoom,
                                pan = pan
                            )
                            onConfirmCrop(cropped)
                        }
                    ) {
                        Text("Übernehmen")
                    }
                }
            }
        }
    }
}

private fun renderCroppedSquareBitmap(
    source: Bitmap,
    cropBoxPx: Float,
    zoom: Float,
    pan: Offset,
    outputSize: Int = 512
): Bitmap {
    val result = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    val minDim = min(source.width, source.height).toFloat().coerceAtLeast(1f)
    val baseScale = cropBoxPx / minDim
    val totalScaleOnPreview = baseScale * zoom

    val outputFactor = outputSize / cropBoxPx
    val finalScale = totalScaleOnPreview * outputFactor

    val scaledW = source.width * finalScale
    val scaledH = source.height * finalScale
    val left = (outputSize - scaledW) / 2f + pan.x * outputFactor
    val top = (outputSize - scaledH) / 2f + pan.y * outputFactor

    val matrix = android.graphics.Matrix().apply {
        postScale(finalScale, finalScale)
        postTranslate(left, top)
    }
    canvas.drawBitmap(source, matrix, paint)
    return result
}
