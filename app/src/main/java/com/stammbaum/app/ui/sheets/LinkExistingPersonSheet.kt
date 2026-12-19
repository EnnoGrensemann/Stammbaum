package com.stammbaum.app.ui.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.ParentChildSubType
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.domain.RelationshipSuggestions
import com.stammbaum.app.ui.QuickRelationContext
import com.stammbaum.app.ui.QuickRelationKind
import com.stammbaum.app.ui.canvas.PersonAvatar
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkExistingPersonSheet(
    relationContext: QuickRelationContext,
    allPersons: List<PersonEntity>,
    allRelationships: List<RelationshipEntity>,
    portraitFileProvider: (String?) -> File?,
    onDismiss: () -> Unit,
    onSelectPersons: (
        targetPersons: List<PersonEntity>,
        partnershipSubType: PartnershipSubType,
        parentChildSubType: ParentChildSubType,
        extendedSubType: ExtendedSubType,
        customExtendedLabel: String?
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var partnershipSubType by remember {
        mutableStateOf(
            if (relationContext.kind == QuickRelationKind.EX_PARTNER) {
                PartnershipSubType.DIVORCED
            } else {
                PartnershipSubType.MARRIED
            }
        )
    }
    var parentChildSubType by remember { mutableStateOf(ParentChildSubType.BIOLOGICAL) }
    var extendedSubType by remember { mutableStateOf(ExtendedSubType.AUNT_UNCLE) }
    var customExtendedLabel by remember { mutableStateOf("") }

    val suggestions = remember(allPersons, allRelationships, relationContext, query) {
        RelationshipSuggestions.suggestCandidates(
            anchor = relationContext.anchorPerson,
            kind = relationContext.kind,
            allPersons = allPersons,
            relationships = allRelationships
        ).filter {
            query.isBlank() ||
                it.person.fullName.contains(query, ignoreCase = true) ||
                (it.person.birthName?.contains(query, ignoreCase = true) == true)
        }
    }

    val suggestedIds = remember(suggestions) { suggestions.map { it.person.id }.toSet() }

    val otherCandidates = remember(allPersons, query, relationContext.anchorPerson.id, suggestedIds) {
        allPersons
            .filter { it.id != relationContext.anchorPerson.id && it.id !in suggestedIds }
            .filter {
                query.isBlank() ||
                    it.fullName.contains(query, ignoreCase = true) ||
                    (it.birthName?.contains(query, ignoreCase = true) == true)
            }
    }

    fun toggleSelection(personId: String) {
        selectedIds = if (personId in selectedIds) selectedIds - personId else selectedIds + personId
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "${relationContext.kind.titleDe} (${relationContext.anchorPerson.firstName})",
                style = MaterialTheme.typography.titleLarge
            )

            RelationSubTypePicker(
                kind = relationContext.kind,
                partnershipSubType = partnershipSubType,
                onPartnershipChange = { partnershipSubType = it },
                parentChildSubType = parentChildSubType,
                onParentChildChange = { parentChildSubType = it },
                extendedSubType = extendedSubType,
                onExtendedChange = { extendedSubType = it },
                customExtendedLabel = customExtendedLabel,
                onCustomExtendedChange = { customExtendedLabel = it }
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text("Vorhandene Personen suchen…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
            ) {
                if (suggestions.isNotEmpty()) {
                    item {
                        Text(
                            text = "Vorschläge",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        )
                    }
                    items(suggestions, key = { "sug-${it.person.id}" }) { sug ->
                        CandidateRow(
                            person = sug.person,
                            badgeText = sug.reason,
                            portraitFile = portraitFileProvider(sug.person.photoPath),
                            highlighted = true,
                            isSelected = sug.person.id in selectedIds,
                            onClick = { toggleSelection(sug.person.id) }
                        )
                    }
                }

                if (otherCandidates.isNotEmpty()) {
                    item {
                        Text(
                            text = if (suggestions.isNotEmpty()) "Weitere Personen" else "Personen",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = if (suggestions.isNotEmpty()) 6.dp else 2.dp, bottom = 2.dp)
                        )
                    }
                    items(otherCandidates, key = { it.id }) { person ->
                        CandidateRow(
                            person = person,
                            badgeText = null,
                            portraitFile = portraitFileProvider(person.photoPath),
                            highlighted = false,
                            isSelected = person.id in selectedIds,
                            onClick = { toggleSelection(person.id) }
                        )
                    }
                }

                if (suggestions.isEmpty() && otherCandidates.isEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Keine passenden Personen gefunden.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val chosen = allPersons.filter { it.id in selectedIds }
                    onSelectPersons(
                        chosen,
                        partnershipSubType,
                        parentChildSubType,
                        extendedSubType,
                        customExtendedLabel
                    )
                },
                enabled = selectedIds.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when (selectedIds.size) {
                        0 -> "Personen auswählen"
                        1 -> "1 Person verknüpfen"
                        else -> "${selectedIds.size} Personen verknüpfen"
                    }
                )
            }
        }
    }
}

@Composable
private fun CandidateRow(
    person: PersonEntity,
    badgeText: String?,
    portraitFile: File?,
    highlighted: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
            highlighted -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(10.dp)
        ) {
            PersonAvatar(
                person = person,
                portraitFile = portraitFile,
                sizeDp = 42
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(person.fullName, style = MaterialTheme.typography.titleSmall)
                if (!badgeText.isNullOrBlank()) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (person.displayLifeSpan.isNotEmpty()) {
                    Text(
                        person.displayLifeSpan,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Checkbox(
                checked = isSelected,
                onCheckedChange = null
            )
        }
    }
}
