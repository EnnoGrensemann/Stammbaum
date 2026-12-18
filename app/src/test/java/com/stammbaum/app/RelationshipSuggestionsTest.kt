package com.stammbaum.app

import com.google.common.truth.Truth.assertThat
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.domain.RelationshipSuggestions
import com.stammbaum.app.ui.QuickRelationKind
import org.junit.Test

class RelationshipSuggestionsTest {

    @Test
    fun suggestsParentPartnerCoParentAndPartnerChild() {
        val ewald = PersonEntity(id = "ewald", firstName = "Ewald", lastName = "Grensemann")
        val christa = PersonEntity(id = "christa", firstName = "Christa", lastName = "Grensemann")
        val enno = PersonEntity(id = "enno", firstName = "Enno", lastName = "Grensemann")
        val amke = PersonEntity(id = "amke", firstName = "Amke", lastName = "Grensemann")
        val andreas = PersonEntity(id = "andreas", firstName = "Andreas", lastName = "Buß")
        val merle = PersonEntity(id = "merle", firstName = "Merle", lastName = "Buß")

        val persons = listOf(ewald, christa, enno, amke, andreas, merle)
        val rels = listOf(
            RelationshipEntity(
                fromPersonId = "ewald",
                toPersonId = "christa",
                type = RelationshipType.PARTNERSHIP,
                subType = PartnershipSubType.MARRIED.name
            ),
            RelationshipEntity(fromPersonId = "ewald", toPersonId = "enno", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "amke", toPersonId = "merle", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "andreas", toPersonId = "merle", type = RelationshipType.PARENT_CHILD)
        )

        // 1. Adding parent to Enno -> suggests Christa (partner of Ewald)
        val parentSug = RelationshipSuggestions.suggestCandidates(enno, QuickRelationKind.PARENT, persons, rels)
        assertThat(parentSug.first().person.id).isEqualTo("christa")
        assertThat(parentSug.first().reason).contains("Ewald")

        // 2. Adding partner to Amke -> suggests Andreas (co-parent of Merle)
        val partnerSug = RelationshipSuggestions.suggestCandidates(amke, QuickRelationKind.PARTNER, persons, rels)
        assertThat(partnerSug.first().person.id).isEqualTo("andreas")
        assertThat(partnerSug.first().reason).contains("Merle")

        // 3. Adding child to Christa -> suggests Enno (child of Ewald)
        val childSug = RelationshipSuggestions.suggestCandidates(christa, QuickRelationKind.CHILD, persons, rels)
        assertThat(childSug.first().person.id).isEqualTo("enno")
        assertThat(childSug.first().reason).contains("Ewald")
    }
}
