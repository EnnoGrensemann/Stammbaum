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

                    // 1. Draw partnership horizontal lines at avatar-center height (avoiding intervening cards)
                    val partnerPairs = mutableSetOf<Set<String>>()
                    for (rel in relationships) {
                        if (rel.type != RelationshipType.PARTNERSHIP) continue
                        val from = personMap[rel.fromPersonId] ?: continue
                        val to = personMap[rel.toPersonId] ?: continue
                        partnerPairs.add(setOf(from.id, to.id))

                        val left = if (from.posX <= to.posX) from else to
                        val right = if (from.posX <= to.posX) to else from
                        val sub = PartnershipSubType.fromName(rel.subType)

                        val y1 = avatarCenterY(left)
                        val y2 = avatarCenterY(right)
                        val startX = avatarRightX(left)
                        val endX = avatarLeftX(right)

                        val (pColor, pWidth, pEffect) = when {
                            sub.isFormer -> Triple(errorColor.copy(alpha = 0.7f), 2.dp.toPx(), dashEffect)
                            sub == PartnershipSubType.MARRIED -> Triple(partnerColor, partnerStrokeWidth, null)
                            sub == PartnershipSubType.WIDOWED -> Triple(partnerColor.copy(alpha = 0.75f), 2.dp.toPx(), null)
                            else -> Triple(lineColor.copy(alpha = 0.7f), 2.dp.toPx(), dashEffect)
                        }

                        val blockers = persons.filter { p ->
                            p.id != left.id && p.id != right.id &&
                                p.posX * density.density + cardWidthPx + 6.dp.toPx() > startX &&
                                p.posX * density.density - 6.dp.toPx() < endX &&
                                minOf(y1, y2) <= topY(p) + cardHeightPx + 6.dp.toPx() &&
                                maxOf(y1, y2) >= topY(p) - 6.dp.toPx()
                        }.sortedBy { it.posX }

                        if (blockers.isEmpty()) {
                            drawLine(
                                color = pColor,
                                start = Offset(startX, y1),
                                end = Offset(endX, y2),
                                strokeWidth = pWidth,
                                cap = StrokeCap.Round,
                                pathEffect = pEffect
                            )
                        } else {
                            val path = Path().apply {
                                moveTo(startX, y1)
                                var curX = startX
                                for (b in blockers) {
                                    val bx = b.posX * density.density
                                    val entryX = maxOf(curX, bx - 10.dp.toPx())
                                    val exitX = minOf(endX, bx + cardWidthPx + 10.dp.toPx())
                                    val bypassY = topY(b) - 12.dp.toPx()
                                    lineTo(entryX, y1)
                                    lineTo(entryX, bypassY)
                                    lineTo(exitX, bypassY)
                                    lineTo(exitX, y2)
                                    curX = exitX
                                }
                                lineTo(endX, y2)
                            }
                            drawPath(
                                path = path,
                                color = pColor,
                                style = Stroke(width = pWidth, cap = StrokeCap.Round, pathEffect = pEffect)
                            )
                        }
                    }

                    // 2. Group children by their parent-set for clean orthogonal bus lines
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

                    fun leftX(p: PersonEntity) = p.posX * density.density
                    fun rightX(p: PersonEntity) = leftX(p) + cardWidthPx
                    fun bottomY(p: PersonEntity) = topY(p) + cardHeightPx

                    data class FamilyBusSpec(
                        val stemX: Float,
                        val stemY: Float,
                        val minChildTopY: Float,
                        val busMinX: Float,
                        val busMaxX: Float,
                        val children: List<PersonEntity>,
                        val parentIds: Set<String>,
                        val childIds: Set<String>,
                        val hasParentBar: Boolean
                    )

                    val busSpecs = mutableListOf<FamilyBusSpec>()
                    for ((_, children) in familyGroups) {
                        val parentIds = childToParents[children.first().id]?.distinct()?.sorted().orEmpty()
                        val parents = parentIds.mapNotNull { personMap[it] }
                        if (parents.isEmpty() || children.isEmpty()) continue

                        var hasParentBar = false
                        val (stemX, stemY) = if (parents.size >= 2) {
                            val p1 = parents[0]
                            val p2 = parents[1]
                            val midX = (centerX(p1) + centerX(p2)) / 2f
                            val sameRow = abs(p1.posY - p2.posY) < 10f
                            hasParentBar = sameRow
                            if (sameRow && setOf(p1.id, p2.id) !in partnerPairs) {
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
                            val startY = if (sameRow) avatarCenterY(p1) else maxOf(topY(p1), topY(p2)) + cardHeightPx + 4.dp.toPx()
                            Pair(midX, startY)
                        } else {
                            val p = parents[0]
                            Pair(centerX(p), topY(p) + cardHeightPx + 4.dp.toPx())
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
                                parentIds = parents.map { it.id }.toSet(),
                                childIds = children.map { it.id }.toSet(),
                                hasParentBar = hasParentBar
                            )
                        )
                    }

                    data class HSeg(val y: Float, val x1: Float, val x2: Float, val color: androidx.compose.ui.graphics.Color, val familyId: Int)
                    data class VSeg(val x: Float, val y1: Float, val y2: Float, val color: androidx.compose.ui.graphics.Color, val familyId: Int)
                    data class JDot(val x: Float, val y: Float, val color: androidx.compose.ui.graphics.Color)

                    val hSegs = mutableListOf<HSeg>()
                    val vSegs = mutableListOf<VSeg>()
                    val jDots = mutableListOf<JDot>()
                    val cardPad = 8.dp.toPx()
                    val minLineGap = 12.dp.toPx()

                    fun findClearY(y0: Float, minX: Float, maxX: Float, skipIds: Set<String>): Float {
                        fun isClear(y: Float): Boolean {
                            for (p in persons) {
                                if (p.id in skipIds) continue
                                if (rightX(p) + cardPad > minX && leftX(p) - cardPad < maxX &&
                                    y >= topY(p) - cardPad && y <= bottomY(p) + cardPad
                                ) {
                                    return false
                                }
                            }
                            return hSegs.none { h ->
                                abs(h.y - y) < minLineGap && maxX >= h.x1 - 8.dp.toPx() && minX <= h.x2 + 8.dp.toPx()
                            }
                        }
                        if (isClear(y0)) return y0
                        for (k in 1..12) {
                            if (isClear(y0 - k * minLineGap)) return y0 - k * minLineGap
                            if (isClear(y0 + k * minLineGap)) return y0 + k * minLineGap
                        }
                        return y0
                    }

                    fun findClearX(x0: Float, yMin: Float, yMax: Float, familyId: Int, skipIds: Set<String>): Float {
                        fun isClear(x: Float): Boolean {
                            val hitsCard = persons.any { p ->
                                p.id !in skipIds &&
                                    x >= leftX(p) - cardPad && x <= rightX(p) + cardPad &&
                                    yMax > topY(p) - 6.dp.toPx() && yMin < bottomY(p) + 6.dp.toPx()
                            }
                            if (hitsCard) return false
                            return vSegs.none { v ->
                                v.familyId != familyId &&
                                    abs(v.x - x) < minLineGap &&
                                    yMax > minOf(v.y1, v.y2) + 4.dp.toPx() &&
                                    yMin < maxOf(v.y1, v.y2) - 4.dp.toPx()
                            }
                        }
                        if (isClear(x0)) return x0
                        for (k in 1..12) {
                            if (isClear(x0 - k * minLineGap)) return x0 - k * minLineGap
                            if (isClear(x0 + k * minLineGap)) return x0 + k * minLineGap
                        }
                        return x0
                    }

                    fun pushHSeg(y: Float, x1: Float, x2: Float, color: androidx.compose.ui.graphics.Color, familyId: Int) {
                        if (abs(x2 - x1) < 0.5f) return
                        hSegs.add(HSeg(y, minOf(x1, x2), maxOf(x1, x2), color, familyId))
                    }

                    fun addVerticalAvoidingCards(
                        x: Float,
                        y1: Float,
                        y2: Float,
                        color: androidx.compose.ui.graphics.Color,
                        familyId: Int,
                        endpointSkipIds: Set<String>
                    ) {
                        val top = minOf(y1, y2)
                        val bot = maxOf(y1, y2)
                        if (bot - top < 0.5f) return
                        val blockers = persons.filter { p ->
                            p.id !in endpointSkipIds &&
                                x >= leftX(p) - cardPad && x <= rightX(p) + cardPad &&
                                bottomY(p) + cardPad > top && topY(p) - cardPad < bot
                        }.sortedBy { topY(it) }

                        if (blockers.isEmpty()) {
                            val overlappingParallel = vSegs.any { v ->
                                v.familyId != familyId &&
                                    abs(v.x - x) < minLineGap &&
                                    bot > minOf(v.y1, v.y2) + 16.dp.toPx() &&
                                    top < maxOf(v.y1, v.y2) - 16.dp.toPx()
                            }
                            if (!overlappingParallel || bot - top <= 28.dp.toPx()) {
                                vSegs.add(VSeg(x, top, bot, color, familyId))
                                return
                            }
                            val jogTop = top + 12.dp.toPx()
                            val jogBot = bot - 12.dp.toPx()
                            val clearX = findClearX(x, jogTop, jogBot, familyId, endpointSkipIds)
                            if (abs(clearX - x) < 1f) {
                                vSegs.add(VSeg(x, top, bot, color, familyId))
                                return
                            }
                            vSegs.add(VSeg(x, top, jogTop, color, familyId))
                            pushHSeg(jogTop, x, clearX, color, familyId)
                            vSegs.add(VSeg(clearX, jogTop, jogBot, color, familyId))
                            pushHSeg(jogBot, x, clearX, color, familyId)
                            vSegs.add(VSeg(x, jogBot, bot, color, familyId))
                            return
                        }

                        var curY = top
                        for (b in blockers) {
                            val entryY = (topY(b) - 12.dp.toPx()).coerceAtLeast(curY)
                            val exitY = (bottomY(b) + 12.dp.toPx()).coerceAtMost(bot)
                            if (entryY > curY + 0.5f) {
                                vSegs.add(VSeg(x, curY, entryY, color, familyId))
                            }
                            val dl = leftX(b) - 16.dp.toPx()
                            val dr = rightX(b) + 16.dp.toPx()
                            val preferredDetour = if (abs(x - dl) <= abs(x - dr)) dl else dr
                            val detourX = findClearX(preferredDetour, entryY, exitY, familyId, endpointSkipIds)
                            val safeEntryY = findClearY(entryY, minOf(x, detourX), maxOf(x, detourX), endpointSkipIds)
                            val safeExitY = findClearY(exitY, minOf(x, detourX), maxOf(x, detourX), endpointSkipIds)
                            pushHSeg(safeEntryY, x, detourX, color, familyId)
                            vSegs.add(VSeg(detourX, safeEntryY, safeExitY, color, familyId))
                            pushHSeg(safeExitY, x, detourX, color, familyId)
                            curY = safeExitY
                        }
                        if (bot > curY + 0.5f) {
                            vSegs.add(VSeg(x, curY, bot, color, familyId))
                        }
                    }

                    val laneSpacing = 14.dp.toPx()
                    val usedLanesByBand = mutableMapOf<Int, MutableList<Pair<Float, Float>>>()
                    for ((specIndex, spec) in busSpecs.sortedBy { it.busMaxX - it.busMinX }.withIndex()) {
                        val branchColor = branchColors[specIndex % branchColors.size]
                        if (spec.hasParentBar) {
                            jDots.add(JDot(spec.stemX, spec.stemY, branchColor))
                        }
                        if (spec.minChildTopY <= spec.stemY + 8f) {
                            for (child in spec.children) {
                                val cx = centerX(child)
                                val cy = topY(child)
                                val midX = findClearX((spec.stemX + cx) / 2f, minOf(spec.stemY, cy - 16.dp.toPx()), maxOf(spec.stemY, cy - 16.dp.toPx()), specIndex, emptySet())
                                val entryY = findClearY(cy - 16.dp.toPx(), minOf(midX, cx), maxOf(midX, cx), emptySet())
                                pushHSeg(spec.stemY, spec.stemX, midX, branchColor, specIndex)
                                addVerticalAvoidingCards(midX, spec.stemY, entryY, branchColor, specIndex, emptySet())
                                pushHSeg(entryY, midX, cx, branchColor, specIndex)
                                addVerticalAvoidingCards(cx, entryY, cy, branchColor, specIndex, setOf(child.id))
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

                        val maxBusY = spec.minChildTopY - 12.dp.toPx()
                        val minBusY = spec.stemY + 12.dp.toPx()
                        val rawBusY = (spec.minChildTopY - verticalGapPx * 0.30f - lane * laneSpacing)
                            .coerceIn(minOf(minBusY, maxBusY), maxOf(minBusY, maxBusY))
                        val busY = findClearY(rawBusY, spec.busMinX, spec.busMaxX, emptySet())

                        val hasBus = abs(spec.busMaxX - spec.busMinX) > 1f
                        if (hasBus) {
                            pushHSeg(busY, spec.busMinX, spec.busMaxX, branchColor, specIndex)
                            val stemIsInterior = spec.stemX > spec.busMinX + 2f && spec.stemX < spec.busMaxX - 2f
                            val stemMeetsChild = spec.children.any { abs(centerX(it) - spec.stemX) <= 2f }
                            if (stemIsInterior || stemMeetsChild) {
                                jDots.add(JDot(spec.stemX, busY, branchColor))
                            }
                        }

                        addVerticalAvoidingCards(spec.stemX, spec.stemY, busY, branchColor, specIndex, spec.parentIds)

                        for (child in spec.children) {
                            val cx = centerX(child)
                            val cy = topY(child)
                            addVerticalAvoidingCards(cx, busY, cy, branchColor, specIndex, setOf(child.id))
                            if (hasBus && cx > spec.busMinX + 2f && cx < spec.busMaxX - 2f && abs(cx - spec.stemX) > 2f) {
                                jDots.add(JDot(cx, busY, branchColor))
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

                    // Draw filled junction dots at connected T-junctions
                    val dotRadius = 3.5.dp.toPx()
                    for (d in jDots) {
                        drawCircle(
                            color = d.color,
                            radius = dotRadius,
                            center = Offset(d.x, d.y)
                        )
                    }

                    // 3. Extended direct relationships as curved arcs routing cleanly above avatars and intervening cards
                    for (rel in visibleExtended) {
                        val from = personMap[rel.fromPersonId] ?: continue
                        val to = personMap[rel.toPersonId] ?: continue
                        val x1 = centerX(from)
                        val y1 = topY(from)
                        val x2 = centerX(to)
                        val y2 = topY(to)
                        val arcLift = (44.dp.toPx() + abs(x2 - x1) * 0.12f).coerceAtMost(110.dp.toPx())
                        val minSegX = minOf(x1, x2)
                        val maxSegX = maxOf(x1, x2)
                        var highestInterveningTop = minOf(y1, y2)
                        for (p in persons) {
                            if (p.id == rel.fromPersonId || p.id == rel.toPersonId) continue
                            if (rightX(p) > minSegX && leftX(p) < maxSegX && topY(p) < highestInterveningTop) {
                                highestInterveningTop = topY(p)
                            }
                        }
                        val ctrlX = (x1 + x2) / 2f
                        val ctrlY = minOf(minOf(y1, y2) - arcLift, highestInterveningTop - 36.dp.toPx())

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
                    val minSegXDp = minOf(x1Dp, x2Dp)
                    val maxSegXDp = maxOf(x1Dp, x2Dp)
                    var highestTopDp = minOf(y1Dp, y2Dp)
                    for (p in persons) {
                        if (p.id == rel.fromPersonId || p.id == rel.toPersonId) continue
                        if (p.posX + AutoLayoutEngine.CARD_WIDTH > minSegXDp && p.posX < maxSegXDp && p.posY < highestTopDp) {
                            highestTopDp = p.posY
                        }
                    }
                    val ctrlYDp = minOf(minOf(y1Dp, y2Dp) - arcLiftDp, highestTopDp - 36f)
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
