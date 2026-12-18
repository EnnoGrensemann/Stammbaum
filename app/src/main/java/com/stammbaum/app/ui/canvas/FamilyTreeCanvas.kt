package com.stammbaum.app.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.domain.AutoLayoutEngine
import com.stammbaum.app.domain.RelationshipResolver
import java.io.File
import kotlin.math.roundToInt

@Composable
fun FamilyTreeCanvas(
    persons: List<PersonEntity>,
    relationships: List<RelationshipEntity>,
    selectedPersonId: String?,
    scale: Float,
    panOffset: Offset,
    onTransformChange: (newScale: Float, newPan: Offset) -> Unit,
    onCanvasSizeChanged: (IntSize) -> Unit,
    onPersonClick: (PersonEntity) -> Unit,
    onPersonDragEnd: (personId: String, newX: Float, newY: Float) -> Unit,
    portraitFileProvider: (String?) -> File?,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val cardWidthPx = with(density) { AutoLayoutEngine.CARD_WIDTH.dp.toPx() }
    val cardHeightPx = with(density) { AutoLayoutEngine.CARD_HEIGHT.dp.toPx() }

    // Track in-flight drag deltas per person so dragging feels 60fps smooth
    var activeDragPersonId by remember { mutableStateOf<String?>(null) }
    var activeDragDeltaX by remember { mutableFloatStateOf(0f) }
    var activeDragDeltaY by remember { mutableFloatStateOf(0f) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val gridDotColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged(onCanvasSizeChanged)
            .pointerInput(scale, panOffset) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val oldScale = scale
                    val newScale = (oldScale * zoom).coerceIn(0.25f, 2.5f)
                    val factor = newScale / oldScale
                    val newPan = Offset(
                        x = centroid.x - (centroid.x - panOffset.x) * factor + pan.x,
                        y = centroid.y - (centroid.y - panOffset.y) * factor + pan.y
                    )
                    onTransformChange(newScale, newPan)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        val targetScale = if (scale < 1.2f) 1.4f else 1.0f
                        val factor = targetScale / scale
                        val newPan = Offset(
                            x = tapOffset.x - (tapOffset.x - panOffset.x) * factor,
                            y = tapOffset.y - (tapOffset.y - panOffset.y) * factor
                        )
                        onTransformChange(targetScale, newPan)
                    }
                )
            }
    ) {
        // Subtle dot-grid background for spatial orientation
        Canvas(modifier = Modifier.fillMaxSize()) {
            val spacing = 44.dp.toPx() * scale
            if (spacing >= 12f) {
                val startX = ((panOffset.x % spacing) + spacing) % spacing
                val startY = ((panOffset.y % spacing) + spacing) % spacing
                var x = startX
                while (x < size.width) {
                    var y = startY
                    while (y < size.height) {
                        drawCircle(
                            color = gridDotColor,
                            radius = (1.5f * scale).coerceIn(1f, 2.5f),
                            center = Offset(x, y)
                        )
                        y += spacing
                    }
                    x += spacing
                }
            }
        }

        // World-space container
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = panOffset.x
                    translationY = panOffset.y
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                }
        ) {
            val personMap = persons.associateBy { it.id }

            fun effectivePosDp(p: PersonEntity): Pair<Float, Float> {
                return if (p.id == activeDragPersonId) {
                    Pair(
                        p.posX + activeDragDeltaX / density.density,
                        p.posY + activeDragDeltaY / density.density
                    )
                } else {
                    Pair(p.posX, p.posY)
                }
            }

            // Connection lines layer
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                val fineDash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)

                for (rel in relationships) {
                    val from = personMap[rel.fromPersonId] ?: continue
                    val to = personMap[rel.toPersonId] ?: continue
                    val (fxDp, fyDp) = effectivePosDp(from)
                    val (txDp, tyDp) = effectivePosDp(to)

                    val fx = fxDp * density.density
                    val fy = fyDp * density.density
                    val tx = txDp * density.density
                    val ty = tyDp * density.density

                    when (rel.type) {
                        RelationshipType.PARTNERSHIP -> {
                            val sub = PartnershipSubType.fromName(rel.subType)
                            val y1 = fy + cardHeightPx / 2f
                            val y2 = ty + cardHeightPx / 2f
                            val x1 = if (fx <= tx) fx + cardWidthPx else fx
                            val x2 = if (fx <= tx) tx else tx + cardWidthPx
                            val midX = (x1 + x2) / 2f
                            val path = Path().apply {
                                moveTo(x1, y1)
                                cubicTo(midX, y1, midX, y2, x2, y2)
                            }
                            drawPath(
                                path = path,
                                color = if (sub.isFormer) errorColor.copy(alpha = 0.7f) else primaryColor,
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = if (sub.isFormer) dashEffect else null
                                )
                            )
                        }

                        RelationshipType.PARENT_CHILD -> {
                            val startX = fx + cardWidthPx / 2f
                            val startY = fy + cardHeightPx
                            val endX = tx + cardWidthPx / 2f
                            val endY = ty
                            val midY = (startY + endY) / 2f

                            val path = Path().apply {
                                moveTo(startX, startY)
                                cubicTo(
                                    startX, midY,
                                    endX, midY,
                                    endX, endY
                                )
                            }
                            drawPath(
                                path = path,
                                color = outlineColor,
                                style = Stroke(
                                    width = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            )
                        }

                        RelationshipType.EXTENDED -> {
                            val startX = fx + cardWidthPx / 2f
                            val startY = fy + cardHeightPx / 2f
                            val endX = tx + cardWidthPx / 2f
                            val endY = ty + cardHeightPx / 2f
                            drawLine(
                                color = tertiaryColor.copy(alpha = 0.75f),
                                start = Offset(startX, startY),
                                end = Offset(endX, endY),
                                strokeWidth = 2.dp.toPx(),
                                pathEffect = fineDash,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }

            // Extended relationship pill labels
            for (rel in relationships) {
                if (rel.type != RelationshipType.EXTENDED) continue
                val from = personMap[rel.fromPersonId] ?: continue
                val to = personMap[rel.toPersonId] ?: continue
                val (fxDp, fyDp) = effectivePosDp(from)
                val (txDp, tyDp) = effectivePosDp(to)
                val midXDp = (fxDp + txDp) / 2f + AutoLayoutEngine.CARD_WIDTH / 2f - 45f
                val midYDp = (fyDp + tyDp) / 2f + AutoLayoutEngine.CARD_HEIGHT / 2f - 12f
                val label = RelationshipResolver.formatExtendedLabel(rel, to.gender, isOtherTheDescribedTarget = true)

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    tonalElevation = 2.dp,
                    modifier = Modifier.offset {
                        IntOffset(
                            (midXDp * density.density).roundToInt(),
                            (midYDp * density.density).roundToInt()
                        )
                    }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Person cards
            for (person in persons) {
                val (pxDp, pyDp) = effectivePosDp(person)
                val isSelected = person.id == selectedPersonId
                val portraitFile = portraitFileProvider(person.photoPath)

                PersonNodeCard(
                    person = person,
                    portraitFile = portraitFile,
                    isSelected = isSelected,
                    onClick = { onPersonClick(person) },
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (pxDp * density.density).roundToInt(),
                                (pyDp * density.density).roundToInt()
                            )
                        }
                        .size(
                            width = AutoLayoutEngine.CARD_WIDTH.dp,
                            height = AutoLayoutEngine.CARD_HEIGHT.dp
                        )
                        .pointerInput(person.id) {
                            detectDragGestures(
                                onDragStart = {
                                    activeDragPersonId = person.id
                                    activeDragDeltaX = 0f
                                    activeDragDeltaY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    activeDragDeltaX += dragAmount.x
                                    activeDragDeltaY += dragAmount.y
                                },
                                onDragEnd = {
                                    val newXDp = person.posX + activeDragDeltaX / density.density
                                    val newYDp = person.posY + activeDragDeltaY / density.density
                                    activeDragPersonId = null
                                    activeDragDeltaX = 0f
                                    activeDragDeltaY = 0f
                                    onPersonDragEnd(person.id, newXDp, newYDp)
                                },
                                onDragCancel = {
                                    activeDragPersonId = null
                                    activeDragDeltaX = 0f
                                    activeDragDeltaY = 0f
                                }
                            )
                        }
                )
            }
        }
    }
}

