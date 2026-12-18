package com.stammbaum.app.domain

import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.ParentChildSubType
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.data.model.RelationshipType

data class ResolvedRelation(
    val person: PersonEntity,
    val label: String,
    val directRelationshipId: String? = null,
    val isDerived: Boolean = false
)

object RelationshipResolver {

    fun resolveForPerson(
        targetPersonId: String,
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): List<ResolvedRelation> {
        val personMap = persons.associateBy { it.id }
        if (targetPersonId !in personMap) return emptyList()

        val result = mutableListOf<ResolvedRelation>()
        val directIds = mutableSetOf<String>()

        // 1. Direct parents (fromPerson -> targetPerson)
        val parentRels = relationships.filter {
            it.type == RelationshipType.PARENT_CHILD && it.toPersonId == targetPersonId
        }
        val parentIds = parentRels.map { it.fromPersonId }.toSet()
        for (rel in parentRels) {
            val parent = personMap[rel.fromPersonId] ?: continue
            directIds.add(parent.id)
            val baseLabel = when (parent.gender) {
                Gender.FEMALE -> "Mutter"
                Gender.MALE -> "Vater"
                Gender.DIVERSE, Gender.UNSPECIFIED -> "Elternteil"
            }
            val sub = ParentChildSubType.fromName(rel.subType)
            val label = if (sub == ParentChildSubType.BIOLOGICAL) {
                baseLabel
            } else {
                "$baseLabel (${sub.labelDe})"
            }
            result.add(ResolvedRelation(parent, label, rel.id, isDerived = false))
        }

        // 2. Direct partners & ex-partners
        val partnerRels = relationships.filter {
            it.type == RelationshipType.PARTNERSHIP &&
                (it.fromPersonId == targetPersonId || it.toPersonId == targetPersonId)
        }
        for (rel in partnerRels) {
            val otherId = if (rel.fromPersonId == targetPersonId) rel.toPersonId else rel.fromPersonId
            val other = personMap[otherId] ?: continue
            directIds.add(other.id)
            val sub = PartnershipSubType.fromName(rel.subType)
            val label = when (sub) {
                PartnershipSubType.MARRIED -> "Ehepartner/in"
                PartnershipSubType.PARTNERSHIP -> "Partner/in"
                PartnershipSubType.SEPARATED -> "Ex-Partner/in (Getrennt)"
                PartnershipSubType.DIVORCED -> "Ex-Partner/in (Geschieden)"
                PartnershipSubType.WIDOWED -> "Verwitwet"
            }
            result.add(ResolvedRelation(other, label, rel.id, isDerived = false))
        }

        // 3. Direct children (targetPerson -> toPerson)
        val childRels = relationships.filter {
            it.type == RelationshipType.PARENT_CHILD && it.fromPersonId == targetPersonId
        }
        val childIds = childRels.map { it.toPersonId }.toSet()
        for (rel in childRels) {
            val child = personMap[rel.toPersonId] ?: continue
            directIds.add(child.id)
            val baseLabel = when (child.gender) {
                Gender.FEMALE -> "Tochter"
                Gender.MALE -> "Sohn"
                Gender.DIVERSE, Gender.UNSPECIFIED -> "Kind"
            }
            val sub = ParentChildSubType.fromName(rel.subType)
            val label = if (sub == ParentChildSubType.BIOLOGICAL) {
                baseLabel
            } else {
                "$baseLabel (${sub.labelDe})"
            }
            result.add(ResolvedRelation(child, label, rel.id, isDerived = false))
        }

        // 4. Direct extended relations (Tante, Großonkel, etc.)
        val extendedRels = relationships.filter {
            it.type == RelationshipType.EXTENDED &&
                (it.fromPersonId == targetPersonId || it.toPersonId == targetPersonId)
        }
        for (rel in extendedRels) {
            val isOutgoing = rel.fromPersonId == targetPersonId
            val otherId = if (isOutgoing) rel.toPersonId else rel.fromPersonId
            val other = personMap[otherId] ?: continue
            directIds.add(other.id)
            val label = formatExtendedLabel(rel, other.gender, isOtherTheDescribedTarget = isOutgoing)
            result.add(ResolvedRelation(other, label, rel.id, isDerived = false))
        }

        // 5. Derived siblings (sharing at least one parent)
        if (parentIds.isNotEmpty()) {
            val siblingIds = relationships
                .filter { it.type == RelationshipType.PARENT_CHILD && it.fromPersonId in parentIds }
                .map { it.toPersonId }
                .filter { it != targetPersonId && it !in directIds }
                .toSet()

            for (sibId in siblingIds) {
                val sib = personMap[sibId] ?: continue
                directIds.add(sib.id)
                val label = when (sib.gender) {
                    Gender.FEMALE -> "Schwester"
                    Gender.MALE -> "Bruder"
                    Gender.DIVERSE, Gender.UNSPECIFIED -> "Geschwisterkind"
                }
                result.add(ResolvedRelation(sib, label, isDerived = true))
            }
        }

        // 6. Derived grandparents
        if (parentIds.isNotEmpty()) {
            val grandparentIds = relationships
                .filter { it.type == RelationshipType.PARENT_CHILD && it.toPersonId in parentIds }
                .map { it.fromPersonId }
                .filter { it != targetPersonId && it !in directIds }
                .toSet()

            for (gpId in grandparentIds) {
                val gp = personMap[gpId] ?: continue
                directIds.add(gp.id)
                val label = when (gp.gender) {
                    Gender.FEMALE -> "Großmutter"
                    Gender.MALE -> "Großvater"
                    Gender.DIVERSE, Gender.UNSPECIFIED -> "Großelternteil"
                }
                result.add(ResolvedRelation(gp, label, isDerived = true))
            }
        }

        // 7. Derived grandchildren
        if (childIds.isNotEmpty()) {
            val grandchildIds = relationships
                .filter { it.type == RelationshipType.PARENT_CHILD && it.fromPersonId in childIds }
                .map { it.toPersonId }
                .filter { it != targetPersonId && it !in directIds }
                .toSet()

            for (gcId in grandchildIds) {
                val gc = personMap[gcId] ?: continue
                directIds.add(gc.id)
                val label = when (gc.gender) {
                    Gender.FEMALE -> "Enkelin"
                    Gender.MALE -> "Enkel"
                    Gender.DIVERSE, Gender.UNSPECIFIED -> "Enkelkind"
                }
                result.add(ResolvedRelation(gc, label, isDerived = true))
            }
        }

        return result
    }

