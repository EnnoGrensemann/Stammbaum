package com.stammbaum.app

import com.google.common.truth.Truth.assertThat
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.CanvasViewMode
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.domain.AutoLayoutEngine
import com.stammbaum.app.domain.MindmapLayoutEngine
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class MindmapLayoutEngineTest {

    private fun sampleFamily(): Pair<List<PersonEntity>, List<RelationshipEntity>> {
        val ewald = PersonEntity(id = "ewald", firstName = "Ewald", lastName = "G", posX = 0f, posY = 0f)
        val christa = PersonEntity(id = "christa", firstName = "Christa", lastName = "G", posX = 250f, posY = 0f)
        val enno = PersonEntity(id = "enno", firstName = "Enno", lastName = "G", posX = 125f, posY = 200f)
        val tomke = PersonEntity(id = "tomke", firstName = "Tomke", lastName = "M", posX = 375f, posY = 200f)
        val christoph = PersonEntity(id = "christoph", firstName = "Christoph", lastName = "G", posX = 500f, posY = 0f)
        val alger = PersonEntity(id = "alger", firstName = "Alger", lastName = "X", posX = 750f, posY = 0f)

        val rels = listOf(
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "christa", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christa", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "enno", toPersonId = "tomke", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "christoph", toPersonId = "enno", type = RelationshipType.EXTENDED, subType = "COUSIN"),
            RelationshipEntity(fromPersonId = "christoph", toPersonId = "alger", type = RelationshipType.EXTENDED, subType = "COUSIN")
        )
        return listOf(ewald, christa, enno, tomke, christoph, alger) to rels
    }

    @Test
    fun treeModeReturnsInputPersonsWithoutEdges() {
        val (persons, rels) = sampleFamily()
        val result = MindmapLayoutEngine.compute(
            mode = CanvasViewMode.TREE,
            focusPersonId = "enno",
            persons = persons,
            relationships = rels
        )
        assertThat(result.persons).isEqualTo(persons)
        assertThat(result.edges).isEmpty()
    }

    @Test
    fun focusRadialPlacesFocusAtCenterAndDirectRelativesOnInnerRing() {
        val (persons, rels) = sampleFamily()
        val result = MindmapLayoutEngine.compute(
            mode = CanvasViewMode.MINDMAP_FOCUS,
            focusPersonId = "enno",
            persons = persons,
            relationships = rels
        )
        val byId = result.persons.associateBy { it.id }
        val focus = byId.getValue("enno")
        assertThat(focus.posX).isEqualTo(0f)
        assertThat(focus.posY).isEqualTo(0f)

        val distEwald = hypot(byId.getValue("ewald").posX.toDouble(), byId.getValue("ewald").posY.toDouble())
        val distAlger = hypot(byId.getValue("alger").posX.toDouble(), byId.getValue("alger").posY.toDouble())
        assertThat(distEwald).isGreaterThan(100.0)
        assertThat(distAlger).isGreaterThan(distEwald)
        assertThat(result.edges.any { it.fromId == "enno" && it.toId == "tomke" }).isTrue()
    }

    @Test
    fun forceNetworkSeparatesAllNodesWithoutOverlap() {
        val (persons, rels) = sampleFamily()
        val result = MindmapLayoutEngine.compute(
            mode = CanvasViewMode.MINDMAP_NETWORK,
            focusPersonId = "enno",
            persons = persons,
            relationships = rels
        )
        assertThat(result.persons).hasSize(persons.size)
        assertThat(result.edges).hasSize(rels.size)
        for (i in result.persons.indices) {
            for (j in i + 1 until result.persons.size) {
                val a = result.persons[i]
                val b = result.persons[j]
                val dx = abs(a.posX - b.posX)
                val dy = abs(a.posY - b.posY)
                assertThat(dx >= AutoLayoutEngine.CARD_WIDTH || dy >= AutoLayoutEngine.CARD_HEIGHT).isTrue()
            }
        }
    }

    @Test
    fun horizontalTreeAdvancesGenerationsLeftToRight() {
        val (persons, rels) = sampleFamily()
        val result = MindmapLayoutEngine.compute(
            mode = CanvasViewMode.MINDMAP_HORIZONTAL,
            focusPersonId = "enno",
            persons = persons,
            relationships = rels
        )
        val byId = result.persons.associateBy { it.id }
        assertThat(byId.getValue("enno").posX).isGreaterThan(byId.getValue("ewald").posX)
        assertThat(byId.getValue("enno").posX).isGreaterThan(byId.getValue("christa").posX)
        assertThat(result.edges).isNotEmpty()
    }

    @Test
    fun findShortestPathFindsShortestChainBetweenTwoPersons() {
        val (_, rels) = sampleFamily()
        val path = MindmapLayoutEngine.findShortestPath("tomke", "alger", rels)
        assertThat(path).isNotNull()
        assertThat(path!!.nodeIds).containsExactly("tomke", "enno", "christoph", "alger").inOrder()
        assertThat(path.edgePairs).contains("enno" to "christoph")
    }

    @Test
    fun edgesContainReadableTypeLabels() {
        val (persons, rels) = sampleFamily()
        val net = MindmapLayoutEngine.compute(CanvasViewMode.MINDMAP_NETWORK, null, persons, rels)
        assertThat(net.edges.all { it.typeLabel.isNotBlank() }).isTrue()
        assertThat(net.edges.all { it.relationshipId != null }).isTrue()
    }

    @Test
    fun redundantExtendedEdgeIsHiddenWhenFirstDegreePathExists() {
        val p1 = PersonEntity(id = "p1", firstName = "Parent", lastName = "A")
        val c1 = PersonEntity(id = "c1", firstName = "Child1", lastName = "A")
        val c2 = PersonEntity(id = "c2", firstName = "Child2", lastName = "A")
        val ext = PersonEntity(id = "ext", firstName = "Cousin", lastName = "B")

        val rels = listOf(
            RelationshipEntity(fromPersonId = "p1", toPersonId = "c1", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "p1", toPersonId = "c2", type = RelationshipType.PARENT_CHILD),
            // Redundant EXTENDED link between c1 and c2 (already connected via p1)
            RelationshipEntity(fromPersonId = "c1", toPersonId = "c2", type = RelationshipType.EXTENDED, subType = "SIBLING"),
            // True EXTENDED link to ext (no 1st-degree path)
            RelationshipEntity(fromPersonId = "c2", toPersonId = "ext", type = RelationshipType.EXTENDED, subType = "COUSIN")
        )

        val net = MindmapLayoutEngine.compute(CanvasViewMode.MINDMAP_NETWORK, null, listOf(p1, c1, c2, ext), rels)
        assertThat(net.edges.none {
            (it.fromId == "c1" && it.toId == "c2") || (it.fromId == "c2" && it.toId == "c1")
        }).isTrue()
        assertThat(net.edges.any {
            (it.fromId == "c2" && it.toId == "ext") || (it.fromId == "ext" && it.toId == "c2")
        }).isTrue()
    }
}
