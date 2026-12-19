package com.stammbaum.app.domain

import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.RelationshipType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

object AutoLayoutEngine {
    const val CARD_WIDTH = 168f
    const val CARD_HEIGHT = 138f
    const val AVATAR_SIZE = 64f
    const val HORIZONTAL_GAP = 32f
    const val PARTNER_GAP = 28f
    const val VERTICAL_GAP = 76f
    const val COMPONENT_GAP = 96f
    const val MINI_TREE_GAP = 84f

    private data class RectF(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        fun overlaps(other: RectF, pad: Float = 0f): Boolean {
            return left - pad < other.right &&
                right + pad > other.left &&
                top - pad < other.bottom &&
                bottom + pad > other.top
        }
    }

    private data class MiniTreeBlock(
        val positions: MutableMap<String, Pair<Float, Float>>,
        val bridgeTargetIds: Set<String>
    ) {
        fun boundingBox(): RectF {
            if (positions.isEmpty()) return RectF(0f, 0f, 0f, 0f)
            val minX = positions.values.minOf { it.first }
            val minY = positions.values.minOf { it.second }
            val maxX = positions.values.maxOf { it.first } + CARD_WIDTH
            val maxY = positions.values.maxOf { it.second } + CARD_HEIGHT
            return RectF(minX, minY, maxX, maxY)
        }

        fun shiftBy(dx: Float, dy: Float) {
            for ((k, v) in positions) {
                positions[k] = Pair(v.first + dx, v.second + dy)
            }
        }
    }

    /**
     * Maps each person ID to a 1st-degree component index (connected via PARENT_CHILD or PARTNERSHIP).
     * Used to suppress redundant EXTENDED lines when a 1st-degree path already exists.
     */
    fun computeFirstDegreeComponents(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): Map<String, Int> {
        val personIds = persons.map { it.id }.toSet()
        val adj = mutableMapOf<String, MutableList<String>>()
        for (rel in relationships) {
            if ((rel.type == RelationshipType.PARENT_CHILD || rel.type == RelationshipType.PARTNERSHIP) &&
                rel.fromPersonId in personIds && rel.toPersonId in personIds
            ) {
                adj.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
                adj.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
            }
        }
        val compMap = mutableMapOf<String, Int>()
        var compId = 0
        for (p in persons) {
            if (p.id in compMap) continue
            val queue = ArrayDeque<String>()
            queue.add(p.id)
            compMap[p.id] = compId
            while (queue.isNotEmpty()) {
                val curr = queue.removeFirst()
                for (next in adj[curr].orEmpty()) {
                    if (next !in compMap) {
                        compMap[next] = compId
                        queue.add(next)
                    }
                }
            }
            compId++
        }
        return compMap
    }