    fun formatExtendedLabel(
        rel: RelationshipEntity,
        otherGender: Gender,
        isOtherTheDescribedTarget: Boolean
    ): String {
        if (!rel.customLabel.isNullOrBlank()) {
            return rel.customLabel.trim()
        }
        val sub = ExtendedSubType.fromName(rel.subType)
        return if (isOtherTheDescribedTarget) {
            when (sub) {
                ExtendedSubType.SIBLING -> when (otherGender) {
                    Gender.FEMALE -> "Schwester"
                    Gender.MALE -> "Bruder"
                    else -> "Geschwisterkind"
                }
                ExtendedSubType.AUNT_UNCLE -> when (otherGender) {
                    Gender.FEMALE -> "Tante"
                    Gender.MALE -> "Onkel"
                    else -> "Tante / Onkel"
                }
                ExtendedSubType.GREAT_AUNT_UNCLE -> when (otherGender) {
                    Gender.FEMALE -> "Großtante"
                    Gender.MALE -> "Großonkel"
                    else -> "Großtante / Großonkel"
                }
                ExtendedSubType.COUSIN -> when (otherGender) {
                    Gender.FEMALE -> "Cousine"
                    Gender.MALE -> "Cousin"
                    else -> "Cousine / Cousin"
                }
                ExtendedSubType.GRANDPARENT -> when (otherGender) {
                    Gender.FEMALE -> "Großmutter"
                    Gender.MALE -> "Großvater"
                    else -> "Großelternteil"
                }
                ExtendedSubType.GREAT_GRANDPARENT -> when (otherGender) {
                    Gender.FEMALE -> "Urgroßmutter"
                    Gender.MALE -> "Urgroßvater"
                    else -> "Urgroßelternteil"
                }
                ExtendedSubType.NIECE_NEPHEW -> when (otherGender) {
                    Gender.FEMALE -> "Nichte"
                    Gender.MALE -> "Neffe"
                    else -> "Nichte / Neffe"
                }
                ExtendedSubType.CUSTOM -> "Verwandt"
            }
        } else {
            // Inverse perspective when viewing from the target
            when (sub) {
                ExtendedSubType.SIBLING -> when (otherGender) {
                    Gender.FEMALE -> "Schwester"
                    Gender.MALE -> "Bruder"
                    else -> "Geschwisterkind"
                }
                ExtendedSubType.AUNT_UNCLE -> when (otherGender) {
                    Gender.FEMALE -> "Nichte"
                    Gender.MALE -> "Neffe"
                    else -> "Nichte / Neffe"
                }
                ExtendedSubType.GREAT_AUNT_UNCLE -> when (otherGender) {
                    Gender.FEMALE -> "Großnichte"
                    Gender.MALE -> "Großneffe"
                    else -> "Großnichte / Großneffe"
                }
                ExtendedSubType.COUSIN -> when (otherGender) {
                    Gender.FEMALE -> "Cousine"
                    Gender.MALE -> "Cousin"
                    else -> "Cousine / Cousin"
                }
                ExtendedSubType.GRANDPARENT -> when (otherGender) {
                    Gender.FEMALE -> "Enkelin"
                    Gender.MALE -> "Enkel"
                    else -> "Enkelkind"
                }
                ExtendedSubType.GREAT_GRANDPARENT -> when (otherGender) {
                    Gender.FEMALE -> "Urenkelin"
                    Gender.MALE -> "Urenkel"
                    else -> "Urenkelkind"
                }
                ExtendedSubType.NIECE_NEPHEW -> when (otherGender) {
                    Gender.FEMALE -> "Tante"
                    Gender.MALE -> "Onkel"
                    else -> "Tante / Onkel"
                }
                ExtendedSubType.CUSTOM -> "Verwandt"
            }
        }
    }

