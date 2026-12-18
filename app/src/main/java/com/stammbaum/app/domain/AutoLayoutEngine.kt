package com.stammbaum.app.domain

import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.RelationshipType
import kotlin.math.abs

object AutoLayoutEngine {
    const val CARD_WIDTH = 156f
    const val CARD_HEIGHT = 132f
    const val AVATAR_SIZE = 64f
    const val HORIZONTAL_GAP = 32f
    const val PARTNER_GAP = 28f
    const val VERTICAL_GAP = 76f

    fun layout(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>,
        forceAll: Boolean = false
    ): List<PersonEntity> {
        if (persons.isEmpty()) return emptyList()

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

        // Pass 2: Bottom-up cluster-swap to minimize crossings with children below (e.g. when adding grandparents)
        val reversedGens = rows.keys.sortedDescending()
        for (gen in reversedGens) {
            val clusters = rowClusters[gen] ?: continue
            val y = (gen - minGen) * (CARD_HEIGHT + VERTICAL_GAP)
            if (clusters.size > 1) {
                var improved = true
                var passes = 0
                while (improved && passes < 8) {
                    improved = false
                    passes++
                    for (i in 0 until clusters.size - 1) {
                        val flatBefore = clusters.flatten()
                        val crossBefore = countRowCrossings(flatBefore, parentsOf, computedPositions) +
                            countRowCrossings(flatBefore, childrenOf, computedPositions)
                        val tmp = clusters[i]
                        clusters[i] = clusters[i + 1]
                        clusters[i + 1] = tmp
                        val flatAfter = clusters.flatten()
                        val crossAfter = countRowCrossings(flatAfter, parentsOf, computedPositions) +
                            countRowCrossings(flatAfter, childrenOf, computedPositions)
                        if (crossAfter < crossBefore) {
                            improved = true
                        } else {
                            clusters[i + 1] = clusters[i]
                            clusters[i] = tmp
                        }
                    }
                }
            }
            val ordered = clusters.flatten().toMutableList()
            rowOrders[gen] = ordered
            val desired = ordered.map { p ->
                val cXs = childrenOf[p.id]?.mapNotNull { computedPositions[it]?.first }
                if (!cXs.isNullOrEmpty()) cXs.average().toFloat() else computedPositions[p.id]?.first ?: 0f
            }
            assignRowPositions(ordered, y, partnerMap, computedPositions, desiredCenterShift = desired)
        }

        // Pass 3: Re-align child rows under the updated parent positions
        for ((gen, clusters) in rowClusters) {
            val y = (gen - minGen) * (CARD_HEIGHT + VERTICAL_GAP)
            if (clusters.size > 1) {
                // Re-sort clusters by updated parent X
                clusters.sortBy { cluster ->
                    val allParentXs = cluster.flatMap { member ->
                        parentsOf[member.id]?.mapNotNull { computedPositions[it]?.first }.orEmpty()
                    }
                    if (allParentXs.isNotEmpty()) allParentXs.average().toFloat()
                    else cluster.minOf { computedPositions[it.id]?.first ?: 0f }
                }
            }
            // Re-orient 2-person clusters to match updated parent X
            for (i in clusters.indices) {
                val c = clusters[i]
                if (c.size == 2) {
                    val x0 = parentsOf[c[0].id]?.mapNotNull { computedPositions[it]?.first }?.average()
                    val x1 = parentsOf[c[1].id]?.mapNotNull { computedPositions[it]?.first }?.average()
                    if (x0 != null && x1 != null && x0 > x1) {
                        clusters[i] = listOf(c[1], c[0])
                    }
                }
            }
            val ordered = clusters.flatten().toMutableList()
            rowOrders[gen] = ordered
            assignRowPositions(ordered, y, partnerMap, computedPositions)
        }

        return persons.map { person ->
            if (!forceAll && person.isPinnedPosition) {
                person
            } else {
                val (nx, ny) = computedPositions[person.id] ?: Pair(person.posX, person.posY)
                person.copy(
                    posX = nx,
                    posY = ny,
                    isPinnedPosition = if (forceAll) false else person.isPinnedPosition
                )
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