    fun layout(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>,
        forceAll: Boolean = false
    ): List<PersonEntity> {
        if (persons.isEmpty()) return emptyList()

        val personIds = persons.map { it.id }.toSet()
        val personMap = persons.associateBy { it.id }

        // 1st-degree adjacency (PARENT_CHILD, PARTNERSHIP, co-parents)
        val firstDegAdj = mutableMapOf<String, MutableSet<String>>()
        val partnerMap = mutableMapOf<String, MutableList<String>>()
        val parentsOf = mutableMapOf<String, MutableList<String>>()
        val childrenOf = mutableMapOf<String, MutableList<String>>()
        val extendedNeighbors = mutableMapOf<String, MutableList<String>>()

        for (rel in relationships) {
            if (rel.fromPersonId !in personIds || rel.toPersonId !in personIds) continue
            when (rel.type) {
                RelationshipType.PARENT_CHILD -> {
                    parentsOf.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
                    childrenOf.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
                    firstDegAdj.getOrPut(rel.fromPersonId) { mutableSetOf() }.add(rel.toPersonId)
                    firstDegAdj.getOrPut(rel.toPersonId) { mutableSetOf() }.add(rel.fromPersonId)
                }
                RelationshipType.PARTNERSHIP -> {
                    partnerMap.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
                    partnerMap.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
                    firstDegAdj.getOrPut(rel.fromPersonId) { mutableSetOf() }.add(rel.toPersonId)
                    firstDegAdj.getOrPut(rel.toPersonId) { mutableSetOf() }.add(rel.fromPersonId)
                }
                RelationshipType.EXTENDED -> {
                    extendedNeighbors.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
                    extendedNeighbors.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
                }
            }
        }

        // Co-parents sharing a child stay side-by-side
        for ((_, pIds) in parentsOf) {
            val distinct = pIds.distinct()
            if (distinct.size >= 2) {
                val p1 = distinct[0]
                val p2 = distinct[1]
                if (p2 !in partnerMap[p1].orEmpty()) {
                    partnerMap.getOrPut(p1) { mutableListOf() }.add(p2)
                    partnerMap.getOrPut(p2) { mutableListOf() }.add(p1)
                    firstDegAdj.getOrPut(p1) { mutableSetOf() }.add(p2)
                    firstDegAdj.getOrPut(p2) { mutableSetOf() }.add(p1)
                }
            }
        }

        // Step 1: Decompose into 1st-degree components
        val visitedComp = mutableSetOf<String>()
        val firstDegComponents = mutableListOf<List<PersonEntity>>()
        for (p in persons) {
            if (!visitedComp.add(p.id)) continue
            val comp = mutableListOf<PersonEntity>()
            val queue = ArrayDeque<String>()
            queue.add(p.id)
            while (queue.isNotEmpty()) {
                val curr = queue.removeFirst()
                personMap[curr]?.let { comp.add(it) }
                for (next in firstDegAdj[curr].orEmpty()) {
                    if (visitedComp.add(next)) queue.add(next)
                }
            }
            firstDegComponents.add(comp)
        }

        // Sort largest 1st-degree components first
        val sortedFirstDeg = firstDegComponents.sortedByDescending { it.size }
        val componentToGroupIdx = mutableMapOf<String, Int>()
        sortedFirstDeg.forEachIndexed { idx, comp ->
            comp.forEach { componentToGroupIdx[it.id] = idx }
        }

        // Step 2: Lay out each 1st-degree component as one or more cleanly separated mini-trees
        val componentBlocks = sortedFirstDeg.map { comp ->
            layoutFirstDegreeComponentAsMiniTrees(
                comp = comp,
                parentsOf = parentsOf,
                childrenOf = childrenOf,
                partnerMap = partnerMap
            )
        }.toMutableList()

        // Step 3: Group components connected via EXTENDED links (e.g. Alger next to Christoph)
        // Merge EXTENDED-only small components right next to their anchor component
        val mergedInto = mutableMapOf<Int, Int>()
        for (idx in sortedFirstDeg.indices) {
            val comp = sortedFirstDeg[idx]
            // Find if this component has an EXTENDED link to an earlier (larger) component
            val anchorTargetIdx = comp.asSequence()
                .flatMap { p -> extendedNeighbors[p.id].orEmpty().asSequence() }
                .mapNotNull { neighborId -> componentToGroupIdx[neighborId] }
                .firstOrNull { targetIdx -> targetIdx < idx }

            if (anchorTargetIdx != null) {
                val rootTarget = generateSequence(anchorTargetIdx) { mergedInto[it] }.last()
                val targetPositions = componentBlocks[rootTarget]
                val smallPositions = componentBlocks[idx]

                // Find the anchor person inside rootTarget
                val extPair = comp.firstNotNullOfOrNull { p ->
                    val targetId = extendedNeighbors[p.id].orEmpty().firstOrNull { it in targetPositions }
                    if (targetId != null) p.id to targetId else null
                }

                if (extPair != null) {
                    val (smallAnchorId, targetAnchorId) = extPair
                    val targetPt = targetPositions.getValue(targetAnchorId)
                    val smallAnchorPt = smallPositions.getValue(smallAnchorId)

                    // Align smallAnchorId to targetAnchorId's Y and place cleanly to the right (or left)
                    val block = MiniTreeBlock(smallPositions.toMutableMap(), emptySet())
                    val existingBox = MiniTreeBlock(targetPositions.toMutableMap(), emptySet()).boundingBox()
                    val dy = targetPt.second - smallAnchorPt.second
                    // Try right of targetPt first, then shift outside existingBox if overlapping
                    var dx = (targetPt.first + CARD_WIDTH + HORIZONTAL_GAP) - smallAnchorPt.first
                    block.shiftBy(dx, dy)
                    val candidateBox = block.boundingBox()
                    if (candidateBox.overlaps(existingBox, pad = HORIZONTAL_GAP)) {
                        val shiftRight = (existingBox.right + HORIZONTAL_GAP) - candidateBox.left
                        val shiftLeft = (existingBox.left - HORIZONTAL_GAP) - candidateBox.right
                        val chosenShift = if (abs(shiftRight) <= abs(shiftLeft)) shiftRight else shiftLeft
                        block.shiftBy(chosenShift, 0f)
                    }
                    targetPositions.putAll(block.positions)
                    mergedInto[idx] = rootTarget
                }
            }
        }

        // Step 4: Pack remaining top-level family blocks in a compact 2D shelf grid
        val topLevelBlocks = componentBlocks.indices
            .filter { it !in mergedInto }
            .map { idx ->
                val raw = componentBlocks[idx]
                val minX = raw.values.minOfOrNull { it.first } ?: 0f
                val minY = raw.values.minOfOrNull { it.second } ?: 0f
                val normalized = raw.mapValues { (_, pt) -> Pair(pt.first - minX, pt.second - minY) }
                val w = (normalized.values.maxOfOrNull { it.first } ?: 0f) + CARD_WIDTH
                val h = (normalized.values.maxOfOrNull { it.second } ?: 0f) + CARD_HEIGHT
                Triple(normalized, w, h)
            }

        val totalArea = topLevelBlocks.sumOf { (_, w, h) -> (w * h).toDouble() }
        val targetRowWidth = max(1300f, sqrt(totalArea).toFloat() * 1.45f)

        val finalPositions = mutableMapOf<String, Pair<Float, Float>>()
        var cursorX = 0f
        var cursorY = 0f
        var shelfHeight = 0f

        for ((positions, width, height) in topLevelBlocks) {
            if (cursorX > 0f && cursorX + width > targetRowWidth) {
                cursorX = 0f
                cursorY += shelfHeight + COMPONENT_GAP
                shelfHeight = 0f
            }
            for ((id, pt) in positions) {
                finalPositions[id] = Pair(pt.first + cursorX, pt.second + cursorY)
            }
            cursorX += width + COMPONENT_GAP
            if (height > shelfHeight) shelfHeight = height
        }

        return persons.map { person ->
            if (!forceAll && person.isPinnedPosition) {
                person
            } else {
                val (nx, ny) = finalPositions[person.id] ?: Pair(person.posX, person.posY)
                person.copy(
                    posX = nx,
                    posY = ny,
                    isPinnedPosition = if (forceAll) false else person.isPinnedPosition
                )
            }
        }
    }