    /**
     * Returns IDs of manual EXTENDED relationships (e.g. SIBLING, GRANDPARENT, AUNT_UNCLE, COUSIN)
     * that can now be derived directly from PARENT_CHILD links and should be replaced by them.
     */
    fun findRedundantExtendedRelationshipIds(relationships: List<RelationshipEntity>): List<String> {
        val parentsOf = mutableMapOf<String, MutableSet<String>>()
        for (rel in relationships) {
            if (rel.type == RelationshipType.PARENT_CHILD) {
                parentsOf.getOrPut(rel.toPersonId) { mutableSetOf() }.add(rel.fromPersonId)
            }
        }

        fun areDerivedSiblings(a: String, b: String): Boolean {
            if (a == b) return false
            val pa = parentsOf[a] ?: return false
            val pb = parentsOf[b] ?: return false
            return pa.any { it in pb }
        }

        fun isDerivedGrandparent(gp: String, gc: String): Boolean {
            return parentsOf[gc]?.any { p -> gp in parentsOf[p].orEmpty() } == true
        }

        fun isDerivedGreatGrandparent(ggp: String, ggc: String): Boolean {
            return parentsOf[ggc]?.any { p -> isDerivedGrandparent(ggp, p) } == true
        }

        fun isDerivedAuntUncle(au: String, nn: String): Boolean {
            return parentsOf[nn]?.any { p -> areDerivedSiblings(p, au) } == true
        }

        fun isDerivedGreatAuntUncle(gau: String, gnn: String): Boolean {
            return parentsOf[gnn]?.any { p -> isDerivedAuntUncle(gau, p) } == true
        }

        fun isDerivedCousin(a: String, b: String): Boolean {
            val pa = parentsOf[a] ?: return false
            val pb = parentsOf[b] ?: return false
            return pa.any { p1 -> pb.any { p2 -> areDerivedSiblings(p1, p2) } }
        }

        val redundant = mutableListOf<String>()
        for (rel in relationships) {
            if (rel.type != RelationshipType.EXTENDED) continue
            val a = rel.fromPersonId
            val b = rel.toPersonId
            val isRedundant = when (ExtendedSubType.fromName(rel.subType)) {
                ExtendedSubType.SIBLING -> areDerivedSiblings(a, b)
                ExtendedSubType.GRANDPARENT -> isDerivedGrandparent(a, b) || isDerivedGrandparent(b, a)
                ExtendedSubType.GREAT_GRANDPARENT -> isDerivedGreatGrandparent(a, b) || isDerivedGreatGrandparent(b, a)
                ExtendedSubType.AUNT_UNCLE,
                ExtendedSubType.NIECE_NEPHEW -> isDerivedAuntUncle(a, b) || isDerivedAuntUncle(b, a)
                ExtendedSubType.GREAT_AUNT_UNCLE -> isDerivedGreatAuntUncle(a, b) || isDerivedGreatAuntUncle(b, a)
                ExtendedSubType.COUSIN -> isDerivedCousin(a, b)
                ExtendedSubType.CUSTOM -> false
            }
            if (isRedundant) {
                redundant.add(rel.id)
            }
        }
        return redundant
    }
}
