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

    data class ManualLayoutOrder(
        val siblingRank: Map<String, Int> = emptyMap(),
        val coupleOrder: Map<String, Pair<String, String>> = emptyMap()
    )

    fun layout(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>,
        forceAll: Boolean = false,
        manualOrder: ManualLayoutOrder = ManualLayoutOrder()
    ): List<PersonEntity> {
        if (persons.isEmpty()) return emptyList()

        val sortedPersons = persons.sortedBy { it.id }
        val sortedRelationships = relationships.sortedBy { it.id }

        val personIds = sortedPersons.map { it.id }.toSet()
        val personMap = sortedPersons.associateBy { it.id }

        // 1st-degree adjacency (PARENT_CHILD, PARTNERSHIP, co-parents)
        val firstDegAdj = mutableMapOf<String, MutableSet<String>>()
        val partnerMap = mutableMapOf<String, MutableList<String>>()
        val parentsOf = mutableMapOf<String, MutableList<String>>()
        val childrenOf = mutableMapOf<String, MutableList<String>>()
        val extendedNeighbors = mutableMapOf<String, MutableList<String>>()

        for (rel in sortedRelationships) {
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

        // Step 1: Decompose into 1st-degree components (R29=false: preserve natural order)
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

        val sortedFirstDeg = firstDegComponents
        val componentToGroupIdx = mutableMapOf<String, Int>()
        sortedFirstDeg.forEachIndexed { idx, comp ->
            comp.forEach { componentToGroupIdx[it.id] = idx }
        }

        // Step 2: Lay out each 1st-degree component as mini-trees + R35 sideways shift
        val componentBlocks = sortedFirstDeg.map { comp ->
            val pos = layoutFirstDegreeComponentAsMiniTrees(
                comp = comp,
                parentsOf = parentsOf,
                childrenOf = childrenOf,
                partnerMap = partnerMap,
                manualOrder = manualOrder
            )
            shiftBlockingSubtreesSideways(comp, pos, parentsOf, childrenOf, partnerMap)
            pos
        }.toMutableList()

        // Step 3: Group components connected via EXTENDED links (R11=true)
        val mergedInto = mutableMapOf<Int, Int>()
        for (idx in sortedFirstDeg.indices) {
            val comp = sortedFirstDeg[idx]
            val anchorTargetIdx = comp.asSequence()
                .flatMap { p -> extendedNeighbors[p.id].orEmpty().asSequence() }
                .mapNotNull { neighborId -> componentToGroupIdx[neighborId] }
                .firstOrNull { targetIdx -> targetIdx < idx }

            if (anchorTargetIdx != null) {
                val rootTarget = generateSequence(anchorTargetIdx) { mergedInto[it] }.last()
                val targetPositions = componentBlocks[rootTarget]
                val smallPositions = componentBlocks[idx]

                val extPair = comp.firstNotNullOfOrNull { p ->
                    val targetId = extendedNeighbors[p.id].orEmpty().firstOrNull { it in targetPositions }
                    if (targetId != null) p.id to targetId else null
                }

                if (extPair != null) {
                    val (smallAnchorId, targetAnchorId) = extPair
                    val targetPt = targetPositions.getValue(targetAnchorId)
                    val smallAnchorPt = smallPositions.getValue(smallAnchorId)

                    val block = MiniTreeBlock(smallPositions.toMutableMap(), emptySet())
                    val existingBox = MiniTreeBlock(targetPositions.toMutableMap(), emptySet()).boundingBox()
                    val dy = targetPt.second - smallAnchorPt.second
                    val dx = (targetPt.first + CARD_WIDTH + HORIZONTAL_GAP) - smallAnchorPt.first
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

        // Step 4: Stack remaining top-level family blocks vertically (R12=false)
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

        val targetRowWidth = 1f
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

        // R39: Orient couples toward their EXTENDED relatives (unless manually ordered)
        val visitedExt = mutableSetOf<String>()
        fun avgExtX(id: String): Float? {
            val nids = extendedNeighbors[id].orEmpty().filter { it in finalPositions }
            if (nids.isEmpty()) return null
            return nids.sumOf { finalPositions.getValue(it).first.toDouble() }.toFloat() / nids.size
        }
        for (p in persons) {
            if (p.id in visitedExt) continue
            val pPt = finalPositions[p.id] ?: continue
            val partnerId = partnerMap[p.id].orEmpty().firstOrNull { pid ->
                if (pid in visitedExt) return@firstOrNull false
                val qPt = finalPositions[pid] ?: return@firstOrNull false
                abs(qPt.second - pPt.second) < 10f && abs(abs(qPt.first - pPt.first) - (CARD_WIDTH + PARTNER_GAP)) < 24f
            } ?: continue
            visitedExt.add(p.id)
            visitedExt.add(partnerId)
            val pairKey = listOf(p.id, partnerId).sorted().joinToString("::")
            if (pairKey in manualOrder.coupleOrder) continue
            val qPt = finalPositions.getValue(partnerId)
            val extP = avgExtX(p.id)
            val extQ = avgExtX(partnerId)
            val midX = (pPt.first + qPt.first) / 2f
            if (extP != null && extQ == null) {
                if ((extP > midX + 20f && pPt.first < qPt.first) || (extP < midX - 20f && pPt.first > qPt.first)) {
                    finalPositions[p.id] = Pair(qPt.first, pPt.second)
                    finalPositions[partnerId] = Pair(pPt.first, qPt.second)
                }
            } else if (extQ != null && extP == null) {
                if ((extQ > midX + 20f && qPt.first < pPt.first) || (extQ < midX - 20f && qPt.first > pPt.first)) {
                    finalPositions[p.id] = Pair(qPt.first, pPt.second)
                    finalPositions[partnerId] = Pair(pPt.first, qPt.second)
                }
            }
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
    private fun shiftBlockingSubtreesSideways(
        comp: List<PersonEntity>,
        pos: MutableMap<String, Pair<Float, Float>>,
        parentsOf: Map<String, List<String>>,
        childrenOf: Map<String, List<String>>,
        partnerMap: Map<String, List<String>>
    ) {
        val compIds = comp.map { it.id }.toSet()
        fun collectSubtree(rootId: String): Set<String> {
            val sub = mutableSetOf(rootId)
            val q = ArrayDeque<String>()
            q.add(rootId)
            while (q.isNotEmpty()) {
                val id = q.removeFirst()
                for (pid in partnerMap[id].orEmpty()) {
                    if (pid in compIds && sub.add(pid)) q.add(pid)
                }
                for (cid in childrenOf[id].orEmpty()) {
                    if (cid in compIds && sub.add(cid)) q.add(cid)
                }
            }
            return sub
        }

        fun canShift(sub: Set<String>, dx: Float): Boolean {
            for (id in sub) {
                val pt = pos[id] ?: continue
                val nx = pt.first + dx
                val ny = pt.second
                for (other in comp) {
                    if (other.id in sub) continue
                    val oPt = pos[other.id] ?: continue
                    if (nx < oPt.first + CARD_WIDTH + HORIZONTAL_GAP &&
                        nx + CARD_WIDTH + HORIZONTAL_GAP > oPt.first &&
                        ny < oPt.second + CARD_HEIGHT + 16f &&
                        ny + CARD_HEIGHT + 16f > oPt.second
                    ) {
                        return false
                    }
                }
            }
            return true
        }

        val step = CARD_WIDTH + HORIZONTAL_GAP
        for (pass in 0 until 4) {
            var moved = false
            for (p in comp) {
                val pPt = pos[p.id] ?: continue
                val pParents = parentsOf[p.id].orEmpty().filter { it in compIds && it in pos }
                if (pParents.isEmpty()) continue
                val lineX = pPt.first + CARD_WIDTH / 2f
                val parentBottomY = pParents.minOf { pos.getValue(it).second } + AVATAR_SIZE / 2f
                val childTopY = pPt.second
                if (childTopY <= parentBottomY + 12f) continue

                val blocker = comp.firstOrNull { b ->
                    if (b.id == p.id || b.id in pParents) return@firstOrNull false
                    val bPt = pos[b.id] ?: return@firstOrNull false
                    lineX >= bPt.first - 10f &&
                        lineX <= bPt.first + CARD_WIDTH + 10f &&
                        bPt.second + CARD_HEIGHT + 8f > parentBottomY &&
                        bPt.second - 8f < childTopY
                } ?: continue

                val sub = collectSubtree(p.id)
                val blockerGroup = mutableSetOf(blocker.id)
                for (pid in partnerMap[blocker.id].orEmpty()) {
                    if (pid in compIds && pid !in sub) blockerGroup.add(pid)
                }
                for (parId in parentsOf[blocker.id].orEmpty()) {
                    if (parId in compIds && parId !in sub) {
                        blockerGroup.add(parId)
                        for (sibId in childrenOf[parId].orEmpty()) {
                            if (sibId in compIds && sibId !in sub) blockerGroup.add(sibId)
                        }
                    }
                }

                val targetGroup = if (blockerGroup.size <= sub.size) blockerGroup else sub
                for (k in 1..10) {
                    val rightDx = k * step
                    val leftDx = -k * step
                    if (canShift(targetGroup, rightDx)) {
                        for (id in targetGroup) {
                            pos[id]?.let { pos[id] = Pair(it.first + rightDx, it.second) }
                        }
                        moved = true
                        break
                    }
                    if (canShift(targetGroup, leftDx)) {
                        for (id in targetGroup) {
                            pos[id]?.let { pos[id] = Pair(it.first + leftDx, it.second) }
                        }
                        moved = true
                        break
                    }
                }
                if (moved) break
            }
            if (!moved) break
        }
    }

    private fun layoutFirstDegreeComponentAsMiniTrees(
        comp: List<PersonEntity>,
        parentsOf: Map<String, List<String>>,
        childrenOf: Map<String, List<String>>,
        partnerMap: Map<String, List<String>>,
        manualOrder: ManualLayoutOrder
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
            val roots = remaining.filter { p ->
                parentsOf[p.id].orEmpty().none { it in compIds && it !in placed }
            }.ifEmpty { remaining }

            val bestRoot = roots.minWithOrNull(
                compareByDescending<PersonEntity> { descendantCount(it.id) }
                    .thenBy { it.updatedAt }
            ) ?: break

            val blockPositions = mutableMapOf<String, Pair<Float, Float>>()
            val blockLocalPlaced = mutableSetOf<String>()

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
                partnerOnLeft = false,
                manualOrder = manualOrder
            )

            placed.addAll(blockLocalPlaced)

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
        partnerOnLeft: Boolean,
        manualOrder: ManualLayoutOrder
    ): Pair<Float, Float> {
        localPlaced.add(rootId)

        val partnerId = partnerMap[rootId].orEmpty()
            .firstOrNull { it in compIds && it !in globalPlaced && it !in localPlaced }

        if (partnerId != null) {
            localPlaced.add(partnerId)
        }

        val coupleIds = if (partnerId != null) listOf(rootId, partnerId) else listOf(rootId)
        val coupleWidth = if (partnerId != null) CARD_WIDTH * 2f + PARTNER_GAP else CARD_WIDTH

        // R5: sort by birth year; R32: bridgeCouplesBetweenFamilies; R36: singlesAwayFromBridges; manualOrder override
        var rawChildren = coupleIds
            .flatMap { pid -> childrenOf[pid].orEmpty() }
            .distinct()
            .filter { it in compIds && it !in globalPlaced && it !in localPlaced }
            .sortedBy { personMap[it]?.birthDate?.year ?: 9999 }

        if (rawChildren.size > 1) {
            fun hasPartnerWithParents(cid: String): Int {
                val p = partnerMap[cid].orEmpty().firstOrNull { it in compIds } ?: return 0
                val pParents = parentsOf[p].orEmpty().filter { it in compIds }
                if (pParents.isEmpty()) return 0
                return if (pParents.any { it in globalPlaced }) -1 else 1
            }
            rawChildren = rawChildren.sortedBy { hasPartnerWithParents(it) }

            val hasPartner = { cid: String -> partnerMap[cid].orEmpty().any { it in compIds } }
            rawChildren = rawChildren.sortedBy { if (hasPartner(it)) 0 else 1 }

            if (rawChildren.any { it in manualOrder.siblingRank }) {
                val fallback = rawChildren.withIndex().associate { (i, id) -> id to i * 100 }
                rawChildren = rawChildren.sortedBy { manualOrder.siblingRank[it] ?: fallback.getValue(it) }
            }
        }

        val effectivePartnerOnLeft = if (partnerId != null) {
            val pairKey = listOf(rootId, partnerId).sorted().joinToString("::")
            val explicit = manualOrder.coupleOrder[pairKey]
            when {
                explicit != null && explicit.first == partnerId -> true
                explicit != null && explicit.first == rootId -> false
                else -> partnerOnLeft
            }
        } else {
            partnerOnLeft
        }

        if (rawChildren.isEmpty()) {
            placeCouple(rootId, partnerId, effectivePartnerOnLeft, startX, y, outPositions)
            return Pair(startX, startX + coupleWidth)
        }

        // R4=false (compactChildren=false): wider gap between child subtrees
        val hGap = HORIZONTAL_GAP * 2.1f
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
                partnerOnLeft = placePartnerLeft,
                manualOrder = manualOrder
            )
            childRanges.add(range)
            cursorX = range.second + hGap
        }

        val childrenMinX = childRanges.minOfOrNull { it.first } ?: startX
        val childrenMaxX = childRanges.maxOfOrNull { it.second } ?: (startX + coupleWidth)
        val childrenMidX = (childrenMinX + childrenMaxX) / 2f

        var coupleLeft = childrenMidX - coupleWidth / 2f
        if (coupleLeft < startX) {
            val shift = startX - coupleLeft
            shiftSubtreeX(rawChildren, outPositions, shift, childrenOf, partnerMap, localPlaced)
            coupleLeft = startX
            val newMaxX = max(childrenMaxX + shift, coupleLeft + coupleWidth)
            placeCouple(rootId, partnerId, effectivePartnerOnLeft, coupleLeft, y, outPositions)
            return Pair(startX, newMaxX)
        }

        placeCouple(rootId, partnerId, effectivePartnerOnLeft, coupleLeft, y, outPositions)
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