    /**
     * Breaks a 1st-degree connected component into a primary lineage mini-tree plus
     * cleanly separated secondary mini-trees (for in-law origin families), keeping couples
     * always side-by-side and parents centered over their children.
     */
    private fun layoutFirstDegreeComponentAsMiniTrees(
        comp: List<PersonEntity>,
        parentsOf: Map<String, List<String>>,
        childrenOf: Map<String, List<String>>,
        partnerMap: Map<String, List<String>>
    ): MutableMap<String, Pair<Float, Float>> {
        val compIds = comp.map { it.id }.toSet()
        val personMap = comp.associateBy { it.id }
        val placed = mutableSetOf<String>()
        val placedBlocks = mutableListOf<MiniTreeBlock>()

        fun descendantCount(startId: String): Int {
            val seen = mutableSetOf(startId)
            val q = ArrayDeque<String>()
            q.add(startId)
            while (q.isNotEmpty()) {
                val c = q.removeFirst()
                for (ch in childrenOf[c].orEmpty()) {
                    if (ch in compIds && seen.add(ch)) q.add(ch)
                }
            }
            return seen.size
        }

        while (placed.size < comp.size) {
            val remaining = comp.filter { it.id !in placed }
            // Find root candidates among remaining (no unplaced parents)
            val roots = remaining.filter { p ->
                parentsOf[p.id].orEmpty().none { it in compIds && it !in placed }
            }.ifEmpty { remaining }

            // Pick the root whose lineage reaches the most remaining descendants
            val bestRoot = roots.maxWithOrNull(
                compareBy<PersonEntity> { descendantCount(it.id) }
                    .thenBy { -it.createdAt }
            ) ?: break

            val blockPositions = mutableMapOf<String, Pair<Float, Float>>()
            val blockLocalPlaced = mutableSetOf<String>()

            // Build recursive subtree starting at bestRoot
            layoutSubtree(
                rootId = bestRoot.id,
                startX = 0f,
                y = 0f,
                compIds = compIds,
                personMap = personMap,
                parentsOf = parentsOf,
                childrenOf = childrenOf,
                partnerMap = partnerMap,
                globalPlaced = placed,
                localPlaced = blockLocalPlaced,
                outPositions = blockPositions,
                partnerOnLeft = false
            )

            placed.addAll(blockLocalPlaced)

            // Identify bridge targets (persons in this mini-tree who have parents/children already placed in earlier mini-trees)
            val bridgeTargets = mutableSetOf<String>()
            for (id in blockLocalPlaced) {
                for (cid in childrenOf[id].orEmpty()) {
                    if (cid in placed && cid !in blockLocalPlaced) bridgeTargets.add(cid)
                }
                for (pid in parentsOf[id].orEmpty()) {
                    if (pid in placed && pid !in blockLocalPlaced) bridgeTargets.add(pid)
                }
            }

            val block = MiniTreeBlock(blockPositions, bridgeTargets)
            if (placedBlocks.isEmpty()) {
                placedBlocks.add(block)
            } else {
                // Position secondary mini-tree near its bridge anchor without overlapping any placed block
                positionSecondaryMiniTree(block, placedBlocks, childrenOf, parentsOf)
                placedBlocks.add(block)
            }
        }

        val combined = mutableMapOf<String, Pair<Float, Float>>()
        for (b in placedBlocks) {
            combined.putAll(b.positions)
        }
        return combined
    }

