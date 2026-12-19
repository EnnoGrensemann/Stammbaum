package com.stammbaum.app.domain

import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.CanvasViewMode
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.data.model.RelationshipType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

data class MindmapEdge(
    val fromId: String,
    val toId: String,
    val label: String? = null,
    val isDashed: Boolean = false
)

data class MindmapLayoutResult(
    val persons: List<PersonEntity>,
    val edges: List<MindmapEdge>,
    val focusId: String? = null
)

object MindmapLayoutEngine {

    fun compute(
        mode: CanvasViewMode,
        focusPersonId: String?,
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): MindmapLayoutResult {
        if (persons.isEmpty()) return MindmapLayoutResult(emptyList(), emptyList(), null)
        return when (mode) {
            CanvasViewMode.TREE -> MindmapLayoutResult(persons, emptyList(), null)
            CanvasViewMode.MINDMAP_FOCUS -> {
                val effectiveFocus = persons.firstOrNull { it.id == focusPersonId }?.id ?: persons.first().id
                layoutFocusRadial(effectiveFocus, persons, relationships)
            }
            CanvasViewMode.MINDMAP_NETWORK -> layoutForceNetwork(persons, relationships)
            CanvasViewMode.MINDMAP_HORIZONTAL -> layoutHorizontalTree(persons, relationships)
        }
    }

    private fun layoutFocusRadial(
        focusId: String,
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): MindmapLayoutResult {
        val personMap = persons.associateBy { it.id }
        val focusPerson = personMap[focusId] ?: return MindmapLayoutResult(persons, emptyList(), null)

        val resolved = RelationshipResolver.resolveForPerson(focusId, persons, relationships)
        val ring1 = resolved.map { it.person }.distinctBy { it.id }
        val ring1Ids = ring1.map { it.id }.toSet()
        val ring2 = persons.filter { it.id != focusId && it.id !in ring1Ids }

        val pos = mutableMapOf<String, Pair<Float, Float>>()
        pos[focusId] = Pair(0f, 0f)

        val ring1Radius = max(290f, ring1.size * 44f)
        ring1.forEachIndexed { idx, p ->
            val angle = (2.0 * PI * idx / max(1, ring1.size)) - PI / 2.0
            pos[p.id] = Pair(
                (ring1Radius * cos(angle)).toFloat(),
                (ring1Radius * sin(angle)).toFloat()
            )
        }

        val ring2Radius = ring1Radius + 280f
        // Order ring2 by their closest connected ring1 person's angle
        val adj = buildAdjacency(relationships)
        val ring2Ordered = ring2.sortedBy { p ->
            val neighbor = adj[p.id].orEmpty().firstOrNull { it in ring1Ids }
            val nPos = neighbor?.let { pos[it] }
            if (nPos != null) kotlin.math.atan2(nPos.second.toDouble(), nPos.first.toDouble())
            else p.createdAt.toDouble()
        }
        val ring2EffectiveRadius = max(ring2Radius, ring2Ordered.size * 38f)
        ring2Ordered.forEachIndexed { idx, p ->
            val angle = (2.0 * PI * idx / max(1, ring2Ordered.size)) - PI / 2.0
            pos[p.id] = Pair(
                (ring2EffectiveRadius * cos(angle)).toFloat(),
                (ring2EffectiveRadius * sin(angle)).toFloat()
            )
        }

        val edges = mutableListOf<MindmapEdge>()
        for (rel in resolved) {
            edges.add(
                MindmapEdge(
                    fromId = focusId,
                    toId = rel.person.id,
                    label = rel.label,
                    isDashed = rel.isDerived || rel.label.contains("Ex-Partner")
                )
            )
        }
        // Connect ring2 nodes to their ring1 neighbors softly
        val seenPairs = edges.map { setOf(it.fromId, it.toId) }.toMutableSet()
        for (rel in relationships) {
            val pair = setOf(rel.fromPersonId, rel.toPersonId)
            if (pair in seenPairs) continue
            if ((rel.fromPersonId in ring1Ids && rel.toPersonId !in ring1Ids && rel.toPersonId != focusId) ||
                (rel.toPersonId in ring1Ids && rel.fromPersonId !in ring1Ids && rel.fromPersonId != focusId) ||
                (rel.fromPersonId !in ring1Ids && rel.toPersonId !in ring1Ids && rel.fromPersonId != focusId && rel.toPersonId != focusId)
            ) {
                seenPairs.add(pair)
                edges.add(
                    MindmapEdge(
                        fromId = rel.fromPersonId,
                        toId = rel.toPersonId,
                        label = null,
                        isDashed = rel.type == RelationshipType.EXTENDED ||
                            (rel.type == RelationshipType.PARTNERSHIP && PartnershipSubType.fromName(rel.subType).isFormer)
                    )
                )
            }
        }

        val positioned = persons.map { p ->
            val (x, y) = pos[p.id] ?: Pair(0f, 0f)
            p.copy(posX = x, posY = y)
        }
        return MindmapLayoutResult(positioned, edges, focusPerson.id)
    }

