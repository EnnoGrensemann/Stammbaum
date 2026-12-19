package com.stammbaum.app.domain

import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.RelationshipType
import kotlin.math.abs

object AutoLayoutEngine {
    const val CARD_WIDTH = 168f
    const val CARD_HEIGHT = 138f
    const val AVATAR_SIZE = 64f
    const val HORIZONTAL_GAP = 32f
    const val PARTNER_GAP = 28f
    const val VERTICAL_GAP = 76f

    const val COMPONENT_GAP = 96f

    fun layout(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>,
        forceAll: Boolean = false
    ): List<PersonEntity> {
        if (persons.isEmpty()) return emptyList()

        val personIds = persons.map { it.id }.toSet()
        val adj = mutableMapOf<String, MutableSet<String>>()
        for (rel in relationships) {
            if (rel.fromPersonId in personIds && rel.toPersonId in personIds) {
                adj.getOrPut(rel.fromPersonId) { mutableSetOf() }.add(rel.toPersonId)
                adj.getOrPut(rel.toPersonId) { mutableSetOf() }.add(rel.fromPersonId)
            }
        }

        // Decompose into connected family components so each group is compactly laid out
        val visited = mutableSetOf<String>()
        val components = mutableListOf<List<PersonEntity>>()
        val personMap = persons.associateBy { it.id }

        for (p in persons) {
            if (!visited.add(p.id)) continue
            val comp = mutableListOf<PersonEntity>()
            val queue = ArrayDeque<String>()
            queue.add(p.id)
            while (queue.isNotEmpty()) {
                val curr = queue.removeFirst()
                personMap[curr]?.let { comp.add(it) }
                for (next in adj[curr].orEmpty()) {
                    if (visited.add(next)) {
                        queue.add(next)
                    }
                }
            }
            components.add(comp)
        }

        // Sort largest components first for cleaner 2D packing
        val sortedComponents = components.sortedByDescending { it.size }
        val componentLayouts = sortedComponents.map { comp ->
            val compIds = comp.map { it.id }.toSet()
            val compRels = relationships.filter {
                it.fromPersonId in compIds && it.toPersonId in compIds
            }
            val rawPositions = layoutComponent(comp, compRels)
            val minX = rawPositions.values.minOfOrNull { it.first } ?: 0f
            val minY = rawPositions.values.minOfOrNull { it.second } ?: 0f
            val normalized = rawPositions.mapValues { (_, pt) ->
                Pair(pt.first - minX, pt.second - minY)
            }
            val width = (normalized.values.maxOfOrNull { it.first } ?: 0f) + CARD_WIDTH
            val height = (normalized.values.maxOfOrNull { it.second } ?: 0f) + CARD_HEIGHT
            Triple(normalized, width, height)
        }

        // Pack component blocks into a compact 2D shelf layout (not one giant horizontal line)
        val totalArea = componentLayouts.sumOf { (_, w, h) -> (w * h).toDouble() }
        val targetRowWidth = maxOf(1300f, kotlin.math.sqrt(totalArea).toFloat() * 1.45f)

        val finalPositions = mutableMapOf<String, Pair<Float, Float>>()
        var cursorX = 0f
        var cursorY = 0f
        var shelfHeight = 0f

        for ((positions, width, height) in componentLayouts) {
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

    private fun layoutComponent(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): Map<String, Pair<Float, Float>> {
        if (persons.isEmpty()) return emptyMap()

        val personIds = persons.map { it.id }.toSet()
        val generation = assignGenerations(persons, relationships)
        val rows = persons.groupBy { generation[it.id] ?: 0 }.toSortedMap()

        val partnerMap = mutableMapOf<String, MutableList<String>>()
        for (rel in relationships) {
            if (rel.type == RelationshipType.PARTNERSHIP &&
                rel.fromPersonId in personIds && rel.toPersonId in personIds
            ) {
                partnerMap.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
                partnerMap.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
            }
        }

        val parentsOf = mutableMapOf<String, MutableList<String>>()
        val childrenOf = mutableMapOf<String, MutableList<String>>()
        for (rel in relationships) {
            if (rel.type == RelationshipType.PARENT_CHILD &&
                rel.fromPersonId in personIds && rel.toPersonId in personIds
            ) {
                parentsOf.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
                childrenOf.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
            }
        }

        // Also treat co-parents (parents sharing a child) as a layout cluster so they stay side-by-side
        for ((_, pIds) in parentsOf) {
            val distinct = pIds.distinct()
            if (distinct.size >= 2) {
                val p1 = distinct[0]
                val p2 = distinct[1]
                if (p2 !in partnerMap[p1].orEmpty()) {
                    partnerMap.getOrPut(p1) { mutableListOf() }.add(p2)
                    partnerMap.getOrPut(p2) { mutableListOf() }.add(p1)
                }
            }
        }

        val extendedNeighbors = mutableMapOf<String, MutableList<String>>()
        for (rel in relationships) {
            if (rel.type == RelationshipType.EXTENDED &&
                rel.fromPersonId in personIds && rel.toPersonId in personIds
            ) {
                extendedNeighbors.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
                extendedNeighbors.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
            }
        }

        val minGen = rows.keys.firstOrNull() ?: 0
        val computedPositions = mutableMapOf<String, Pair<Float, Float>>()

        // Pass 1: Top-down ordering with partner clustering + parent barycenter
        val rowOrders = mutableMapOf<Int, MutableList<PersonEntity>>()
        val rowClusters = mutableMapOf<Int, MutableList<List<PersonEntity>>>()

        for ((gen, rowPersons) in rows) {
            val y = (gen - minGen) * (CARD_HEIGHT + VERTICAL_GAP)

            // Build partner clusters in this row
            val clusters = mutableListOf<List<PersonEntity>>()
            val visited = mutableSetOf<String>()
            val rowSet = rowPersons.map { it.id }.toSet()

            // Initial candidate order by parent barycenter (or createdAt)
            val candidates = rowPersons.sortedBy { person ->
                val pXs = parentsOf[person.id]?.mapNotNull { computedPositions[it]?.first }
                if (!pXs.isNullOrEmpty()) pXs.average().toFloat() else person.createdAt.toFloat()
            }

            for (p in candidates) {
                if (!visited.add(p.id)) continue
                val cluster = mutableListOf(p)
                for (partnerId in partnerMap[p.id].orEmpty()) {
                    if (partnerId in rowSet && visited.add(partnerId)) {
                        val partner = rowPersons.first { it.id == partnerId }
                        cluster.add(partner)
                    }
                }
                // Orient cluster left-to-right based on parent X so partner lines don't cross parent->child lines
                val oriented = if (cluster.size == 2) {
                    val x0 = parentsOf[cluster[0].id]?.mapNotNull { computedPositions[it]?.first }?.average()
                    val x1 = parentsOf[cluster[1].id]?.mapNotNull { computedPositions[it]?.first }?.average()
                    when {
                        x0 != null && x1 != null && x0 > x1 -> listOf(cluster[1], cluster[0])
                        x0 == null && x1 != null -> listOf(cluster[1], cluster[0])
                        else -> cluster
                    }
                } else {
                    cluster
                }
                clusters.add(oriented)
            }

            // Sort clusters by average parent X (if any), keeping connected clusters near each other
            val sortedClusters = clusters.sortedBy { cluster ->
                val allParentXs = cluster.flatMap { member ->
                    parentsOf[member.id]?.mapNotNull { computedPositions[it]?.first }.orEmpty()
                }
                if (allParentXs.isNotEmpty()) allParentXs.average().toFloat()
                else cluster.minOf { it.createdAt.toFloat() }
            }.toMutableList()

            // Adjacent swap pass to minimize crossings with the row above
            if (sortedClusters.size > 1) {
                var improved = true
                var passes = 0
                while (improved && passes < 8) {
                    improved = false
                    passes++
                    for (i in 0 until sortedClusters.size - 1) {
                        val flatBefore = sortedClusters.flatten()
                        val crossBefore = countRowCrossings(flatBefore, parentsOf, computedPositions)
                        val tmp = sortedClusters[i]
                        sortedClusters[i] = sortedClusters[i + 1]
                        sortedClusters[i + 1] = tmp
                        val flatAfter = sortedClusters.flatten()
                        val crossAfter = countRowCrossings(flatAfter, parentsOf, computedPositions)
                        if (crossAfter < crossBefore) {
                            improved = true
                        } else {
                            sortedClusters[i + 1] = sortedClusters[i]
                            sortedClusters[i] = tmp
                        }
                    }
                }
            }

            rowClusters[gen] = sortedClusters
            val ordered = sortedClusters.flatten().toMutableList()
            rowOrders[gen] = ordered
            assignRowPositions(ordered, y, partnerMap, computedPositions)
        }

        // Pass 2: Bottom-up optimization — order parent clusters so child rows have 0 crossings and 0 split siblings
        val reversedGens = rows.keys.sortedDescending()
        for (gen in reversedGens) {
            val clusters = rowClusters[gen] ?: continue
            val y = (gen - minGen) * (CARD_HEIGHT + VERTICAL_GAP)
            val childClusters = rowClusters[gen + 1]

            if (clusters.size > 1 && childClusters != null) {
                fun evaluateOrder(candidateClusters: List<List<PersonEntity>>): Int {
                    val tempPositions = computedPositions.toMutableMap()
                    assignRowPositions(candidateClusters.flatten(), y, partnerMap, tempPositions)

                    // Simulate child row ordering under candidate parent positions
                    val childY = (gen + 1 - minGen) * (CARD_HEIGHT + VERTICAL_GAP)
                    val simChildren = childClusters.map { cc ->
                        if (cc.size == 2) {
                            val x0 = parentsOf[cc[0].id]?.mapNotNull { tempPositions[it]?.first }?.average()
                            val x1 = parentsOf[cc[1].id]?.mapNotNull { tempPositions[it]?.first }?.average()
                            if (x0 != null && x1 != null && x0 > x1) listOf(cc[1], cc[0]) else cc
                        } else cc
                    }.sortedBy { cc ->
                        val allPX = cc.flatMap { m -> parentsOf[m.id]?.mapNotNull { tempPositions[it]?.first }.orEmpty() }
                        if (allPX.isNotEmpty()) allPX.average().toFloat() else cc.minOf { it.createdAt.toFloat() }
                    }
                    val flatChildren = simChildren.flatten()
                    assignRowPositions(flatChildren, childY, partnerMap, tempPositions)

                    val crossAbove = countRowCrossings(candidateClusters.flatten(), parentsOf, tempPositions)
                    val crossBelow = countRowCrossings(flatChildren, parentsOf, tempPositions)
                    val splitPenalty = countSplitSiblings(flatChildren, parentsOf)
                    return crossAbove * 10 + crossBelow * 10 + splitPenalty * 20
                }

                var bestOrder = clusters.toList()
                var bestCost = evaluateOrder(bestOrder)

                if (clusters.size <= 6) {
                    for (perm in permutations(clusters)) {
                        val cost = evaluateOrder(perm)
                        if (cost < bestCost) {
                            bestCost = cost
                            bestOrder = perm
                        }
                    }
                } else {
                    var improved = true
                    var passes = 0
                    val working = clusters.toMutableList()
                    while (improved && passes < 8) {
                        improved = false
                        passes++
                        for (i in 0 until working.size - 1) {
                            val tmp = working[i]
                            working[i] = working[i + 1]
                            working[i + 1] = tmp
                            val cost = evaluateOrder(working)
                            if (cost < bestCost) {
                                bestCost = cost
                                bestOrder = working.toList()
                                improved = true
                            } else {
                                working[i + 1] = working[i]
                                working[i] = tmp
                            }
                        }
                    }
                }
                clusters.clear()
                clusters.addAll(bestOrder)
            }

            orientTwoPersonClustersForSiblings(clusters, parentsOf)
            val ordered = clusters.flatten().toMutableList()
            rowOrders[gen] = ordered
            assignClustersCentered(clusters, y, computedPositions) { cluster ->
                val childCenters = cluster.flatMap { p ->
                    childrenOf[p.id]?.mapNotNull { cid ->
                        computedPositions[cid]?.first?.plus(CARD_WIDTH / 2f)
                    }.orEmpty()
                }
                if (childCenters.isNotEmpty()) childCenters.average().toFloat() else null
            }
        }

        // Pass 3: Re-align child rows centered under their parents (or extended relative if orphan)
        fun clusterAnchorX(cluster: List<PersonEntity>): Float? {
            val allParentXs = cluster.flatMap { member ->
                parentsOf[member.id]?.mapNotNull { computedPositions[it]?.first }.orEmpty()
            }
            if (allParentXs.isNotEmpty()) return allParentXs.average().toFloat()

            // Fallback: anchor via EXTENDED relative's parent X (or relative's X) so e.g. Alger sits next to Christoph
            val extParentXs = cluster.flatMap { member ->
                extendedNeighbors[member.id].orEmpty().flatMap { relId ->
                    parentsOf[relId]?.mapNotNull { computedPositions[it]?.first }
                        ?: listOfNotNull(computedPositions[relId]?.first)
                }
            }
            if (extParentXs.isNotEmpty()) return extParentXs.average().toFloat() + 1f
            return null
        }

        for ((gen, clusters) in rowClusters) {
            val y = (gen - minGen) * (CARD_HEIGHT + VERTICAL_GAP)
            if (clusters.size > 1 && gen > minGen) {
                clusters.sortBy { cluster ->
                    clusterAnchorX(cluster) ?: cluster.minOf { computedPositions[it.id]?.first ?: 0f }
                }
            }
            orientTwoPersonClustersForSiblings(clusters, parentsOf, computedPositions)
            val ordered = clusters.flatten().toMutableList()
            rowOrders[gen] = ordered
            if (gen > minGen) {
                assignClustersCentered(clusters, y, computedPositions) { cluster ->
                    val parentCenters = cluster.flatMap { member ->
                        parentsOf[member.id]?.mapNotNull { pid ->
                            computedPositions[pid]?.first?.plus(CARD_WIDTH / 2f)
                        }.orEmpty()
                    }
                    if (parentCenters.isNotEmpty()) {
                        parentCenters.average().toFloat()
                    } else {
                        clusterAnchorX(cluster)?.plus(CARD_WIDTH / 2f)
                    }
                }
            }
        }

        // Pass 4: Center root generation parents (gen == minGen) over their children
        val rootClusters = rowClusters[minGen]
        if (rootClusters != null) {
            val rootY = 0f
            assignClustersCentered(rootClusters, rootY, computedPositions) { cluster ->
                val childCenters = cluster.flatMap { p ->
                    childrenOf[p.id]?.mapNotNull { cid ->
                        computedPositions[cid]?.first?.plus(CARD_WIDTH / 2f)
                    }.orEmpty()
                }
                if (childCenters.isNotEmpty()) childCenters.average().toFloat() else null
            }
        }

        // Pass 5: Final top-down child-centering under final parent positions so children are always centered under their parents
        for ((gen, clusters) in rowClusters) {
            if (gen <= minGen) continue
            val y = (gen - minGen) * (CARD_HEIGHT + VERTICAL_GAP)
            assignClustersCentered(clusters, y, computedPositions) { cluster ->
                if (cluster.size == 2) {
                    val c0Parents = parentsOf[cluster[0].id].orEmpty()
                    val c1Parents = parentsOf[cluster[1].id].orEmpty()
                    val p0Center = c0Parents.mapNotNull { computedPositions[it]?.first?.plus(CARD_WIDTH / 2f) }
                        .takeIf { it.isNotEmpty() }?.average()?.toFloat()
                    val p1Center = c1Parents.mapNotNull { computedPositions[it]?.first?.plus(CARD_WIDTH / 2f) }
                        .takeIf { it.isNotEmpty() }?.average()?.toFloat()
                    val halfStep = (CARD_WIDTH + PARTNER_GAP) / 2f
                    when {
                        p0Center != null -> p0Center + halfStep
                        p1Center != null -> p1Center - halfStep
                        else -> clusterAnchorX(cluster)?.plus(CARD_WIDTH / 2f)
                    }
                } else {
                    val parentCenters = cluster.flatMap { member ->
                        parentsOf[member.id]?.mapNotNull { pid ->
                            computedPositions[pid]?.first?.plus(CARD_WIDTH / 2f)
                        }.orEmpty()
                    }
                    if (parentCenters.isNotEmpty()) {
                        parentCenters.average().toFloat()
                    } else {
                        val relCenters = cluster.flatMap { member ->
                            extendedNeighbors[member.id].orEmpty().mapNotNull { relId ->
                                computedPositions[relId]?.first?.plus(CARD_WIDTH / 2f)
                            }
                        }
                        if (relCenters.isNotEmpty()) relCenters.average().toFloat() + CARD_WIDTH + HORIZONTAL_GAP else null
                    }
                }
            }
        }

        return computedPositions
    }

    private fun assignClustersCentered(
        clusters: List<List<PersonEntity>>,
        y: Float,
        computedPositions: MutableMap<String, Pair<Float, Float>>,
        desiredCenterProvider: (List<PersonEntity>) -> Float?
    ) {
        if (clusters.isEmpty()) return

        fun clusterWidth(c: List<PersonEntity>): Float =
            c.size * CARD_WIDTH + (c.size - 1).coerceAtLeast(0) * PARTNER_GAP

        val widths = clusters.map { clusterWidth(it) }
        val desiredStarts = clusters.mapIndexed { idx, c ->
            desiredCenterProvider(c)?.let { center -> center - widths[idx] / 2f }
        }

        val starts = FloatArray(clusters.size)
        var cursor = 0f
        for (i in clusters.indices) {
            val ideal = desiredStarts[i]
            val start = if (ideal != null) {
                if (i == 0) ideal else maxOf(ideal, cursor)
            } else {
                if (i == 0) 0f else cursor
            }
            starts[i] = start
            cursor = start + widths[i] + HORIZONTAL_GAP
        }

        // Balance: if clusters were pushed right, pull back left where free space exists
        // and center the whole row if no desired centers were given
        val hasAnyDesired = desiredStarts.any { it != null }
        if (!hasAnyDesired) {
            val totalW = starts.last() + widths.last() - starts.first()
            val shift = -totalW / 2f - starts.first()
            for (i in starts.indices) starts[i] += shift
        } else {
            for (i in clusters.indices.reversed()) {
                val ideal = desiredStarts[i] ?: continue
                if (starts[i] > ideal) {
                    val minAllowed = if (i == 0) Float.NEGATIVE_INFINITY else starts[i - 1] + widths[i - 1] + HORIZONTAL_GAP
                    starts[i] = maxOf(ideal, minAllowed)
                }
            }
        }

        clusters.forEachIndexed { cIdx, cluster ->
            var x = starts[cIdx]
            cluster.forEachIndexed { mIdx, person ->
                computedPositions[person.id] = Pair(x, y)
                x += CARD_WIDTH + if (mIdx < cluster.lastIndex) PARTNER_GAP else 0f
            }
        }
    }

    private fun orientTwoPersonClustersForSiblings(
        clusters: MutableList<List<PersonEntity>>,
        parentsOf: Map<String, List<String>>,
        computedPositions: Map<String, Pair<Float, Float>> = emptyMap()
    ) {
        // Map each parent-set to the cluster indices containing its children
        val parentSetToClusterIndices = mutableMapOf<List<String>, MutableList<Int>>()
        clusters.forEachIndexed { cIdx, cluster ->
            for (member in cluster) {
                val pKey = parentsOf[member.id]?.distinct()?.sorted().orEmpty()
                if (pKey.isNotEmpty()) {
                    parentSetToClusterIndices.getOrPut(pKey) { mutableListOf() }.add(cIdx)
                }
            }
        }

        for (i in clusters.indices) {
            val c = clusters[i]
            if (c.size != 2) continue
            val p0 = parentsOf[c[0].id]?.distinct()?.sorted().orEmpty()
            val p1 = parentsOf[c[1].id]?.distinct()?.sorted().orEmpty()

            if (p0.isNotEmpty() && p1.isNotEmpty()) {
                val x0 = p0.mapNotNull { computedPositions[it]?.first }.average()
                val x1 = p1.mapNotNull { computedPositions[it]?.first }.average()
                if (!x0.isNaN() && !x1.isNaN() && x0 > x1) {
                    clusters[i] = listOf(c[1], c[0])
                }
            } else if (p0.isNotEmpty() && p1.isEmpty()) {
                // c[0] has parents, c[1] is married-in: put c[0] on the side facing its siblings
                val sibIndices = parentSetToClusterIndices[p0].orEmpty().filter { it != i }
                if (sibIndices.isNotEmpty()) {
                    val avgSibIdx = sibIndices.average()
                    if (avgSibIdx > i) {
                        // Siblings are to the right -> c[0] on right, married-in c[1] on left
                        clusters[i] = listOf(c[1], c[0])
                    }
                }
            } else if (p1.isNotEmpty() && p0.isEmpty()) {
                // c[1] has parents, c[0] is married-in: put c[1] on the side facing its siblings
                val sibIndices = parentSetToClusterIndices[p1].orEmpty().filter { it != i }
                if (sibIndices.isNotEmpty()) {
                    val avgSibIdx = sibIndices.average()
                    if (avgSibIdx < i) {
                        // Siblings are to the left -> c[1] on left, married-in c[0] on right
                        clusters[i] = listOf(c[1], c[0])
                    }
                }
            }
        }
    }

    private fun assignRowPositions(
        ordered: List<PersonEntity>,
        y: Float,
        partnerMap: Map<String, List<String>>,
        computedPositions: MutableMap<String, Pair<Float, Float>>,
        desiredCenterShift: List<Float>? = null
    ) {
        if (ordered.isEmpty()) return
        val xs = mutableListOf<Float>()
        var currentX = 0f
        for (i in ordered.indices) {
            if (i > 0) {
                val prev = ordered[i - 1]
                val curr = ordered[i]
                val arePartners = curr.id in partnerMap[prev.id].orEmpty()
                currentX += CARD_WIDTH + if (arePartners) PARTNER_GAP else HORIZONTAL_GAP
            }
            xs.add(currentX)
        }
        val totalWidth = (xs.lastOrNull() ?: 0f) + CARD_WIDTH
        val baseOffsetX = if (desiredCenterShift != null && desiredCenterShift.size == ordered.size) {
            val avgDesired = desiredCenterShift.average().toFloat()
            val avgCurrent = xs.average().toFloat()
            avgDesired - avgCurrent
        } else {
            -totalWidth / 2f
        }
        ordered.forEachIndexed { idx, person ->
            computedPositions[person.id] = Pair(xs[idx] + baseOffsetX, y)
        }
    }

    private fun countRowCrossings(
        row: List<PersonEntity>,
        parentsOf: Map<String, List<String>>,
        computedPositions: Map<String, Pair<Float, Float>>
    ): Int {
        val indexInRow = row.mapIndexed { idx, p -> p.id to idx }.toMap()
        val edges = mutableListOf<Pair<Float, Int>>()
        for (p in row) {
            val idx = indexInRow[p.id] ?: continue
            val parentXs = parentsOf[p.id]?.mapNotNull { computedPositions[it]?.first }.orEmpty()
            if (parentXs.isNotEmpty()) {
                edges.add(parentXs.average().toFloat() to idx)
            }
        }
        var crossings = 0
        for (i in edges.indices) {
            for (j in i + 1 until edges.size) {
                val (px1, cx1) = edges[i]
                val (px2, cx2) = edges[j]
                if ((px1 < px2 && cx1 > cx2) || (px1 > px2 && cx1 < cx2)) {
                    crossings++
                }
            }
        }
        return crossings
    }

    private fun countSplitSiblings(
        row: List<PersonEntity>,
        parentsOf: Map<String, List<String>>
    ): Int {
        val byParentSet = mutableMapOf<List<String>, MutableList<Int>>()
        row.forEachIndexed { idx, p ->
            val key = parentsOf[p.id]?.distinct()?.sorted().orEmpty()
            if (key.isNotEmpty()) {
                byParentSet.getOrPut(key) { mutableListOf() }.add(idx)
            }
        }
        var splits = 0
        for ((key, indices) in byParentSet) {
            if (indices.size < 2) continue
            val minIdx = indices.min()
            val maxIdx = indices.max()
            for (i in minIdx..maxIdx) {
                val otherKey = parentsOf[row[i].id]?.distinct()?.sorted().orEmpty()
                if (otherKey.isNotEmpty() && otherKey != key) {
                    splits++
                }
            }
        }
        return splits
    }

    private fun <T> permutations(items: List<T>): List<List<T>> {
        if (items.size <= 1) return listOf(items)
        val result = mutableListOf<List<T>>()
        for (i in items.indices) {
            val head = items[i]
            val rest = items.filterIndexed { index, _ -> index != i }
            for (perm in permutations(rest)) {
                result.add(listOf(head) + perm)
            }
        }
        return result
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

    private fun assignGenerations(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): Map<String, Int> {
        val gen = mutableMapOf<String, Int>()
        val adj = mutableMapOf<String, MutableList<Pair<String, Int>>>()

        for (rel in relationships) {
            when (rel.type) {
                RelationshipType.PARENT_CHILD -> {
                    adj.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId to +1)
                    adj.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId to -1)
                }
                RelationshipType.PARTNERSHIP -> {
                    adj.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId to 0)
                    adj.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId to 0)
                }
                RelationshipType.EXTENDED -> {
                    val delta = when (ExtendedSubType.fromName(rel.subType)) {
                        ExtendedSubType.AUNT_UNCLE -> -1
                        ExtendedSubType.GREAT_AUNT_UNCLE -> -2
                        ExtendedSubType.GRANDPARENT -> -2
                        ExtendedSubType.GREAT_GRANDPARENT -> -3
                        ExtendedSubType.NIECE_NEPHEW -> +1
                        ExtendedSubType.SIBLING,
                        ExtendedSubType.COUSIN,
                        ExtendedSubType.CUSTOM -> 0
                    }
                    adj.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId to delta)
                    adj.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId to -delta)
                }
            }
        }

        val queue = ArrayDeque<String>()
        for (p in persons) {
            if (p.id in gen) continue
            gen[p.id] = 0
            queue.add(p.id)
            while (queue.isNotEmpty()) {
                val curr = queue.removeFirst()
                val currGen = gen[curr] ?: 0
                for ((next, delta) in adj[curr].orEmpty()) {
                    if (next !in gen) {
                        gen[next] = currGen + delta
                        queue.add(next)
                    }
                }
            }
        }
        return gen
    }
}
