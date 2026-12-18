package com.stammbaum.app.domain

import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.RelationshipType
import kotlin.math.abs

object AutoLayoutEngine {
    const val CARD_WIDTH = 220f
    const val CARD_HEIGHT = 116f
    const val HORIZONTAL_GAP = 56f
    const val PARTNER_GAP = 32f
    const val VERTICAL_GAP = 124f

    fun layout(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>,
        forceAll: Boolean = false
    ): List<PersonEntity> {
        if (persons.isEmpty()) return emptyList()

        val personIds = persons.map { it.id }.toSet()
        val generation = assignGenerations(persons, relationships)

        // Group persons by generation
        val rows = persons.groupBy { generation[it.id] ?: 0 }.toSortedMap()

        // Build partner adjacency for keeping partners side-by-side
        val partnerMap = mutableMapOf<String, MutableList<String>>()
        for (rel in relationships) {
            if (rel.type == RelationshipType.PARTNERSHIP &&
                rel.fromPersonId in personIds && rel.toPersonId in personIds
            ) {
                partnerMap.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
                partnerMap.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
            }
        }

        // Parent -> Children map for rough horizontal ordering
        val parentsOf = mutableMapOf<String, MutableList<String>>()
        for (rel in relationships) {
            if (rel.type == RelationshipType.PARENT_CHILD &&
                rel.fromPersonId in personIds && rel.toPersonId in personIds
            ) {
                parentsOf.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
            }
        }

        val minGen = rows.keys.firstOrNull() ?: 0
        val computedPositions = mutableMapOf<String, Pair<Float, Float>>()

        for ((gen, rowPersons) in rows) {
            val y = (gen - minGen) * (CARD_HEIGHT + VERTICAL_GAP)

            // Order persons in row: cluster partners together, sorted by parent X if available
            val ordered = mutableListOf<PersonEntity>()
            val visited = mutableSetOf<String>()

            val sortedCandidates = rowPersons.sortedBy { person ->
                val parentXs = parentsOf[person.id]?.mapNotNull { computedPositions[it]?.first }
                if (!parentXs.isNullOrEmpty()) parentXs.average().toFloat() else person.createdAt.toFloat()
            }

            for (p in sortedCandidates) {
                if (!visited.add(p.id)) continue
                ordered.add(p)
                val partners = partnerMap[p.id].orEmpty()
                for (partnerId in partners) {
                    val partner = rowPersons.firstOrNull { it.id == partnerId }
                    if (partner != null && visited.add(partner.id)) {
                        ordered.add(partner)
                    }
                }
            }

            // Assign X coordinates centered around 0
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
            val offsetX = -totalWidth / 2f

            ordered.forEachIndexed { idx, person ->
                computedPositions[person.id] = Pair(xs[idx] + offsetX, y)
            }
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

    /**
     * Finds a non-overlapping position near an anchor person (or origin) when quickly adding
     * a new person without disrupting existing pinned nodes.
     */
    fun suggestPositionNear(
        anchor: PersonEntity?,
        relativeDirection: Int, // -1 = above (parent), 0 = beside (partner/sibling), +1 = below (child)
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

        // Nudge horizontally if overlapping an existing card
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
                        ExtendedSubType.COUSIN, ExtendedSubType.CUSTOM -> 0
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