@Composable
private fun PersonNodeCard(
    person: PersonEntity,
    portraitFile: File?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        tonalElevation = if (isSelected) 6.dp else 2.dp,
        shadowElevation = if (isSelected) 6.dp else 2.dp,
        modifier = modifier.border(
            width = if (isSelected) 2.dp else 1.dp,
            color = borderColor,
            shape = RoundedCornerShape(18.dp)
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            PersonAvatar(
                person = person,
                portraitFile = portraitFile,
                sizeDp = 52
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = person.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!person.birthName.isNullOrBlank()) {
                    Text(
                        text = "geb. ${person.birthName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (person.displayLifeSpan.isNotEmpty()) {
                    Text(
                        text = person.displayLifeSpan,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PersonAvatar(
    person: PersonEntity,
    portraitFile: File?,
    sizeDp: Int,
    modifier: Modifier = Modifier
) {
    if (portraitFile != null) {
        AsyncImage(
            model = portraitFile,
            contentDescription = person.fullName,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
    } else {
        val initials = buildString {
            person.firstName.trim().firstOrNull()?.let { append(it.uppercaseChar()) }
            person.lastName.trim().firstOrNull()?.let { append(it.uppercaseChar()) }
        }.ifEmpty { "?" }

        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Text(
                text = initials,
                style = if (sizeDp >= 64) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
