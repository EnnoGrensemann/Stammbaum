package com.stammbaum.app

import com.google.common.truth.Truth.assertThat
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.domain.AutoLayoutEngine
import org.junit.Test
import kotlin.math.abs

class AutoLayoutEngineTest {

    @Test
    fun placesParentsAboveChildrenAndPartnersOnSameRowWithoutOverlap() {
        val p1 = PersonEntity(id = "p1", firstName = "Anna", lastName = "M")
        val p2 = PersonEntity(id = "p2", firstName = "Max", lastName = "M")
        val c1 = PersonEntity(id = "c1", firstName = "Lena", lastName = "M")

        val rels = listOf(
            RelationshipEntity(fromPersonId = "p1", toPersonId = "p2", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "p1", toPersonId = "c1", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "p2", toPersonId = "c1", type = RelationshipType.PARENT_CHILD)
        )

        val laidOut = AutoLayoutEngine.layout(listOf(p1, p2, c1), rels, forceAll = true)
            .associateBy { it.id }

        val a = laidOut.getValue("p1")
        val b = laidOut.getValue("p2")
        val c = laidOut.getValue("c1")

        assertThat(a.posY).isEqualTo(b.posY)
        assertThat(abs(a.posX - b.posX)).isAtLeast(AutoLayoutEngine.CARD_WIDTH)
        assertThat(c.posY).isGreaterThan(a.posY)
    }
}
