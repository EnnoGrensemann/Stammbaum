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
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.ParentChildSubType
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.ui.QuickRelationContext
import com.stammbaum.app.ui.QuickRelationKind
import com.stammbaum.app.ui.canvas.PersonAvatar
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkExistingPersonSheet(
    relationContext: QuickRelationContext,
    allPersons: List<PersonEntity>,
    portraitFileProvider: (String?) -> File?,
    onDismiss: () -> Unit,
    onSelectPerson: (
        targetPerson: PersonEntity,
        partnershipSubType: PartnershipSubType,
        parentChildSubType: ParentChildSubType,
        extendedSubType: ExtendedSubType,
        customExtendedLabel: String?
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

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

    val candidates = remember(allPersons, query, relationContext.anchorPerson.id) {
        allPersons
            .filter { it.id != relationContext.anchorPerson.id }
            .filter {
                query.isBlank() ||
                    it.fullName.contains(query, ignoreCase = true) ||
                    (it.birthName?.contains(query, ignoreCase = true) == true)
            }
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
                placeholder = { Text("Vorhandene Person suchen…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
            ) {
                items(candidates, key = { it.id }) { person ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectPerson(
                                    person,
                                    partnershipSubType,
                                    parentChildSubType,
                                    extendedSubType,
                                    customExtendedLabel
                                )
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(10.dp)
                        ) {
                            PersonAvatar(
                                person = person,
                                portraitFile = portraitFileProvider(person.photoPath),
                                sizeDp = 42
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(person.fullName, style = MaterialTheme.typography.titleSmall)
                                if (person.displayLifeSpan.isNotEmpty()) {
                                    Text(
                                        person.displayLifeSpan,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                if (candidates.isEmpty()) {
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
        }
    }
}
