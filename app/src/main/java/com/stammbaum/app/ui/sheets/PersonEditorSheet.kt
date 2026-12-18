package com.stammbaum.app.ui.sheets

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.FlexibleDate
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.ParentChildSubType
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.domain.NameParser
import com.stammbaum.app.ui.QuickRelationContext
import com.stammbaum.app.ui.QuickRelationKind
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PersonEditorSheet(
    existingPerson: PersonEntity?,
    existingPortraitFile: File?,
    relationContext: QuickRelationContext?,
    loadBitmapForCrop: suspend (Uri) -> Bitmap?,
    onDismiss: () -> Unit,
    onSave: (
        firstName: String,
        lastName: String,
        birthName: String?,
        gender: Gender,
        birthDate: FlexibleDate?,
        deathDate: FlexibleDate?,
        notes: String?,
        pickedPhotoUri: Uri?,
        croppedBitmap: Bitmap?,
        removeExistingPhoto: Boolean,
        partnershipSubType: PartnershipSubType,
        parentChildSubType: ParentChildSubType,
        extendedSubType: ExtendedSubType,
        customExtendedLabel: String?
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var useSingleNameField by remember { mutableStateOf(existingPerson == null) }
    var singleNameText by remember {
        mutableStateOf(
            if (existingPerson != null) {
                NameParser.formatSingleField(
                    existingPerson.firstName,
                    existingPerson.lastName,
                    existingPerson.birthName
                )
            } else {
                ""
            }
        )
    }

    var firstName by remember { mutableStateOf(existingPerson?.firstName ?: "") }
    var lastName by remember { mutableStateOf(existingPerson?.lastName ?: "") }
    var birthName by remember { mutableStateOf(existingPerson?.birthName ?: "") }
    var gender by remember { mutableStateOf(existingPerson?.gender ?: Gender.UNSPECIFIED) }

    var birthText by remember {
        mutableStateOf(
            existingPerson?.birthDate?.copy(isApproximate = false)?.formatDisplay() ?: ""
        )
    }
    var birthApprox by remember {
        mutableStateOf(existingPerson?.birthDate?.isApproximate ?: false)
    }
    var deathText by remember {
        mutableStateOf(
            existingPerson?.deathDate?.copy(isApproximate = false)?.formatDisplay() ?: ""
        )
    }
    var deathApprox by remember {
        mutableStateOf(existingPerson?.deathDate?.isApproximate ?: false)
    }
    var notes by remember { mutableStateOf(existingPerson?.notes ?: "") }

    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var croppedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cropCandidateBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var removeExistingPhoto by remember { mutableStateOf(false) }

    var partnershipSubType by remember {
        mutableStateOf(
            if (relationContext?.kind == QuickRelationKind.EX_PARTNER) {
                PartnershipSubType.DIVORCED
            } else {
                PartnershipSubType.MARRIED
            }
        )
    }
    var parentChildSubType by remember { mutableStateOf(ParentChildSubType.BIOLOGICAL) }
    var extendedSubType by remember { mutableStateOf(ExtendedSubType.AUNT_UNCLE) }
    var customExtendedLabel by remember { mutableStateOf("") }

    fun openCropForUri(uri: Uri) {
        scope.launch {
            val bmp = loadBitmapForCrop(uri)
            if (bmp != null) {
                cropCandidateBitmap = bmp
            } else {
                pickedPhotoUri = uri
                croppedBitmap = null
                removeExistingPhoto = false
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) openCropForUri(uri)
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) openCropForUri(uri)
    }

    val parsedSingle = remember(singleNameText) { NameParser.parseFullName(singleNameText) }
    val effectiveFirst = if (useSingleNameField) parsedSingle.firstName else firstName
    val effectiveLast = if (useSingleNameField) parsedSingle.lastName else lastName
    val effectiveBirthName = if (useSingleNameField) parsedSingle.birthName else birthName

    val title = when {
        existingPerson != null -> "Person bearbeiten"
        relationContext != null -> "${relationContext.kind.titleDe} (${relationContext.anchorPerson.firstName})"
        else -> "Neue Person anlegen"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)

            // Photo row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val activeCropped = croppedBitmap
                val hasPreview = activeCropped != null ||
                    pickedPhotoUri != null ||
                    (!removeExistingPhoto && existingPortraitFile != null)

                when {
                    activeCropped != null -> {
                        Image(
                            bitmap = activeCropped.asImageBitmap(),
                            contentDescription = "Profilbild",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                    pickedPhotoUri != null -> {
                        AsyncImage(
                            model = pickedPhotoUri,
                            contentDescription = "Profilbild",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                    !removeExistingPhoto && existingPortraitFile != null -> {
                        AsyncImage(
                            model = existingPortraitFile,
                            contentDescription = "Profilbild",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                    else -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                        ) {
                            Text(
                                text = effectiveFirst.firstOrNull()?.uppercase() ?: "+",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Galerie")
                }

                OutlinedButton(
                    onClick = {
                        val tempDir = File(context.cacheDir, "camera_temp").apply { mkdirs() }
                        val tempFile = File(tempDir, "${UUID.randomUUID()}.jpg")
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            tempFile
                        )
                        pendingCameraUri = uri
                        cameraLauncher.launch(uri)
                    }
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kamera")
                }

                if (hasPreview) {
                    IconButton(onClick = {
                        pickedPhotoUri = null
                        croppedBitmap = null
                        removeExistingPhoto = true
                    }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Bild entfernen")
                    }
                }
            }

            if (relationContext != null && existingPerson == null) {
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
            }

            // Name mode toggle: Single Field vs Separate Fields
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = useSingleNameField,
                    onClick = {
                        if (!useSingleNameField) {
                            singleNameText = NameParser.formatSingleField(firstName, lastName, birthName)
                            useSingleNameField = true
                        }
                    },
                    label = { Text("Name in einem Feld") }
                )
                FilterChip(
                    selected = !useSingleNameField,
                    onClick = {
                        if (useSingleNameField) {
                            val parsed = NameParser.parseFullName(singleNameText)
                            firstName = parsed.firstName
                            lastName = parsed.lastName
                            birthName = parsed.birthName ?: ""
                            useSingleNameField = false
                        }
                    },
                    label = { Text("Getrennte Felder") }
                )
            }

            if (useSingleNameField) {
                OutlinedTextField(
                    value = singleNameText,
                    onValueChange = { singleNameText = it },
                    label = { Text("Vor- und Nachname *") },
                    placeholder = { Text("z. B. Anna Müller geb. Schmidt") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (singleNameText.isNotBlank()) {
                    val previewParts = buildList {
                        if (parsedSingle.firstName.isNotEmpty()) add("Vorname: ${parsedSingle.firstName}")
                        if (parsedSingle.lastName.isNotEmpty()) add("Nachname: ${parsedSingle.lastName}")
                        if (!parsedSingle.birthName.isNullOrBlank()) add("Geburtsname: ${parsedSingle.birthName}")
                    }
                    if (previewParts.isNotEmpty()) {
                        Text(
                            text = previewParts.joinToString("  ·  "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            } else {
                OutlinedTextField(
                    value = firstName,
                    onValueChange = { firstName = it },
                    label = { Text("Vorname(n) *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = lastName,
                        onValueChange = { lastName = it },
                        label = { Text("Nachname") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = birthName,
                        onValueChange = { birthName = it },
                        label = { Text("Geburtsname") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Gender
            Text(
                text = "Geschlecht (für Mutter/Vater/Bruder/Schwester)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Gender.entries.forEach { g ->
                    FilterChip(
                        selected = gender == g,
                        onClick = { gender = g },
                        label = { Text(g.labelDe) }
                    )
                }
            }

            // Flexible Birth Date
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = birthText,
                    onValueChange = { birthText = it },
                    label = { Text("Geburtstag (TT.MM.JJJJ oder JJJJ)") },
                    placeholder = { Text("z. B. 14.05.1952 oder 1952") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = birthApprox,
                        onCheckedChange = { birthApprox = it }
                    )
                    Text("ca.", style = MaterialTheme.typography.bodyMedium)
                }
            }

            // Flexible Death Date
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = deathText,
                    onValueChange = { deathText = it },
                    label = { Text("Todestag (optional)") },
                    placeholder = { Text("z. B. 2021 oder 03.11.2021") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = deathApprox,
                        onCheckedChange = { deathApprox = it }
                    )
                    Text("ca.", style = MaterialTheme.typography.bodyMedium)
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notizen (optional)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Abbrechen")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    enabled = effectiveFirst.isNotBlank() || effectiveLast.isNotBlank(),
                    onClick = {
                        onSave(
                            effectiveFirst,
                            effectiveLast,
                            effectiveBirthName,
                            gender,
                            FlexibleDate.parse(birthText, forceApproximate = birthApprox),
                            FlexibleDate.parse(deathText, forceApproximate = deathApprox),
                            notes,
                            pickedPhotoUri,
                            croppedBitmap,
                            removeExistingPhoto,
                            partnershipSubType,
                            parentChildSubType,
                            extendedSubType,
                            customExtendedLabel
                        )
                    }
                ) {
                    Text("Speichern")
                }
            }
        }
    }

    val cropSrc = cropCandidateBitmap
    if (cropSrc != null) {
        ImageCropDialog(
            sourceBitmap = cropSrc,
            onDismiss = { cropCandidateBitmap = null },
            onConfirmCrop = { cropped ->
                croppedBitmap = cropped
                pickedPhotoUri = null
                removeExistingPhoto = false
                cropCandidateBitmap = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RelationSubTypePicker(
    kind: QuickRelationKind,
    partnershipSubType: PartnershipSubType,
    onPartnershipChange: (PartnershipSubType) -> Unit,
    parentChildSubType: ParentChildSubType,
    onParentChildChange: (ParentChildSubType) -> Unit,
    extendedSubType: ExtendedSubType,
    onExtendedChange: (ExtendedSubType) -> Unit,
    customExtendedLabel: String,
    onCustomExtendedChange: (String) -> Unit
) {
    if (kind == QuickRelationKind.SIBLING) return

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Art der Beziehung",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
        when (kind) {
            QuickRelationKind.PARENT, QuickRelationKind.CHILD -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ParentChildSubType.entries.forEach { sub ->
                        FilterChip(
                            selected = parentChildSubType == sub,
                            onClick = { onParentChildChange(sub) },
                            label = { Text(sub.labelDe) }
                        )
                    }
                }
            }
            QuickRelationKind.PARTNER, QuickRelationKind.EX_PARTNER -> {
                val options = if (kind == QuickRelationKind.EX_PARTNER) {
                    listOf(PartnershipSubType.DIVORCED, PartnershipSubType.SEPARATED)
                } else {
                    listOf(
                        PartnershipSubType.MARRIED,
                        PartnershipSubType.PARTNERSHIP,
                        PartnershipSubType.WIDOWED
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { sub ->
                        FilterChip(
                            selected = partnershipSubType == sub,
                            onClick = { onPartnershipChange(sub) },
                            label = { Text(sub.labelDe) }
                        )
                    }
                }
            }
            QuickRelationKind.SIBLING -> Unit
            QuickRelationKind.EXTENDED -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExtendedSubType.entries
                        .filter { it != ExtendedSubType.SIBLING }
                        .forEach { sub ->
                            FilterChip(
                                selected = extendedSubType == sub,
                                onClick = { onExtendedChange(sub) },
                                label = { Text(sub.labelDe) }
                            )
                        }
                }
                if (extendedSubType == ExtendedSubType.CUSTOM) {
                    OutlinedTextField(
                        value = customExtendedLabel,
                        onValueChange = onCustomExtendedChange,
                        label = { Text("Beziehungsbezeichnung (z. B. Patenonkel)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
