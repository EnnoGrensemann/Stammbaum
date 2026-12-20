package com.stammbaum.app.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.CanvasViewMode
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.domain.AutoLayoutEngine
import com.stammbaum.app.domain.MindmapEdge
import com.stammbaum.app.domain.RelationshipResolver
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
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
    portraitFileProvider: (String?) -> File?,
    modifier: Modifier = Modifier,
    viewMode: CanvasViewMode = CanvasViewMode.TREE,
    mindmapEdges: List<MindmapEdge> = emptyList(),
    showAllExtendedLines: Boolean = false,
    focusPersonId: String? = null,
    selectedEdge: MindmapEdge? = null,
    onEdgeClick: (MindmapEdge) -> Unit = {},
    onCanvasTap: () -> Unit = {},
    onPersonLongClick: (PersonEntity) -> Unit = {},
    highlightedPathNodes: Set<String> = emptySet(),
    highlightedPathEdges: Set<Pair<String, String>> = emptySet(),
    pathStartId: String? = null,
    pathEndId: String? = null
) {
    val density = LocalDensity.current
    val cardWidthPx = with(density) { AutoLayoutEngine.CARD_WIDTH.dp.toPx() }
    val cardHeightPx = with(density) { AutoLayoutEngine.CARD_HEIGHT.dp.toPx() }
    val avatarSizePx = with(density) { AutoLayoutEngine.AVATAR_SIZE.dp.toPx() }
    val verticalGapPx = with(density) { AutoLayoutEngine.VERTICAL_GAP.dp.toPx() }

    val currentScale by rememberUpdatedState(scale)
    val currentPanOffset by rememberUpdatedState(panOffset)
    val currentOnTransformChange by rememberUpdatedState(onTransformChange)
    val currentViewMode by rememberUpdatedState(viewMode)
    val currentMindmapEdges by rememberUpdatedState(mindmapEdges)
    val currentPersons by rememberUpdatedState(persons)
    val currentOnEdgeClick by rememberUpdatedState(onEdgeClick)
    val currentOnCanvasTap by rememberUpdatedState(onCanvasTap)

    val backgroundColor = MaterialTheme.colorScheme.background
    val lineColor = MaterialTheme.colorScheme.outline
    val partnerColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val gridDotColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    val branchColors = remember(lineColor, partnerColor, secondaryColor, tertiaryColor) {
        listOf(
            lineColor,
            secondaryColor.copy(alpha = 0.85f),
            tertiaryColor.copy(alpha = 0.85f),
            partnerColor.copy(alpha = 0.75f)
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged(onCanvasSizeChanged)
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val oldScale = currentScale
                    val oldPan = currentPanOffset
                    val newScale = (oldScale * zoom).coerceIn(0.05f, 10f)
                    val factor = newScale / oldScale
                    val newPan = Offset(
                        x = centroid.x - (centroid.x - oldPan.x) * factor + pan.x,
                        y = centroid.y - (centroid.y - oldPan.y) * factor + pan.y
                    )
                    currentOnTransformChange(newScale, newPan)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        if (currentViewMode != CanvasViewMode.TREE && currentMindmapEdges.isNotEmpty()) {
                            val worldX = (tapOffset.x - currentPanOffset.x) / currentScale
                            val worldY = (tapOffset.y - currentPanOffset.y) / currentScale
                            val hitThreshold = (28f * density.density) / currentScale.coerceAtLeast(0.25f)
                            val pMap = currentPersons.associateBy { it.id }

                            var bestEdge: MindmapEdge? = null
                            var bestDist = Float.MAX_VALUE

                            for (edge in currentMindmapEdges) {
                                val from = pMap[edge.fromId] ?: continue
                                val to = pMap[edge.toId] ?: continue
                                val x1 = from.posX * density.density + cardWidthPx / 2f
                                val y1 = from.posY * density.density + avatarSizePx / 2f
                                val x2 = to.posX * density.density + cardWidthPx / 2f
                                val y2 = to.posY * density.density + avatarSizePx / 2f

                                for (step in 1..19) {
                                    val t = step / 20f
                                    val omt = 1f - t
                                    val px: Float
                                    val py: Float
                                    if (currentViewMode == CanvasViewMode.MINDMAP_HORIZONTAL) {
                                        val midX = (x1 + x2) / 2f
                                        px = omt * omt * omt * x1 +
                                            3f * omt * omt * t * midX +
                                            3f * omt * t * t * midX +
                                            t * t * t * x2
                                        py = omt * omt * omt * y1 +
                                            3f * omt * omt * t * y1 +
                                            3f * omt * t * t * y2 +
                                            t * t * t * y2
                                    } else {
                                        val midX = (x1 + x2) / 2f
                                        val midY = (y1 + y2) / 2f
                                        val cx = midX - (y2 - y1) * 0.08f
                                        val cy = midY + (x2 - x1) * 0.08f
                                        px = omt * omt * x1 + 2f * omt * t * cx + t * t * x2
                                        py = omt * omt * y1 + 2f * omt * t * cy + t * t * y2
                                    }
                                    val d = hypot(worldX - px, worldY - py)
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestEdge = edge
                                    }
                                }
                            }

                            if (bestEdge != null && bestDist <= hitThreshold) {
                                currentOnEdgeClick(bestEdge)
                            } else {
                                currentOnCanvasTap()
                            }
                        } else {
                            currentOnCanvasTap()
                        }
                    },
                    onDoubleTap = { tapOffset ->
                        val oldScale = currentScale
                        val oldPan = currentPanOffset
                        val targetScale = if (oldScale < 1.2f) 1.4f else 1.0f
                        val factor = targetScale / oldScale
                        val newPan = Offset(
                            x = tapOffset.x - (tapOffset.x - oldPan.x) * factor,
                            y = tapOffset.y - (tapOffset.y - oldPan.y) * factor
                        )
                        currentOnTransformChange(targetScale, newPan)
                    }
                )
            }
    ) {
        // Subtle dot-grid background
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
                            radius = (1.3f * scale).coerceIn(1f, 2.2f),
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

            if (viewMode == CanvasViewMode.TREE) {
                val firstDegComp = remember(persons, relationships) {
                    AutoLayoutEngine.computeFirstDegreeComponents(persons, relationships)
                }
                val visibleExtended = relationships.filter { rel ->
                    if (rel.type != RelationshipType.EXTENDED) return@filter false
                    val sameFirstDeg = firstDegComp[rel.fromPersonId] != null &&
                        firstDegComp[rel.fromPersonId] == firstDegComp[rel.toPersonId]
                    !sameFirstDeg || showAllExtendedLines
                }

                // Orthogonal T-junction & bus-line routing
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    val fineDash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
                    val strokeWidth = 2.dp.toPx()
                    val partnerStrokeWidth = 2.5.dp.toPx()

                    fun centerX(p: PersonEntity) = p.posX * density.density + cardWidthPx / 2f
                    fun topY(p: PersonEntity) = p.posY * density.density
                    fun avatarCenterY(p: PersonEntity) = topY(p) + avatarSizePx / 2f
                    fun avatarLeftX(p: PersonEntity) = centerX(p) - avatarSizePx / 2f
                    fun avatarRightX(p: PersonEntity) = centerX(p) + avatarSizePx / 2f

                    // 1. Collect partnership pairs and group children by parent-set
                    val partnerPairs = mutableSetOf<Set<String>>()
                    for (rel in relationships) {
                        if (rel.type != RelationshipType.PARTNERSHIP) continue
                        val from = personMap[rel.fromPersonId] ?: continue
                        val to = personMap[rel.toPersonId] ?: continue
                        partnerPairs.add(setOf(from.id, to.id))
                    }

                    val childToParents = mutableMapOf<String, MutableList<String>>()
                    for (rel in relationships) {
                        if (rel.type == RelationshipType.PARENT_CHILD &&
                            rel.fromPersonId in personMap && rel.toPersonId in personMap
                        ) {
                            childToParents.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
                        }
                    }

                    val familyGroups = mutableMapOf<List<String>, MutableList<PersonEntity>>()
                    for ((childId, parentIds) in childToParents) {
                        val child = personMap[childId] ?: continue
                        val key = parentIds.distinct().sorted()
                        familyGroups.getOrPut(key) { mutableListOf() }.add(child)
                    }

                    data class FamilyBusSpec(
                        val stemX: Float,
                        val stemY: Float,
                        val minChildTopY: Float,
                        val busMinX: Float,
                        val busMaxX: Float,
                        val children: List<PersonEntity>,
                        val parentPair: Set<String>?,
                        val implicitParents: Pair<PersonEntity, PersonEntity>?
                    )

                    val busSpecs = mutableListOf<FamilyBusSpec>()
                    for ((_, children) in familyGroups) {
                        val parentIds = childToParents[children.first().id]?.distinct()?.sorted().orEmpty()
                        val parents = parentIds.mapNotNull { personMap[it] }
                        if (parents.isEmpty() || children.isEmpty()) continue

                        var parentPair: Set<String>? = null
                        var implicitParents: Pair<PersonEntity, PersonEntity>? = null
                        val (stemX, stemY) = if (parents.size >= 2) {
                            val p1 = parents[0]
                            val p2 = parents[1]
                            val pair = setOf(p1.id, p2.id)
                            parentPair = pair
                            val midX = (centerX(p1) + centerX(p2)) / 2f
                            val sameRow = abs(p1.posY - p2.posY) < 10f
                            if (sameRow && pair !in partnerPairs) {
                                implicitParents = p1 to p2
                            }
                            val startY = if (sameRow) avatarCenterY(p1) else maxOf(topY(p1), topY(p2)) + cardHeightPx
                            Pair(midX, startY)
                        } else {
                            val p = parents[0]
                            Pair(centerX(p), topY(p) + cardHeightPx - 4.dp.toPx())
                        }

                        val childXs = children.map { centerX(it) }
                        busSpecs.add(
                            FamilyBusSpec(
                                stemX = stemX,
                                stemY = stemY,
                                minChildTopY = children.minOf { topY(it) },
                                busMinX = minOf(stemX, childXs.min()),
                                busMaxX = maxOf(stemX, childXs.max()),
                                children = children,
                                parentPair = parentPair,
                                implicitParents = implicitParents
                            )
                        )
                    }

                    // Sort specs so branch colors are deterministic and R28 can match MARRIED lines to branch colors
                    val sortedBusSpecs = busSpecs.sortedBy { it.busMaxX - it.busMinX }
                    val coupleBranchColor = mutableMapOf<Set<String>, androidx.compose.ui.graphics.Color>()
                    for ((specIndex, spec) in sortedBusSpecs.withIndex()) {
                        val branchColor = branchColors[specIndex % branchColors.size]
                        spec.parentPair?.let { pair ->
                            if (pair !in coupleBranchColor) {
                                coupleBranchColor[pair] = branchColor
                            }
                        }
                    }

                    // Draw partnership horizontal lines at avatar-center height (R28: MARRIED matches branch color)
                    for (rel in relationships) {
                        if (rel.type != RelationshipType.PARTNERSHIP) continue
                        val from = personMap[rel.fromPersonId] ?: continue
                        val to = personMap[rel.toPersonId] ?: continue

                        val left = if (from.posX <= to.posX) from else to
                        val right = if (from.posX <= to.posX) to else from
                        val sub = PartnershipSubType.fromName(rel.subType)

                        val y1 = avatarCenterY(left)
                        val y2 = avatarCenterY(right)
                        val startX = avatarRightX(left)
                        val endX = avatarLeftX(right)

                        val marriedColor = coupleBranchColor[setOf(from.id, to.id)] ?: partnerColor
                        val (pColor, pWidth, pEffect) = when {
                            sub.isFormer -> Triple(errorColor.copy(alpha = 0.7f), 2.dp.toPx(), dashEffect)
                            sub == PartnershipSubType.MARRIED -> Triple(marriedColor, partnerStrokeWidth, null)
                            sub == PartnershipSubType.WIDOWED -> Triple(partnerColor.copy(alpha = 0.75f), 2.dp.toPx(), null)
                            else -> Triple(lineColor.copy(alpha = 0.7f), 2.dp.toPx(), dashEffect)
                        }

                        drawLine(
                            color = pColor,
                            start = Offset(startX, y1),
                            end = Offset(endX, y2),
                            strokeWidth = pWidth,
                            cap = StrokeCap.Round,
                            pathEffect = pEffect
                        )
                    }

                    // Draw implicit dashed lines for non-partner co-parents on same row
                    for (spec in sortedBusSpecs) {
                        val (p1, p2) = spec.implicitParents ?: continue
                        val left = if (p1.posX <= p2.posX) p1 else p2
                        val right = if (p1.posX <= p2.posX) p2 else p1
                        drawLine(
                            color = lineColor.copy(alpha = 0.45f),
                            start = Offset(avatarRightX(left), avatarCenterY(left)),
                            end = Offset(avatarLeftX(right), avatarCenterY(right)),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = fineDash
                        )
                    }

                    data class HSeg(var y: Float, var x1: Float, var x2: Float, val color: androidx.compose.ui.graphics.Color, val familyId: Int)
                    data class VSeg(var x: Float, var y1: Float, var y2: Float, val color: androidx.compose.ui.graphics.Color, val familyId: Int)
                    data class CornerArc(val startX: Float, val startY: Float, val ctrlX: Float, val ctrlY: Float, val endX: Float, val endY: Float, val color: androidx.compose.ui.graphics.Color)

                    val hSegs = mutableListOf<HSeg>()
                    val vSegs = mutableListOf<VSeg>()
                    val cornerArcs = mutableListOf<CornerArc>()

                    val minLineGap = 12.dp.toPx()
                    val cornerRadius = 10.dp.toPx()

                    // R21: Find a clear Y without colliding with parallel horizontal segments (no card avoidance)
                    fun findClearY(desiredY: Float, x1: Float, x2: Float, familyId: Int): Float {
                        val loX = minOf(x1, x2)
                        val hiX = maxOf(x1, x2)
                        fun isClear(cy: Float): Boolean = hSegs.none { h ->
                            h.familyId != familyId &&
                                loX <= h.x2 + 6f && hiX >= h.x1 - 6f &&
                                abs(h.y - cy) < minLineGap
                        }
                        if (isClear(desiredY)) return desiredY
                        for (step in 1..12) {
                            val delta = step * minLineGap
                            if (isClear(desiredY - delta)) return desiredY - delta
                            if (isClear(desiredY + delta)) return desiredY + delta
                        }
                        return desiredY
                    }

                    val laneSpacing = minLineGap
                    val usedLanesByBand = mutableMapOf<Int, MutableList<Pair<Float, Float>>>()
                    for ((specIndex, spec) in sortedBusSpecs.withIndex()) {
                        val branchColor = branchColors[specIndex % branchColors.size]
                        if (spec.minChildTopY <= spec.stemY + 8f) {
                            for (child in spec.children) {
                                val cx = centerX(child)
                                val cy = topY(child)
                                val midX = (spec.stemX + cx) / 2f
                                val entryY = findClearY(cy - 16.dp.toPx(), minOf(midX, cx), maxOf(midX, cx), specIndex)
                                hSegs.add(HSeg(spec.stemY, minOf(spec.stemX, midX), maxOf(spec.stemX, midX), branchColor, specIndex))
                                vSegs.add(VSeg(midX, minOf(spec.stemY, entryY), maxOf(spec.stemY, entryY), branchColor, specIndex))
                                hSegs.add(HSeg(entryY, minOf(midX, cx), maxOf(midX, cx), branchColor, specIndex))
                                vSegs.add(VSeg(cx, minOf(entryY, cy), maxOf(entryY, cy), branchColor, specIndex))
                            }
                            continue
                        }

                        val bandKey = (spec.minChildTopY / 20f).roundToInt()
                        var lane = 0
                        while (true) {
                            val occupied = usedLanesByBand.getOrPut(bandKey * 100 + lane) { mutableListOf() }
                            val overlaps = occupied.any { (a, b) ->
                                spec.busMinX <= b + 8f && spec.busMaxX >= a - 8f
                            }
                            if (!overlaps) {
                                occupied.add(spec.busMinX to spec.busMaxX)
                                break
                            }
                            lane++
                        }

                        val maxBusY = spec.minChildTopY - 10.dp.toPx()
                        val minBusY = spec.stemY + 10.dp.toPx()
                        val rawBusY = spec.minChildTopY - verticalGapPx * 0.30f - lane * laneSpacing
                        val clampedBusY = rawBusY.coerceIn(minOf(minBusY, maxBusY), maxOf(minBusY, maxBusY))
                        val busY = findClearY(clampedBusY, spec.busMinX, spec.busMaxX, specIndex)

                        val busSpan = abs(spec.busMaxX - spec.busMinX)
                        var hLeft = spec.busMinX
                        var hRight = spec.busMaxX
                        var stemEndY = busY

                        // R18: Round outer 90-degree bus corners
                        if (busSpan > 2f) {
                            // Left outer corner at busMinX
                            val leftChild = spec.children.firstOrNull { abs(centerX(it) - spec.busMinX) < 1f }
                            if (abs(spec.stemX - spec.busMinX) < 1f && leftChild == null) {
                                val r = minOf(cornerRadius, busSpan / 2f, abs(busY - spec.stemY) / 2f)
                                if (r > 2f) {
                                    hLeft = spec.busMinX + r
                                    stemEndY = busY - r
                                    cornerArcs.add(CornerArc(spec.busMinX, busY - r, spec.busMinX, busY, spec.busMinX + r, busY, branchColor))
                                }
                            } else if (leftChild != null && abs(spec.stemX - spec.busMinX) >= 1f) {
                                val cy = topY(leftChild)
                                val r = minOf(cornerRadius, busSpan / 2f, abs(cy - busY) / 2f)
                                if (r > 2f) {
                                    hLeft = spec.busMinX + r
                                    cornerArcs.add(CornerArc(spec.busMinX + r, busY, spec.busMinX, busY, spec.busMinX, busY + r, branchColor))
                                }
                            }

                            // Right outer corner at busMaxX
                            val rightChild = spec.children.firstOrNull { abs(centerX(it) - spec.busMaxX) < 1f }
                            if (abs(spec.stemX - spec.busMaxX) < 1f && rightChild == null) {
                                val r = minOf(cornerRadius, busSpan / 2f, abs(busY - spec.stemY) / 2f)
                                if (r > 2f) {
                                    hRight = spec.busMaxX - r
                                    stemEndY = busY - r
                                    cornerArcs.add(CornerArc(spec.busMaxX, busY - r, spec.busMaxX, busY, spec.busMaxX - r, busY, branchColor))
                                }
                            } else if (rightChild != null && abs(spec.stemX - spec.busMaxX) >= 1f) {
                                val cy = topY(rightChild)
                                val r = minOf(cornerRadius, busSpan / 2f, abs(cy - busY) / 2f)
                                if (r > 2f) {
                                    hRight = spec.busMaxX - r
                                    cornerArcs.add(CornerArc(spec.busMaxX - r, busY, spec.busMaxX, busY, spec.busMaxX, busY + r, branchColor))
                                }
                            }

                            if (hRight > hLeft) {
                                hSegs.add(HSeg(busY, hLeft, hRight, branchColor, specIndex))
                            }
                        }

                        vSegs.add(VSeg(spec.stemX, minOf(spec.stemY, stemEndY), maxOf(spec.stemY, stemEndY), branchColor, specIndex))

                        for (child in spec.children) {
                            val cx = centerX(child)
                            val cy = topY(child)
                            var childStartY = busY
                            if (busSpan > 2f) {
                                val isLeftOuter = abs(cx - spec.busMinX) < 1f && abs(spec.stemX - spec.busMinX) >= 1f
                                val isRightOuter = abs(cx - spec.busMaxX) < 1f && abs(spec.stemX - spec.busMaxX) >= 1f
                                if (isLeftOuter || isRightOuter) {
                                    val r = minOf(cornerRadius, busSpan / 2f, abs(cy - busY) / 2f)
                                    if (r > 2f) childStartY = busY + r
                                }
                            }
                            vSegs.add(VSeg(cx, minOf(childStartY, cy), maxOf(childStartY, cy), branchColor, specIndex))
                        }
                    }

                    // R21: Separate parallel vertical segments from different families
                    for (i in vSegs.indices) {
                        val v = vSegs[i]
                        val vTop = minOf(v.y1, v.y2)
                        val vBot = maxOf(v.y1, v.y2)
                        fun isVClear(cx: Float): Boolean {
                            for (j in 0 until i) {
                                val o = vSegs[j]
                                if (o.familyId != v.familyId &&
                                    abs(o.x - cx) < minLineGap &&
                                    vTop < maxOf(o.y1, o.y2) - 4f &&
                                    vBot > minOf(o.y1, o.y2) + 4f
                                ) return false
                            }
                            return true
                        }
                        if (!isVClear(v.x)) {
                            val origX = v.x
                            var newX = origX
                            for (step in 1..6) {
                                val delta = step * minLineGap
                                if (isVClear(origX - delta)) { newX = origX - delta; break }
                                if (isVClear(origX + delta)) { newX = origX + delta; break }
                            }
                            if (newX != origX) {
                                v.x = newX
                                for (h in hSegs) {
                                    if (h.familyId == v.familyId && (abs(h.y - v.y1) < 2f || abs(h.y - v.y2) < 2f)) {
                                        h.x1 = minOf(h.x1, newX)
                                        h.x2 = maxOf(h.x2, newX)
                                    }
                                }
                            }
                        }
                    }

                    // Draw horizontal bus segments
                    for (h in hSegs) {
                        drawLine(
                            color = h.color,
                            start = Offset(h.x1, h.y),
                            end = Offset(h.x2, h.y),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round
                        )
                    }

                    // Draw R18 rounded outer corners
                    for (arc in cornerArcs) {
                        val arcPath = Path().apply {
                            moveTo(arc.startX, arc.startY)
                            quadraticTo(arc.ctrlX, arc.ctrlY, arc.endX, arc.endY)
                        }
                        drawPath(
                            path = arcPath,
                            color = arc.color,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }

                    // Draw vertical segments with bridge-hop arcs over unconnected horizontal crossings
                    val hopR = 6.dp.toPx()
                    for (v in vSegs) {
                        val yTop = minOf(v.y1, v.y2)
                        val yBot = maxOf(v.y1, v.y2)
                        val crossings = hSegs.filter { h ->
                            h.familyId != v.familyId &&
                                v.x > h.x1 + 4f && v.x < h.x2 - 4f &&
                                h.y > yTop + hopR && h.y < yBot - hopR
                        }.map { it.y }.sorted()

                        if (crossings.isEmpty()) {
                            drawLine(
                                color = v.color,
                                start = Offset(v.x, yTop),
                                end = Offset(v.x, yBot),
                                strokeWidth = strokeWidth,
                                cap = StrokeCap.Round
                            )
                        } else {
                            val clusters = mutableListOf<Pair<Float, Float>>()
                            for (hy in crossings) {
                                val last = clusters.lastOrNull()
                                if (last != null && hy - last.second <= hopR * 2.6f) {
                                    clusters[clusters.lastIndex] = last.first to hy
                                } else {
                                    clusters.add(hy to hy)
                                }
                            }
                            val path = Path().apply {
                                moveTo(v.x, yTop)
                                for ((cStart, cEnd) in clusters) {
                                    val topArc = cStart - hopR
                                    val botArc = cEnd + hopR
                                    val r = (botArc - topArc) / 2f
                                    val midY = (topArc + botArc) / 2f
                                    lineTo(v.x, topArc)
                                    arcTo(
                                        rect = androidx.compose.ui.geometry.Rect(
                                            v.x - r,
                                            midY - r,
                                            v.x + r,
                                            midY + r
                                        ),
                                        startAngleDegrees = -90f,
                                        sweepAngleDegrees = 180f,
                                        forceMoveTo = false
                                    )
                                }
                                lineTo(v.x, yBot)
                            }
                            drawPath(
                                path = path,
                                color = v.color,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                        }
                    }

                    // 3. Extended direct relationships as curved arcs routing cleanly above avatars
                    for (rel in visibleExtended) {
                        val from = personMap[rel.fromPersonId] ?: continue
                        val to = personMap[rel.toPersonId] ?: continue
                        val x1 = centerX(from)
                        val y1 = topY(from)
                        val x2 = centerX(to)
                        val y2 = topY(to)
                        val arcLift = (44.dp.toPx() + abs(x2 - x1) * 0.12f).coerceAtMost(110.dp.toPx())
                        val ctrlX = (x1 + x2) / 2f
                        val ctrlY = minOf(y1, y2) - arcLift

                        val arcPath = Path().apply {
                            moveTo(x1, y1)
                            quadraticTo(ctrlX, ctrlY, x2, y2)
                        }
                        drawPath(
                            path = arcPath,
                            color = tertiaryColor.copy(alpha = 0.85f),
                            style = Stroke(
                                width = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                pathEffect = fineDash
                            )
                        )
                    }
                }

                // Extended relationship pill labels at arc apex
                for (rel in visibleExtended) {
                    val from = personMap[rel.fromPersonId] ?: continue
                    val to = personMap[rel.toPersonId] ?: continue
                    val x1Dp = from.posX + AutoLayoutEngine.CARD_WIDTH / 2f
                    val y1Dp = from.posY
                    val x2Dp = to.posX + AutoLayoutEngine.CARD_WIDTH / 2f
                    val y2Dp = to.posY
                    val arcLiftDp = (44f + abs(x2Dp - x1Dp) * 0.12f).coerceAtMost(110f)
                    val ctrlYDp = minOf(y1Dp, y2Dp) - arcLiftDp
                    val apexXDp = (x1Dp + x2Dp) / 2f - 40f
                    val apexYDp = 0.25f * y1Dp + 0.5f * ctrlYDp + 0.25f * y2Dp - 12f
                    val label = RelationshipResolver.formatExtendedLabel(
                        rel,
                        to.gender,
                        isOtherTheDescribedTarget = true
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        tonalElevation = 2.dp,
                        modifier = Modifier.offset {
                            IntOffset(
                                (apexXDp * density.density).roundToInt(),
                                (apexYDp * density.density).roundToInt()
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
            } else {
                // Mindmap modes: organic curved Bezier branches + optional relationship labels
                val hasActivePath = highlightedPathNodes.isNotEmpty()
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    val baseStrokeWidth = 2.2.dp.toPx()

                    fun centerX(p: PersonEntity) = p.posX * density.density + cardWidthPx / 2f
                    fun avatarCenterY(p: PersonEntity) = p.posY * density.density + avatarSizePx / 2f

                    for ((idx, edge) in mindmapEdges.withIndex()) {
                        val from = personMap[edge.fromId] ?: continue
                        val to = personMap[edge.toId] ?: continue
                        val x1 = centerX(from)
                        val y1 = avatarCenterY(from)
                        val x2 = centerX(to)
                        val y2 = avatarCenterY(to)

                        val isOnPath = (edge.fromId to edge.toId) in highlightedPathEdges
                        val isSelectedEdge = selectedEdge != null &&
                            ((selectedEdge.fromId == edge.fromId && selectedEdge.toId == edge.toId) ||
                                (selectedEdge.fromId == edge.toId && selectedEdge.toId == edge.fromId))

                        val baseColor = if (edge.isDashed) {
                            tertiaryColor.copy(alpha = 0.72f)
                        } else {
                            branchColors[idx % branchColors.size]
                        }

                        val color = when {
                            isOnPath || isSelectedEdge -> partnerColor
                            hasActivePath -> baseColor.copy(alpha = 0.14f)
                            else -> baseColor
                        }
                        val width = when {
                            isOnPath -> 4.2.dp.toPx()
                            isSelectedEdge -> 3.8.dp.toPx()
                            else -> baseStrokeWidth
                        }

                        val path = Path().apply {
                            moveTo(x1, y1)
                            if (viewMode == CanvasViewMode.MINDMAP_HORIZONTAL) {
                                val midX = (x1 + x2) / 2f
                                cubicTo(midX, y1, midX, y2, x2, y2)
                            } else {
                                val midX = (x1 + x2) / 2f
                                val midY = (y1 + y2) / 2f
                                val dx = x2 - x1
                                val dy = y2 - y1
                                val curveOffset = 0.08f
                                quadraticTo(
                                    midX - dy * curveOffset,
                                    midY + dx * curveOffset,
                                    x2,
                                    y2
                                )
                            }
                        }

                        if (isOnPath || isSelectedEdge) {
                            drawPath(
                                path = path,
                                color = partnerColor.copy(alpha = 0.25f),
                                style = Stroke(width = width + 5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }

                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(
                                width = width,
                                cap = StrokeCap.Round,
                                pathEffect = if (edge.isDashed && !isOnPath) dashEffect else null
                            )
                        )
                    }
                }

                // Relationship label pills on Focus/Network Mindmap branches (clickable)
                for (edge in mindmapEdges) {
                    val label = edge.label ?: continue
                    val from = personMap[edge.fromId] ?: continue
                    val to = personMap[edge.toId] ?: continue
                    val isOnPath = (edge.fromId to edge.toId) in highlightedPathEdges
                    val pillAlpha = if (hasActivePath && !isOnPath) 0.2f else 1f
                    val x1Dp = from.posX + AutoLayoutEngine.CARD_WIDTH / 2f
                    val y1Dp = from.posY + AutoLayoutEngine.AVATAR_SIZE / 2f
                    val x2Dp = to.posX + AutoLayoutEngine.CARD_WIDTH / 2f
                    val y2Dp = to.posY + AutoLayoutEngine.AVATAR_SIZE / 2f
                    val labelXDp = (x1Dp * 0.42f + x2Dp * 0.58f) - 36f
                    val labelYDp = (y1Dp * 0.42f + y2Dp * 0.58f) - 11f

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isOnPath) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (labelXDp * density.density).roundToInt(),
                                    (labelYDp * density.density).roundToInt()
                                )
                            }
                            .alpha(pillAlpha)
                            .clickable { onEdgeClick(edge) }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOnPath) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Person nodes (Circular Avatar + Centered Name/Dates below)
            val hasActivePath = viewMode != CanvasViewMode.TREE && highlightedPathNodes.isNotEmpty()
            for (person in persons) {
                val isPathEndpoint = viewMode != CanvasViewMode.TREE &&
                    (person.id == pathStartId || person.id == pathEndId)
                val isInPath = viewMode != CanvasViewMode.TREE && person.id in highlightedPathNodes
                val isSelected = person.id == selectedPersonId ||
                    isPathEndpoint ||
                    isInPath ||
                    (viewMode == CanvasViewMode.MINDMAP_FOCUS && person.id == focusPersonId)
                val nodeAlpha = if (hasActivePath && !isInPath && !isPathEndpoint) 0.22f else 1f
                val portraitFile = portraitFileProvider(person.photoPath)

                PersonNodeCard(
                    person = person,
                    portraitFile = portraitFile,
                    isSelected = isSelected,
                    onClick = { onPersonClick(person) },
                    onLongClick = { onPersonLongClick(person) },
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (person.posX * density.density).roundToInt(),
                                (person.posY * density.density).roundToInt()
                            )
                        }
                        .size(
                            width = AutoLayoutEngine.CARD_WIDTH.dp,
                            height = AutoLayoutEngine.CARD_HEIGHT.dp
                        )
                        .alpha(nodeAlpha)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PersonNodeCard(
    person: PersonEntity,
    portraitFile: File?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(AutoLayoutEngine.AVATAR_SIZE.dp)
                .clip(CircleShape)
                .background(
                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
                .border(
                    width = if (isSelected) 3.dp else 2.dp,
                    color = borderColor,
                    shape = CircleShape
                )
        ) {
            PersonAvatar(
                person = person,
                portraitFile = portraitFile,
                sizeDp = (AutoLayoutEngine.AVATAR_SIZE - 4f).toInt()
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = person.fullName,
            style = MaterialTheme.typography.labelLarge.copy(
                lineHeight = androidx.compose.ui.unit.TextUnit(16f, androidx.compose.ui.unit.TextUnitType.Sp)
            ),
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )

        if (!person.birthName.isNullOrBlank()) {
            Text(
                text = "geb. ${person.birthName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (person.displayLifeSpan.isNotEmpty()) {
            Text(
                text = person.displayLifeSpan,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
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
                style = if (sizeDp >= 56) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
