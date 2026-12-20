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

        // Tomke and Enno (partners) stay side-by-side without Ella in between
        val tomkeX = laidOut.getValue("tomke").posX
        assertThat(ellaX !in minOf(tomkeX, ennoX)..maxOf(tomkeX, ennoX)).isTrue()
        assertThat(abs(ennoX - amkeX)).isGreaterThan(0f)

        // Joachim must NOT be placed between sisters Gudrun and Claudia
        val gudrunX = laidOut.getValue("gudrun").posX
        val claudiaX = laidOut.getValue("claudia").posX
        val joachimX = laidOut.getValue("joachim").posX
        val minSister = minOf(gudrunX, claudiaX)
        val maxSister = maxOf(gudrunX, claudiaX)
        assertThat(joachimX !in minSister..maxSister).isTrue()
    }

    @Test
    fun exact25PersonTreeAvoidsUpperAndMiddleCrossings() {
        val wilma = PersonEntity(id = "wilma", firstName = "Wilma", lastName = "Remmers")
        val weekeline = PersonEntity(id = "weekeline", firstName = "Weekeline", lastName = "Müller")
        val christianSr = PersonEntity(id = "christianSr", firstName = "Christian", lastName = "Grensemann")
        val elfriede = PersonEntity(id = "elfriede", firstName = "Elfriede", lastName = "Grensemann")

        val joachim = PersonEntity(id = "joachim", firstName = "Joachim", lastName = "Pottast")
        val gudrun = PersonEntity(id = "gudrun", firstName = "Gudrun", lastName = "Remmers-Pottast")
        val claudia = PersonEntity(id = "claudia", firstName = "Claudia", lastName = "Remmers-Müller")
        val folker = PersonEntity(id = "folker", firstName = "Folker", lastName = "Müller")
        val jans = PersonEntity(id = "jans", firstName = "Jans", lastName = "Müller")
        val sylvia = PersonEntity(id = "sylvia", firstName = "Sylvia", lastName = "Müller")
        val christa = PersonEntity(id = "christa", firstName = "Christa", lastName = "Grensemann")
        val ewald = PersonEntity(id = "ewald", firstName = "Ewald", lastName = "Grensemann")
        val gerd = PersonEntity(id = "gerd", firstName = "Gerd", lastName = "Grensemann")
        val johanne = PersonEntity(id = "johanne", firstName = "Johanne", lastName = "Grensemann")
        val annemarie = PersonEntity(id = "annemarie", firstName = "Annemarie", lastName = "Grensemann")
        val holger = PersonEntity(id = "holger", firstName = "Holger", lastName = "Buller")

        val ella = PersonEntity(id = "ella", firstName = "Ella", lastName = "Pottast")
        val tomke = PersonEntity(id = "tomke", firstName = "Tomke", lastName = "Grensemann")
        val enno = PersonEntity(id = "enno", firstName = "Enno", lastName = "Grensemann")
        val amke = PersonEntity(id = "amke", firstName = "Amke", lastName = "Grensemann")
        val andreas = PersonEntity(id = "andreas", firstName = "Andreas", lastName = "Buß")
        val christianJr = PersonEntity(id = "christianJr", firstName = "Christian", lastName = "Grensemann")
        val angela = PersonEntity(id = "angela", firstName = "Angela", lastName = "Grensemann")

        val merle = PersonEntity(id = "merle", firstName = "Merle", lastName = "Buß")
        val marje = PersonEntity(id = "marje", firstName = "Marje", lastName = "Buß")

        val persons = listOf(
            wilma, weekeline, christianSr, elfriede,
            joachim, gudrun, claudia, folker, jans, sylvia, christa, ewald, gerd, johanne, annemarie, holger,
            ella, tomke, enno, amke, andreas, christianJr, angela,
            merle, marje
        )

        val rels = listOf(
            // Gen 0 -> Gen 1
            RelationshipEntity(fromPersonId = "wilma", toPersonId = "gudrun", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "wilma", toPersonId = "claudia", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "weekeline", toPersonId = "folker", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "weekeline", toPersonId = "jans", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christianSr", toPersonId = "elfriede", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "christianSr", toPersonId = "ewald", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "elfriede", toPersonId = "ewald", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christianSr", toPersonId = "gerd", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "elfriede", toPersonId = "gerd", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christianSr", toPersonId = "annemarie", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "elfriede", toPersonId = "annemarie", type = RelationshipType.PARENT_CHILD),

            // Gen 1 partnerships
            RelationshipEntity(fromPersonId = "joachim", toPersonId = "gudrun", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "claudia", toPersonId = "folker", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "jans", toPersonId = "sylvia", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "christa", toPersonId = "ewald", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "gerd", toPersonId = "johanne", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "annemarie", toPersonId = "holger", type = RelationshipType.PARTNERSHIP),

            // Gen 1 -> Gen 2
            RelationshipEntity(fromPersonId = "gudrun", toPersonId = "ella", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "joachim", toPersonId = "ella", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "claudia", toPersonId = "tomke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "folker", toPersonId = "tomke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christa", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christa", toPersonId = "amke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "amke", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "gerd", toPersonId = "christianJr", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "johanne", toPersonId = "christianJr", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "gerd", toPersonId = "angela", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "johanne", toPersonId = "angela", type = RelationshipType.PARENT_CHILD),

            // Gen 2 partnerships & Gen 2 -> Gen 3
            RelationshipEntity(fromPersonId = "tomke", toPersonId = "enno", type = RelationshipType.PARTNERSHIP),
            RelationshipEntity(fromPersonId = "amke", toPersonId = "merle", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "andreas", toPersonId = "merle", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "amke", toPersonId = "marje", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "andreas", toPersonId = "marje", type = RelationshipType.PARENT_CHILD)
        )

        val laidOut = AutoLayoutEngine.layout(persons, rels, forceAll = true).associateBy { it.id }

        // 1. Christian & Elfriede must be to the right of Jans (so their stem doesn't cross Weekeline -> Folker/Jans)
        val weekelineX = laidOut.getValue("weekeline").posX
        val jansX = laidOut.getValue("jans").posX
        val christianSrX = laidOut.getValue("christianSr").posX
        assertThat(christianSrX).isGreaterThan(weekelineX)
        assertThat(christianSrX).isGreaterThan(jansX)

        // 2. Gerd & Johanne's children (Christian Jr, Angela) must be to the right of Ewald & Christa's children (Enno, Amke)
        val amkeX = laidOut.getValue("amke").posX
        val christianJrX = laidOut.getValue("christianJr").posX
        assertThat(christianJrX).isGreaterThan(amkeX)

        // 3. Couples (Tomke & Enno, Claudia & Folker) stay side-by-side and no cards overlap
        val tomkePos = laidOut.getValue("tomke")
        val ennoPos = laidOut.getValue("enno")
        val claudiaPos = laidOut.getValue("claudia")
        val folkerPos = laidOut.getValue("folker")
        assertThat(tomkePos.posY).isEqualTo(ennoPos.posY)
        assertThat(abs(tomkePos.posX - ennoPos.posX)).isAtMost(AutoLayoutEngine.CARD_WIDTH + AutoLayoutEngine.PARTNER_GAP + 2f)
        assertThat(claudiaPos.posY).isEqualTo(folkerPos.posY)
        assertThat(abs(claudiaPos.posX - folkerPos.posX)).isAtMost(AutoLayoutEngine.CARD_WIDTH + AutoLayoutEngine.PARTNER_GAP + 2f)

        val all = laidOut.values.toList()
        for (i in all.indices) {
            for (j in i + 1 until all.size) {
                val dx = abs(all[i].posX - all[j].posX)
                val dy = abs(all[i].posY - all[j].posY)
                assertThat(dx >= AutoLayoutEngine.CARD_WIDTH || dy >= AutoLayoutEngine.CARD_HEIGHT).isTrue()
            }
        }
    }

    @Test
    fun extendedOnlyRelativeIsPlacedAdjacentToExtendedAnchor() {
        val gerd = PersonEntity(id = "gerd", firstName = "Gerd", lastName = "G")
        val christoph = PersonEntity(id = "christoph", firstName = "Christoph", lastName = "G")
        val enno = PersonEntity(id = "enno", firstName = "Enno", lastName = "G")
        val alger = PersonEntity(id = "alger", firstName = "Alger", lastName = "X")

        val rels = listOf(
            RelationshipEntity(fromPersonId = "gerd", toPersonId = "christoph", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "gerd", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "christoph", toPersonId = "alger", type = RelationshipType.EXTENDED, subType = "COUSIN")
        )

        val laidOut = AutoLayoutEngine.layout(
            listOf(gerd, christoph, enno, alger),
            rels,
            forceAll = true
        ).associateBy { it.id }

        val christophPos = laidOut.getValue("christoph")
        val algerPos = laidOut.getValue("alger")
        assertThat(algerPos.posY).isEqualTo(christophPos.posY)
        assertThat(abs(algerPos.posX - christophPos.posX)).isLessThan(AutoLayoutEngine.CARD_WIDTH * 3.5f)
    }

    @Test
    fun packsDisconnectedGroupsIntoCompactTwoDimensionalGrid() {
        val persons = mutableListOf<PersonEntity>()
        val rels = mutableListOf<RelationshipEntity>()
        // Create 6 independent couples with a child each -> should wrap into > 1 row of groups
        for (g in 1..6) {
            val p1 = PersonEntity(id = "p1_$g", firstName = "P1_$g", lastName = "G$g")
            val p2 = PersonEntity(id = "p2_$g", firstName = "P2_$g", lastName = "G$g")
            val c = PersonEntity(id = "c_$g", firstName = "C_$g", lastName = "G$g")
            persons.addAll(listOf(p1, p2, c))
            rels.add(RelationshipEntity(fromPersonId = p1.id, toPersonId = p2.id, type = RelationshipType.PARTNERSHIP))
            rels.add(RelationshipEntity(fromPersonId = p1.id, toPersonId = c.id, type = RelationshipType.PARENT_CHILD))
            rels.add(RelationshipEntity(fromPersonId = p2.id, toPersonId = c.id, type = RelationshipType.PARENT_CHILD))
        }

        val laidOut = AutoLayoutEngine.layout(persons, rels, forceAll = true).associateBy { it.id }

        // Couples must remain side-by-side
        for (g in 1..6) {
            val a = laidOut.getValue("p1_$g")
            val b = laidOut.getValue("p2_$g")
            assertThat(a.posY).isEqualTo(b.posY)
            assertThat(abs(a.posX - b.posX)).isAtMost(AutoLayoutEngine.CARD_WIDTH + AutoLayoutEngine.PARTNER_GAP + 2f)
        }

        // Groups should wrap vertically into at least 2 shelf rows rather than one giant horizontal strip
        val distinctCoupleYs = (1..6).map { laidOut.getValue("p1_$it").posY }.distinct()
        assertThat(distinctCoupleYs.size).isAtLeast(2)
    }
}
