package com.stammbaum.app

import com.google.common.truth.Truth.assertThat
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.domain.RelationshipResolver
import org.junit.Test

class RelationshipResolverTest {

    @Test
    fun resolvesDirectAndDerivedRelationships() {
        val grandma = PersonEntity(id = "gm", firstName = "Erna", lastName = "Müller", gender = Gender.FEMALE)
        val mother = PersonEntity(id = "m", firstName = "Anna", lastName = "Müller", gender = Gender.FEMALE)
        val father = PersonEntity(id = "f", firstName = "Max", lastName = "Müller", gender = Gender.MALE)
        val child = PersonEntity(id = "c", firstName = "Lena", lastName = "Müller", gender = Gender.FEMALE)
        val sibling = PersonEntity(id = "s", firstName = "Tom", lastName = "Müller", gender = Gender.MALE)
        val aunt = PersonEntity(id = "a", firstName = "Clara", lastName = "Weber", gender = Gender.FEMALE)

        val rels = listOf(
            RelationshipEntity(fromPersonId = "gm", toPersonId = "m", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "m", toPersonId = "c", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "f", toPersonId = "c", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "m", toPersonId = "s", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(
                fromPersonId = "m",
                toPersonId = "f",
                type = RelationshipType.PARTNERSHIP,
                subType = PartnershipSubType.DIVORCED.name
            ),
            RelationshipEntity(
                fromPersonId = "c",
                toPersonId = "a",
                type = RelationshipType.EXTENDED,
                subType = ExtendedSubType.AUNT_UNCLE.name
            )
        )

        val resolved = RelationshipResolver.resolveForPerson(
            targetPersonId = "c",
            persons = listOf(grandma, mother, father, child, sibling, aunt),
            relationships = rels
        )

        val byId = resolved.associateBy { it.person.id }
        assertThat(byId["m"]?.label).isEqualTo("Mutter")
        assertThat(byId["f"]?.label).isEqualTo("Vater")
        assertThat(byId["s"]?.label).isEqualTo("Bruder")
        assertThat(byId["s"]?.isDerived).isTrue()
        assertThat(byId["gm"]?.label).isEqualTo("Großmutter")
        assertThat(byId["a"]?.label).isEqualTo("Tante")

        val motherResolved = RelationshipResolver.resolveForPerson(
            targetPersonId = "m",
            persons = listOf(grandma, mother, father, child, sibling, aunt),
            relationships = rels
        ).associateBy { it.person.id }
        assertThat(motherResolved["f"]?.label).isEqualTo("Ex-Partner/in (Geschieden)")
    }

    @Test
    fun detectsRedundantManualSiblingWhenSharedParentIsAdded() {
        val manualSibling = RelationshipEntity(
            id = "ext-sib",
            fromPersonId = "c",
            toPersonId = "s",
            type = RelationshipType.EXTENDED,
            subType = ExtendedSubType.SIBLING.name
        )
        val withoutParents = RelationshipResolver.findRedundantExtendedRelationshipIds(listOf(manualSibling))
        assertThat(withoutParents).isEmpty()

        val withSharedParent = listOf(
            manualSibling,
            RelationshipEntity(fromPersonId = "m", toPersonId = "c", type = RelationshipType.PARENT_CHILD),
            RelationshipEntity(fromPersonId = "m", toPersonId = "s", type = RelationshipType.PARENT_CHILD)
        )
        val redundant = RelationshipResolver.findRedundantExtendedRelationshipIds(withSharedParent)
        assertThat(redundant).containsExactly("ext-sib")
    }
}