    private fun layoutForceNetwork(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): MindmapLayoutResult {
        val n = persons.size
        val indexById = persons.mapIndexed { idx, p -> p.id to idx }.toMap()
        val xs = FloatArray(n)
        val ys = FloatArray(n)

        val initRadius = max(220f, n * 34f)
        for (i in 0 until n) {
            val angle = 2.0 * PI * i / max(1, n)
            xs[i] = (initRadius * cos(angle)).toFloat()
            ys[i] = (initRadius * sin(angle)).toFloat()
        }

        val edgePairs = relationships.mapNotNull { rel ->
            val u = indexById[rel.fromPersonId]
            val v = indexById[rel.toPersonId]
            if (u != null && v != null && u != v) u to v else null
        }.distinct()

        val minDist = AutoLayoutEngine.CARD_WIDTH + 48f
        val idealEdgeLen = AutoLayoutEngine.CARD_WIDTH + 90f

        for (iter in 0 until 140) {
            val fx = FloatArray(n)
            val fy = FloatArray(n)

            // Repulsion between all node pairs
            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    val dx = xs[i] - xs[j]
                    val dy = ys[i] - ys[j]
                    val dist = hypot(dx, dy).coerceAtLeast(1f)
                    val repulse = (minDist * minDist * 1.4f) / (dist * dist) * 18f
                    val rx = (dx / dist) * repulse
                    val ry = (dy / dist) * repulse
                    fx[i] += rx
                    fy[i] += ry
                    fx[j] -= rx
                    fy[j] -= ry
                }
            }

            // Spring attraction along edges
            for ((u, v) in edgePairs) {
                val dx = xs[v] - xs[u]
                val dy = ys[v] - ys[u]
                val dist = hypot(dx, dy).coerceAtLeast(1f)
                val force = (dist - idealEdgeLen) * 0.08f
                val ax = (dx / dist) * force
                val ay = (dy / dist) * force
                fx[u] += ax
                fy[u] += ay
                fx[v] -= ax
                fy[v] -= ay
            }

            // Gentle centering gravity
            for (i in 0 until n) {
                fx[i] -= xs[i] * 0.015f
                fy[i] -= ys[i] * 0.015f
            }

            val stepLimit = (1f - iter / 160f) * 28f + 4f
            for (i in 0 until n) {
                val mag = hypot(fx[i], fy[i]).coerceAtLeast(1f)
                val scale = minOf(mag, stepLimit) / mag
                xs[i] += fx[i] * scale
                ys[i] += fy[i] * scale
            }
        }

        // Final overlap push
        for (pass in 0 until 20) {
            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    val dx = xs[i] - xs[j]
                    val dy = ys[i] - ys[j]
                    val dist = hypot(dx, dy).coerceAtLeast(1f)
                    if (dist < minDist) {
                        val push = (minDist - dist) / 2f + 1f
                        val px = (dx / dist) * push
                        val py = (dy / dist) * push
                        xs[i] += px
                        ys[i] += py
                        xs[j] -= px
                        ys[j] -= py
                    }
                }
            }
        }

        val positioned = persons.mapIndexed { idx, p ->
            p.copy(posX = xs[idx], posY = ys[idx])
        }
        val edges = relationships.mapNotNull { rel ->
            if (rel.fromPersonId in indexById && rel.toPersonId in indexById) {
                MindmapEdge(
                    fromId = rel.fromPersonId,
                    toId = rel.toPersonId,
                    label = if (rel.type == RelationshipType.EXTENDED) {
                        RelationshipResolver.formatExtendedLabel(
                            rel,
                            persons[indexById.getValue(rel.toPersonId)].gender,
                            isOtherTheDescribedTarget = true
                        )
                    } else null,
                    isDashed = rel.type == RelationshipType.EXTENDED ||
                        (rel.type == RelationshipType.PARTNERSHIP && PartnershipSubType.fromName(rel.subType).isFormer)
                )
            } else null
        }
        return MindmapLayoutResult(positioned, edges, null)
    }

    private fun layoutHorizontalTree(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): MindmapLayoutResult {
        val vertical = AutoLayoutEngine.layout(persons, relationships, forceAll = true)
        // Transpose X/Y cleanly: generation becomes horizontal X, sibling order becomes vertical Y
        val positioned = vertical.map { p ->
            p.copy(
                posX = p.posY * 1.35f,
                posY = p.posX * 0.92f
            )
        }
        val personSet = persons.map { it.id }.toSet()
        val edges = relationships.mapNotNull { rel ->
            if (rel.fromPersonId in personSet && rel.toPersonId in personSet) {
                MindmapEdge(
                    fromId = rel.fromPersonId,
                    toId = rel.toPersonId,
                    label = null,
                    isDashed = rel.type == RelationshipType.EXTENDED ||
                        (rel.type == RelationshipType.PARTNERSHIP && PartnershipSubType.fromName(rel.subType).isFormer)
                )
            } else null
        }
        return MindmapLayoutResult(positioned, edges, null)
    }

    private fun buildAdjacency(relationships: List<RelationshipEntity>): Map<String, List<String>> {
        val adj = mutableMapOf<String, MutableList<String>>()
        for (rel in relationships) {
            adj.getOrPut(rel.fromPersonId) { mutableListOf() }.add(rel.toPersonId)
            adj.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
        }
        return adj
    }
}
