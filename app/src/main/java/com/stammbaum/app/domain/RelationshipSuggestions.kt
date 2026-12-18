package com.stammbaum.app.domain

import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.ui.QuickRelationKind

data class SuggestedPerson(
    val person: PersonEntity,
    val reason: String,
    val score: Int
)

object RelationshipSuggestions {

    fun suggestCandidates(
        anchor: PersonEntity,
        kind: QuickRelationKind,
        allPersons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ): List<SuggestedPerson> {
        val personMap = allPersons.associateBy { it.id }

        val existingParents = relationships
            .filter { it.type == RelationshipType.PARENT_CHILD && it.toPersonId == anchor.id }
            .map { it.fromPersonId }
            .toSet()

        val existingChildren = relationships
            .filter { it.type == RelationshipType.PARENT_CHILD && it.fromPersonId == anchor.id }
            .map { it.toPersonId }
            .toSet()

        val existingPartners = relationships
            .filter {
                it.type == RelationshipType.PARTNERSHIP &&
                    (it.fromPersonId == anchor.id || it.toPersonId == anchor.id)
            }
            .map { if (it.fromPersonId == anchor.id) it.toPersonId else it.fromPersonId }
            .toSet()

        val suggestions = mutableMapOf<String, SuggestedPerson>()

        fun addSuggestion(personId: String, reason: String, score: Int) {
            if (personId == anchor.id) return
            val person = personMap[personId] ?: return
            val existing = suggestions[personId]
            if (existing == null || score > existing.score) {
                suggestions[personId] = SuggestedPerson(person, reason, score)
            }
        }

        when (kind) {
            QuickRelationKind.PARENT -> {
                // 1. Partners of existing parents of anchor
                for (parentId in existingParents) {
                    val parentName = personMap[parentId]?.firstName ?: "Elternteil"
                    for (rel in relationships) {
                        if (rel.type == RelationshipType.PARTNERSHIP) {
                            val partnerId = when (parentId) {
                                rel.fromPersonId -> rel.toPersonId
                                rel.toPersonId -> rel.fromPersonId
                                else -> null
                            }
                            if (partnerId != null && partnerId !in existingParents) {
                                addSuggestion(partnerId, "Partner/in von $parentName", 100)
                            }
                        }
                    }
                }
                // 2. Parents of siblings (who share another parent)
                for (parentId in existingParents) {
                    val siblingIds = relationships
                        .filter { it.type == RelationshipType.PARENT_CHILD && it.fromPersonId == parentId }
                        .map { it.toPersonId }
                        .filter { it != anchor.id }
                    for (sibId in siblingIds) {
                        val sibOtherParents = relationships
                            .filter { it.type == RelationshipType.PARENT_CHILD && it.toPersonId == sibId }
                            .map { it.fromPersonId }
                            .filter { it !in existingParents }
                        for (opId in sibOtherParents) {
                            val sibName = personMap[sibId]?.firstName ?: "Geschwister"
                            addSuggestion(opId, "Elternteil von $sibName", 90)
                        }
                    }
                }
                // 3. Same last name / birth name and older
                for (p in allPersons) {
                    if (p.id == anchor.id || p.id in existingParents || p.id in existingChildren) continue
                    if (sharesSurname(anchor, p) && isLikelyOlder(p, anchor)) {
                        addSuggestion(p.id, "Gleicher Nachname & älter", 50)
                    }
                }
            }

            QuickRelationKind.CHILD -> {
                // 1. Children of anchor's partners
                for (partnerId in existingPartners) {
                    val partnerName = personMap[partnerId]?.firstName ?: "Partner/in"
                    for (rel in relationships) {
                        if (rel.type == RelationshipType.PARENT_CHILD && rel.fromPersonId == partnerId) {
                            val childId = rel.toPersonId
                            if (childId !in existingChildren) {
                                addSuggestion(childId, "Kind von $partnerName", 100)
                            }
                        }
                    }
                }
                // 2. Same last name / birth name and younger
                for (p in allPersons) {
                    if (p.id == anchor.id || p.id in existingChildren || p.id in existingParents) continue
                    if (sharesSurname(anchor, p) && isLikelyOlder(anchor, p)) {
                        addSuggestion(p.id, "Gleicher Nachname & jünger", 50)
                    }
                }
            }

            QuickRelationKind.PARTNER, QuickRelationKind.EX_PARTNER -> {
                // 1. Co-parents sharing a child with anchor
                for (childId in existingChildren) {
                    val childName = personMap[childId]?.firstName ?: "Kind"
                    for (rel in relationships) {
                        if (rel.type == RelationshipType.PARENT_CHILD && rel.toPersonId == childId) {
                            val otherParentId = rel.fromPersonId
                            if (otherParentId != anchor.id && otherParentId !in existingPartners) {
                                addSuggestion(otherParentId, "Gemeinsames Kind: $childName", 100)
                            }
                        }
                    }
                }
                // 2. Shared surname (e.g. married name) and not parent/child
                for (p in allPersons) {
                    if (p.id == anchor.id ||
                        p.id in existingPartners ||
                        p.id in existingParents ||
                        p.id in existingChildren
                    ) continue
                    if (sharesSurname(anchor, p)) {
                        addSuggestion(p.id, "Gleicher Nachname", 40)
                    }
                }
            }

            QuickRelationKind.SIBLING -> {
                // 1. Children of anchor's parents
                for (parentId in existingParents) {
                    val parentName = personMap[parentId]?.firstName ?: "Elternteil"
                    for (rel in relationships) {
                        if (rel.type == RelationshipType.PARENT_CHILD && rel.fromPersonId == parentId) {
                            val sibId = rel.toPersonId
                            if (sibId != anchor.id) {
                                addSuggestion(sibId, "Kind von $parentName", 100)
                            }
                        }
                    }
                }
                // 2. Shared surname/birth name
                for (p in allPersons) {
                    if (p.id == anchor.id ||
                        p.id in existingParents ||
                        p.id in existingChildren ||
                        p.id in existingPartners
                    ) continue
                    if (sharesSurname(anchor, p)) {
                        addSuggestion(p.id, "Gleicher Nachname", 60)
                    }
                }
            }

            QuickRelationKind.EXTENDED -> {
                // Suggest people sharing surname who are not yet directly linked
                val directlyLinked = existingParents + existingChildren + existingPartners
                for (p in allPersons) {
                    if (p.id == anchor.id || p.id in directlyLinked) continue
                    if (sharesSurname(anchor, p)) {
                        addSuggestion(p.id, "Gleicher Nachname", 40)
                    }
                }
            }
        }

        return suggestions.values.sortedByDescending { it.score }
    }

    private fun sharesSurname(a: PersonEntity, b: PersonEntity): Boolean {
        val aNames = listOfNotNull(a.lastName, a.birthName)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        val bNames = listOfNotNull(b.lastName, b.birthName)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        return aNames.intersect(bNames).isNotEmpty()
    }

    private fun isLikelyOlder(older: PersonEntity, younger: PersonEntity): Boolean {
        val y1 = older.birthDate?.year ?: return false
        val y2 = younger.birthDate?.year ?: return false
        return y2 - y1 >= 14
    }
}