    /**
     * Recursively lays out a person (and their partner as a locked couple) at `y`,
     * with their children centered underneath at `y + CARD_HEIGHT + VERTICAL_GAP`.
     * Returns the bounding X range (leftX, rightX) of the laid-out subtree.
     */
    private fun layoutSubtree(
        rootId: String,
        startX: Float,
        y: Float,
        compIds: Set<String>,
        personMap: Map<String, PersonEntity>,
        parentsOf: Map<String, List<String>>,
        childrenOf: Map<String, List<String>>,
        partnerMap: Map<String, List<String>>,
        globalPlaced: Set<String>,
        localPlaced: MutableSet<String>,
        outPositions: MutableMap<String, Pair<Float, Float>>,
        partnerOnLeft: Boolean
    ): Pair<Float, Float> {
        localPlaced.add(rootId)

        // Pick an unplaced partner (preferring co-parent) to form a locked couple unit
        val partnerId = partnerMap[rootId].orEmpty()
            .firstOrNull { it in compIds && it !in globalPlaced && it !in localPlaced }

        if (partnerId != null) {
            localPlaced.add(partnerId)
        }

        val coupleIds = if (partnerId != null) listOf(rootId, partnerId) else listOf(rootId)
        val coupleWidth = if (partnerId != null) CARD_WIDTH * 2f + PARTNER_GAP else CARD_WIDTH

        // Gather unplaced children of this couple/person
        val rawChildren = coupleIds
            .flatMap { pid -> childrenOf[pid].orEmpty() }
            .distinct()
            .filter { it in compIds && it !in globalPlaced && it !in localPlaced }
            .sortedBy { personMap[it]?.createdAt ?: 0L }

        if (rawChildren.isEmpty()) {
            // Leaf couple or single person
            if (partnerId != null) {
                val leftId = if (partnerOnLeft) partnerId else rootId
                val rightId = if (partnerOnLeft) rootId else partnerId
                outPositions[leftId] = Pair(startX, y)
                outPositions[rightId] = Pair(startX + CARD_WIDTH + PARTNER_GAP, y)
            } else {
                outPositions[rootId] = Pair(startX, y)
            }
            return Pair(startX, startX + coupleWidth)
        }

        // Lay out each child subtree left-to-right; keep partners on the outside of sibling group
        val childY = y + CARD_HEIGHT + VERTICAL_GAP
        var cursorX = startX
        val childRanges = mutableListOf<Pair<Float, Float>>()

        rawChildren.forEachIndexed { idx, childId ->
            if (childId in localPlaced) return@forEachIndexed
            val placePartnerLeft = idx == 0 && rawChildren.size > 1
            val range = layoutSubtree(
                rootId = childId,
                startX = cursorX,
                y = childY,
                compIds = compIds,
                personMap = personMap,
                parentsOf = parentsOf,
                childrenOf = childrenOf,
                partnerMap = partnerMap,
                globalPlaced = globalPlaced,
                localPlaced = localPlaced,
                outPositions = outPositions,
                partnerOnLeft = placePartnerLeft
            )
            childRanges.add(range)
            cursorX = range.second + HORIZONTAL_GAP
        }

        val childrenMinX = childRanges.minOfOrNull { it.first } ?: startX
        val childrenMaxX = childRanges.maxOfOrNull { it.second } ?: (startX + coupleWidth)
        val childrenMidX = (childrenMinX + childrenMaxX) / 2f

        // Center parent couple over children's midpoint (or shift children if couple is wider)
        var coupleLeft = childrenMidX - coupleWidth / 2f
        if (coupleLeft < startX) {
            val shift = startX - coupleLeft
            shiftSubtreeX(rawChildren, outPositions, shift, childrenOf, partnerMap, localPlaced)
            coupleLeft = startX
            val newMaxX = max(childrenMaxX + shift, coupleLeft + coupleWidth)
            placeCouple(rootId, partnerId, partnerOnLeft, coupleLeft, y, outPositions)
            return Pair(startX, newMaxX)
        }

        placeCouple(rootId, partnerId, partnerOnLeft, coupleLeft, y, outPositions)
        return Pair(minOf(startX, coupleLeft), max(childrenMaxX, coupleLeft + coupleWidth))
    }

