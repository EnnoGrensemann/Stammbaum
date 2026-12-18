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

    @Test
    fun clustersCoParentsSideBySideEvenWithoutPartnershipRecord() {
        val ewald = PersonEntity(id = "ewald", firstName = "Ewald", lastName = "G")
        val amke = PersonEntity(id = "amke", firstName = "Amke", lastName = "G")
        val enno = PersonEntity(id = "enno", firstName = "Enno", lastName = "G")
        val tomke = PersonEntity(id = "tomke", firstName = "Tomke", lastName = "G")
        val andreas = PersonEntity(id = "andreas", firstName = "Andreas", lastName = "B")
        val merle = PersonEntity(id = "merle", firstName = "Merle", lastName = "B")

        val rels = listOf(
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "amke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "enno", toPersonId = "tomke", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "amke", toPersonId = "merle", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "andreas", toPersonId = "merle", type = RelationshipType.PARENT_CHILD)
        )

        val laidOut = AutoLayoutEngine.layout(
            listOf(ewald, amke, enno, tomke, andreas, merle),
            rels,
            forceAll = true
        ).associateBy { it.id }

        val amkeX = laidOut.getValue("amke").posX
        val andreasX = laidOut.getValue("andreas").posX
        val ennoX = laidOut.getValue("enno").posX
        val tomkeX = laidOut.getValue("tomke").posX

        // Amke and Andreas must be adjacent (neither Enno nor Tomke between them)
        val minCo = minOf(amkeX, andreasX)
        val maxCo = maxOf(amkeX, andreasX)
        assertThat(ennoX !in minCo..maxCo).isTrue()
        assertThat(tomkeX !in minCo..maxCo).isTrue()
    }

    @Test
    fun avoidsSplittingSiblingsWhenGrandparentAdded() {
        val wilma = PersonEntity(id = "wilma", firstName = "Wilma", lastName = "R")
        val claudia = PersonEntity(id = "claudia", firstName = "Claudia", lastName = "R")
        val folker = PersonEntity(id = "folker", firstName = "Folker", lastName = "M")
        val gudrun = PersonEntity(id = "gudrun", firstName = "Gudrun", lastName = "R")
        val joachim = PersonEntity(id = "joachim", firstName = "Joachim", lastName = "P")
        val ewald = PersonEntity(id = "ewald", firstName = "Ewald", lastName = "G")
        val christa = PersonEntity(id = "christa", firstName = "Christa", lastName = "G")
        val tomke = PersonEntity(id = "tomke", firstName = "Tomke", lastName = "G")
        val enno = PersonEntity(id = "enno", firstName = "Enno", lastName = "G")
        val ella = PersonEntity(id = "ella", firstName = "Ella", lastName = "P")
        val amke = PersonEntity(id = "amke", firstName = "Amke", lastName = "G")

        val rels = listOf(
            RelationshipEntity(fromPersonId = "wilma", toPersonId = "claudia", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "wilma", toPersonId = "gudrun", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "claudia", toPersonId = "folker", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "gudrun", toPersonId = "joachim", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "christa", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "claudia", toPersonId = "tomke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "folker", toPersonId = "tomke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "gudrun", toPersonId = "ella", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "joachim", toPersonId = "ella", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christa", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "amke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christa", toPersonId = "amke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "tomke", toPersonId = "enno", type = RelationshipType.PARTNERSHIP)
        )

        val laidOut = AutoLayoutEngine.layout(
            listOf(wilma, claudia, folker, gudrun, joachim, ewald, christa, tomke, enno, ella, amke),
            rels,
            forceAll = true
        ).associateBy { it.id }

        val ellaX = laidOut.getValue("ella").posX
        val ennoX = laidOut.getValue("enno").posX
        val amkeX = laidOut.getValue("amke").posX

        // Ella must NOT be placed between Enno and Amke
        val minSib = minOf(ennoX, amkeX)
        val maxSib = maxOf(ennoX, amkeX)
        assertThat(ellaX !in minSib..maxSib).isTrue()

        // Joachim must NOT be placed between sisters Gudrun and Claudia
        val gudrunX = laidOut.getValue("gudrun").posX
        val claudiaX = laidOut.getValue("claudia").posX
        val joachimX = laidOut.getValue("joachim").posX
        val minSister = minOf(gudrunX, claudiaX)
        val maxSister = maxOf(gudrunX, claudiaX)
        assertThat(joachimX !in minSister..maxSister).isTrue()
    }
}