    private fun placeCouple(
        rootId: String,
        partnerId: String?,
        partnerOnLeft: Boolean,
        coupleLeft: Float,
        y: Float,
        outPositions: MutableMap<String, Pair<Float, Float>>
    ) {
        if (partnerId != null) {
            val leftId = if (partnerOnLeft) partnerId else rootId
            val rightId = if (partnerOnLeft) rootId else partnerId
            outPositions[leftId] = Pair(coupleLeft, y)
            outPositions[rightId] = Pair(coupleLeft + CARD_WIDTH + PARTNER_GAP, y)
        } else {
            outPositions[rootId] = Pair(coupleLeft, y)
        }
    }

    private fun shiftSubtreeX(
        seedIds: List<String>,
        outPositions: MutableMap<String, Pair<Float, Float>>,
        dx: Float,
        childrenOf: Map<String, List<String>>,
        partnerMap: Map<String, List<String>>,
        allowedIds: Set<String>
    ) {
        val seen = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        seedIds.forEach { if (it in allowedIds && seen.add(it)) queue.add(it) }
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            outPositions[id]?.let { outPositions[id] = Pair(it.first + dx, it.second) }
            partnerMap[id].orEmpty().forEach { pid ->
                if (pid in allowedIds && seen.add(pid)) queue.add(pid)
            }
            childrenOf[id].orEmpty().forEach { cid ->
                if (cid in allowedIds && seen.add(cid)) queue.add(cid)
            }
        }
    }

    /**
     * Positions a secondary mini-tree (e.g. an in-law's origin family) cleanly near its
     * bridge person without overlapping any existing mini-tree.
     */
    private fun positionSecondaryMiniTree(
        secondary: MiniTreeBlock,
        existingBlocks: List<MiniTreeBlock>,
        childrenOf: Map<String, List<String>>,
        parentsOf: Map<String, List<String>>
    ) {
        val existingBoxes = existingBlocks.map { it.boundingBox() }
        val allExistingPos = mutableMapOf<String, Pair<Float, Float>>()
        existingBlocks.forEach { allExistingPos.putAll(it.positions) }

        // Find an anchor pair: (node in secondary, connected node in existingBlocks)
        var anchorInSec: String? = null
        var anchorInExisting: String? = null
        var isParentOfExisting = false

        for (secId in secondary.positions.keys) {
            val childTarget = childrenOf[secId].orEmpty().firstOrNull { it in allExistingPos }
            if (childTarget != null) {
                anchorInSec = secId
                anchorInExisting = childTarget
                isParentOfExisting = true
                break
            }
            val parentTarget = parentsOf[secId].orEmpty().firstOrNull { it in allExistingPos }
            if (parentTarget != null) {
                anchorInSec = secId
                anchorInExisting = parentTarget
                isParentOfExisting = false
                break
            }
        }

        val secBox0 = secondary.boundingBox()
        val desiredDx: Float
        val desiredDy: Float

        if (anchorInSec != null && anchorInExisting != null) {
            val secPt = secondary.positions.getValue(anchorInSec)
            val exPt = allExistingPos.getValue(anchorInExisting)
            desiredDx = exPt.first - secPt.first
            desiredDy = if (isParentOfExisting) {
                (exPt.second - CARD_HEIGHT - VERTICAL_GAP) - secPt.second
            } else {
                (exPt.second + CARD_HEIGHT + VERTICAL_GAP) - secPt.second
            }
        } else {
            val maxRight = existingBoxes.maxOf { it.right }
            desiredDx = (maxRight + MINI_TREE_GAP) - secBox0.left
            desiredDy = -secBox0.top
        }

        secondary.shiftBy(desiredDx, desiredDy)

        // Resolve any bounding-box overlap with existing mini-trees by testing nearby offsets
        if (existingBoxes.any { secondary.boundingBox().overlaps(it, pad = MINI_TREE_GAP) }) {
            val curBox = secondary.boundingBox()
            val minLeft = existingBoxes.minOf { it.left }
            val maxRight = existingBoxes.maxOf { it.right }
            val minTop = existingBoxes.minOf { it.top }

            val candidates = listOf(
                Pair((maxRight + MINI_TREE_GAP) - curBox.left, 0f),
                Pair((minLeft - MINI_TREE_GAP) - curBox.right, 0f),
                Pair(0f, (minTop - MINI_TREE_GAP) - curBox.bottom)
            ).sortedBy { (dx, dy) -> abs(dx) + abs(dy) }

            for ((cdx, cdy) in candidates) {
                secondary.shiftBy(cdx, cdy)
                if (existingBoxes.none { secondary.boundingBox().overlaps(it, pad = MINI_TREE_GAP) }) {
                    return
                }
                secondary.shiftBy(-cdx, -cdy)
            }
            // Fallback: place to the right of everything
            secondary.shiftBy((maxRight + MINI_TREE_GAP) - curBox.left, 0f)
        }
    }

    fun suggestPositionNear(
        anchor: PersonEntity?,
        relativeDirection: Int,
        existingPersons: List<PersonEntity>
    ): Pair<Float, Float> {
        if (anchor == null) {
            return if (existingPersons.isEmpty()) {
                Pair(0f, 0f)
            } else {
                val maxX = existingPersons.maxOf { it.posX }
                Pair(maxX + CARD_WIDTH + HORIZONTAL_GAP, 0f)
            }
        }

        var candidateX = when (relativeDirection) {
            0 -> anchor.posX + CARD_WIDTH + PARTNER_GAP
            else -> anchor.posX
        }
        val candidateY = anchor.posY + relativeDirection * (CARD_HEIGHT + VERTICAL_GAP)

        var attempts = 0
        while (attempts < 25 && existingPersons.any {
                abs(it.posX - candidateX) < CARD_WIDTH + 16f &&
                    abs(it.posY - candidateY) < CARD_HEIGHT + 16f
            }
        ) {
            candidateX += CARD_WIDTH + HORIZONTAL_GAP
            attempts++
        }
        return Pair(candidateX, candidateY)
    }
}
