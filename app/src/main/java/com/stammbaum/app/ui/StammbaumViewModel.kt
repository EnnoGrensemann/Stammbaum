package com.stammbaum.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stammbaum.app.StammbaumApp
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.CanvasViewMode
import com.stammbaum.app.data.model.ExtendedSubType
import com.stammbaum.app.data.model.FlexibleDate
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.ParentChildSubType
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.data.model.ThemeMode
import com.stammbaum.app.data.update.AppUpdateInfo
import com.stammbaum.app.data.update.AppUpdateManager
import com.stammbaum.app.domain.AutoLayoutEngine
import com.stammbaum.app.domain.RelationshipResolver
import com.stammbaum.app.domain.ResolvedRelation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class Available(val info: AppUpdateInfo) : UpdateUiState
    data class Downloading(val info: AppUpdateInfo, val progress: Float) : UpdateUiState
    data class NeedsInstallPermission(val info: AppUpdateInfo, val apkFile: File) : UpdateUiState
    data class ReadyToInstall(val info: AppUpdateInfo, val apkFile: File) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

enum class QuickRelationKind(val titleDe: String) {
    PARENT("Elternteil hinzufügen"),
    CHILD("Kind hinzufügen"),
    PARTNER("Partner/in hinzufügen"),
    EX_PARTNER("Ex-Partner/in hinzufügen"),
    SIBLING("Bruder / Schwester hinzufügen"),
    EXTENDED("Weitere Beziehung hinzufügen")
}

data class QuickRelationContext(
    val anchorPerson: PersonEntity,
    val kind: QuickRelationKind
)

private data class CanvasViewPrefs(
    val viewMode: CanvasViewMode = CanvasViewMode.TREE,
    val focusPersonId: String? = null,
    val showAllExtendedLines: Boolean = false,
    val pathModeActive: Boolean = false,
    val pathStartId: String? = null,
    val pathEndId: String? = null
)

data class StammbaumUiState(
    val persons: List<PersonEntity> = emptyList(),
    val relationships: List<RelationshipEntity> = emptyList(),
    val selectedPersonId: String? = null,
    val searchQuery: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val githubToken: String = "",
    val viewMode: CanvasViewMode = CanvasViewMode.TREE,
    val focusPersonId: String? = null,
    val showAllExtendedLines: Boolean = false,
    val pathModeActive: Boolean = false,
    val pathStartId: String? = null,
    val pathEndId: String? = null
) {
    val selectedPerson: PersonEntity?
        get() = persons.firstOrNull { it.id == selectedPersonId }

    val searchResults: List<PersonEntity>
        get() {
            val q = searchQuery.trim()
            if (q.isEmpty()) return emptyList()
            return persons.filter { p ->
                p.fullName.contains(q, ignoreCase = true) ||
                    (p.birthName?.contains(q, ignoreCase = true) == true)
            }
        }
}

class StammbaumViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StammbaumApp
    private val repo = app.repository
    private val prefs = app.themePreferences
    private val cloudSync = app.cloudSyncManager
    private val updateManager = AppUpdateManager(app)

    val cloudSyncState = cloudSync.state

    fun signInCloud(activity: android.app.Activity) {
        cloudSync.signIn(activity) { res ->
            viewModelScope.launch {
                res.onFailure { e ->
                    _messages.emit("Cloud-Anmeldung fehlgeschlagen: ${e.localizedMessage}")
                }
            }
        }
    }

    fun completeCloudSignInWithIdToken(idToken: String) {
        cloudSync.completeSignInWithIdToken(idToken) { res ->
            viewModelScope.launch {
                res.onSuccess { email ->
                    _messages.emit("Cloud-Sync aktiv ($email)")
                }.onFailure { e ->
                    _messages.emit("Cloud-Anmeldung fehlgeschlagen: ${e.localizedMessage}")
                }
            }
        }
    }

    fun signOutCloud() {
        cloudSync.signOut()
        viewModelScope.launch { _messages.emit("Von Cloud-Sync abgemeldet") }
    }

    fun syncCloudNow() {
        cloudSync.syncNow()
    }

    val manualOrder: StateFlow<com.stammbaum.app.domain.AutoLayoutEngine.ManualLayoutOrder> = cloudSync.manualOrder

    private val _selectedPersonId = MutableStateFlow<String?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _canvasPrefs = MutableStateFlow(CanvasViewPrefs())

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private val _messages = MutableSharedFlow<String>()
    val messages = _messages.asSharedFlow()

    init {
        checkForUpdates(silent = true)
        viewModelScope.launch {
            var first = true
            cloudSync.manualOrder.collect { order ->
                if (first) {
                    first = false
                } else {
                    repo.recomputeAndSaveLayout(order)
                }
            }
        }
    }

    fun moveSibling(personId: String, direction: Int) {
        val state = uiState.value
        val rels = state.relationships
        val personById = state.persons.associateBy { it.id }
        val parentIds = rels.filter { it.type == RelationshipType.PARENT_CHILD && it.toPersonId == personId }
            .map { it.fromPersonId }.distinct().sorted()
        if (parentIds.isEmpty()) {
            viewModelScope.launch { _messages.emit("Keine Eltern-Gruppe für Geschwistertausch gefunden") }
            return
        }
        val siblingIds = rels.filter { it.type == RelationshipType.PARENT_CHILD }
            .groupBy { it.toPersonId }
            .filterValues { list -> list.map { it.fromPersonId }.distinct().sorted() == parentIds }
            .keys
        val siblings = siblingIds.mapNotNull { personById[it] }.sortedBy { it.posX }.toMutableList()
        if (siblings.size < 2) {
            viewModelScope.launch { _messages.emit("Keine Geschwister zum Tauschen") }
            return
        }
        val idx = siblings.indexOfFirst { it.id == personId }
        val targetIdx = idx + direction
        if (idx < 0 || targetIdx !in siblings.indices) return
        val tmp = siblings[idx]
        siblings[idx] = siblings[targetIdx]
        siblings[targetIdx] = tmp

        val current = cloudSync.manualOrder.value
        val newRanks = current.siblingRank.toMutableMap()
        siblings.forEachIndexed { index, sib -> newRanks[sib.id] = index }
        val updated = current.copy(siblingRank = newRanks)
        viewModelScope.launch {
            cloudSync.saveManualOrder(updated)
            repo.recomputeAndSaveLayout(updated)
        }
    }

    fun flipCouple(personId: String) {
        val state = uiState.value
        val rels = state.relationships
        val personById = state.persons.associateBy { it.id }
        val partnerId = rels.firstOrNull {
            it.type == RelationshipType.PARTNERSHIP && (it.fromPersonId == personId || it.toPersonId == personId)
        }?.let { if (it.fromPersonId == personId) it.toPersonId else it.fromPersonId }
            ?: run {
                val childIds = rels.filter { it.type == RelationshipType.PARENT_CHILD && it.fromPersonId == personId }
                    .map { it.toPersonId }.toSet()
                rels.firstOrNull {
                    it.type == RelationshipType.PARENT_CHILD && it.toPersonId in childIds && it.fromPersonId != personId
                }?.fromPersonId
            }

        val p1 = personById[personId]
        val p2 = partnerId?.let { personById[it] }
        if (p1 == null || p2 == null) {
            viewModelScope.launch { _messages.emit("Kein Partner zum Tauschen gefunden") }
            return
        }
        val coupleKey = listOf(p1.id, p2.id).sorted().joinToString("::")
        val flipped = if (p1.posX <= p2.posX) p2.id to p1.id else p1.id to p2.id
        val current = cloudSync.manualOrder.value
        val newCouples = current.coupleOrder.toMutableMap().apply { put(coupleKey, flipped) }
        val updated = current.copy(coupleOrder = newCouples)
        viewModelScope.launch {
            cloudSync.saveManualOrder(updated)
            repo.recomputeAndSaveLayout(updated)
        }
    }

    fun resetManualOrderForPerson(personId: String) {
        val current = cloudSync.manualOrder.value
        val newRanks = current.siblingRank.toMutableMap().apply { remove(personId) }
        val newCouples = current.coupleOrder.filter { (key, pair) ->
            !key.split("::").contains(personId) && pair.first != personId && pair.second != personId
        }
        val updated = current.copy(siblingRank = newRanks, coupleOrder = newCouples)
        viewModelScope.launch {
            cloudSync.saveManualOrder(updated)
            repo.recomputeAndSaveLayout(updated)
            _messages.emit("Sortierung für ausgewählte Person zurückgesetzt")
        }
    }

    val uiState: StateFlow<StammbaumUiState> = combine(
        repo.persons,
        repo.relationships,
        _selectedPersonId,
        _searchQuery,
        prefs.themeMode,
        prefs.dynamicColor,
        prefs.githubToken,
        _canvasPrefs
    ) { values ->
        val canvasPrefs = values[7] as CanvasViewPrefs
        @Suppress("UNCHECKED_CAST")
        StammbaumUiState(
            persons = values[0] as List<PersonEntity>,
            relationships = values[1] as List<RelationshipEntity>,
            selectedPersonId = values[2] as String?,
            searchQuery = values[3] as String,
            themeMode = values[4] as ThemeMode,
            dynamicColor = values[5] as Boolean,
            githubToken = values[6] as String,
            viewMode = canvasPrefs.viewMode,
            focusPersonId = canvasPrefs.focusPersonId,
            showAllExtendedLines = canvasPrefs.showAllExtendedLines,
            pathModeActive = canvasPrefs.pathModeActive,
            pathStartId = canvasPrefs.pathStartId,
            pathEndId = canvasPrefs.pathEndId
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StammbaumUiState()
    )

    fun getPortraitFile(photoPath: String?): File? = repo.imageStorage.getPortraitFile(photoPath)

    fun selectPerson(personId: String?) {
        _selectedPersonId.value = personId
        if (personId != null && _canvasPrefs.value.focusPersonId == null) {
            _canvasPrefs.value = _canvasPrefs.value.copy(focusPersonId = personId)
        }
    }

    fun setViewMode(mode: CanvasViewMode) {
        val currentFocus = _canvasPrefs.value.focusPersonId
            ?: _selectedPersonId.value
            ?: uiState.value.persons.firstOrNull()?.id
        _canvasPrefs.value = _canvasPrefs.value.copy(
            viewMode = mode,
            focusPersonId = currentFocus,
            pathModeActive = if (mode == CanvasViewMode.TREE) false else _canvasPrefs.value.pathModeActive,
            pathStartId = if (mode == CanvasViewMode.TREE) null else _canvasPrefs.value.pathStartId,
            pathEndId = if (mode == CanvasViewMode.TREE) null else _canvasPrefs.value.pathEndId
        )
    }

    fun setShowAllExtendedLines(show: Boolean) {
        _canvasPrefs.value = _canvasPrefs.value.copy(showAllExtendedLines = show)
    }

    fun togglePathMode() {
        val cur = _canvasPrefs.value
        if (cur.pathModeActive) {
            clearPath()
        } else {
            _selectedPersonId.value = null
            _canvasPrefs.value = cur.copy(
                pathModeActive = true,
                pathStartId = null,
                pathEndId = null
            )
        }
    }

    fun startPathFrom(personId: String) {
        _selectedPersonId.value = null
        val cur = _canvasPrefs.value
        val targetMode = if (cur.viewMode == CanvasViewMode.TREE) CanvasViewMode.MINDMAP_NETWORK else cur.viewMode
        _canvasPrefs.value = cur.copy(
            viewMode = targetMode,
            focusPersonId = cur.focusPersonId ?: personId,
            pathModeActive = true,
            pathStartId = personId,
            pathEndId = null
        )
    }

    fun selectPersonForPath(personId: String) {
        val cur = _canvasPrefs.value
        val newPrefs = when {
            cur.pathStartId == null -> cur.copy(pathModeActive = true, pathStartId = personId, pathEndId = null)
            cur.pathEndId == null && personId != cur.pathStartId -> cur.copy(pathModeActive = true, pathEndId = personId)
            else -> cur.copy(pathModeActive = true, pathStartId = personId, pathEndId = null)
        }
        _selectedPersonId.value = null
        _canvasPrefs.value = newPrefs
    }

    fun clearPath() {
        _canvasPrefs.value = _canvasPrefs.value.copy(
            pathModeActive = false,
            pathStartId = null,
            pathEndId = null
        )
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun resolveRelationsFor(personId: String): List<ResolvedRelation> {
        val state = uiState.value
        return RelationshipResolver.resolveForPerson(personId, state.persons, state.relationships)
    }

    suspend fun loadOrientedBitmapFromUri(uri: Uri): android.graphics.Bitmap? =
        repo.loadOrientedBitmapFromUri(uri)

    fun savePersonAndOptionalRelation(
        existingPerson: PersonEntity?,
        firstName: String,
        lastName: String,
        birthName: String?,
        gender: Gender,
        birthDate: FlexibleDate?,
        deathDate: FlexibleDate?,
        notes: String?,
        pickedPhotoUri: Uri?,
        croppedBitmap: android.graphics.Bitmap?,
        removeExistingPhoto: Boolean,
        relationContext: QuickRelationContext?,
        partnershipSubType: PartnershipSubType = PartnershipSubType.MARRIED,
        parentChildSubType: ParentChildSubType = ParentChildSubType.BIOLOGICAL,
        extendedSubType: ExtendedSubType = ExtendedSubType.AUNT_UNCLE,
        customExtendedLabel: String? = null
    ) {
        viewModelScope.launch {
            val currentPersons = uiState.value.persons
            val finalPhotoPath = when {
                croppedBitmap != null -> {
                    val saved = repo.savePortraitBitmap(croppedBitmap)
                    if (saved != null && existingPerson?.photoPath != null) {
                        repo.imageStorage.deletePortrait(existingPerson.photoPath)
                    }
                    saved ?: existingPerson?.photoPath
                }
                pickedPhotoUri != null -> {
                    val saved = repo.savePortraitFromUri(pickedPhotoUri)
                    if (saved != null && existingPerson?.photoPath != null) {
                        repo.imageStorage.deletePortrait(existingPerson.photoPath)
                    }
                    saved ?: existingPerson?.photoPath
                }
                removeExistingPhoto -> {
                    repo.imageStorage.deletePortrait(existingPerson?.photoPath)
                    null
                }
                else -> existingPerson?.photoPath
            }

            val personId = existingPerson?.id ?: UUID.randomUUID().toString()
            val (posX, posY) = if (existingPerson != null) {
                Pair(existingPerson.posX, existingPerson.posY)
            } else {
                val direction = when (relationContext?.kind) {
                    QuickRelationKind.PARENT -> -1
                    QuickRelationKind.CHILD -> +1
                    QuickRelationKind.PARTNER,
                    QuickRelationKind.EX_PARTNER,
                    QuickRelationKind.SIBLING -> 0
                    QuickRelationKind.EXTENDED -> when (extendedSubType) {
                        ExtendedSubType.AUNT_UNCLE,
                        ExtendedSubType.GREAT_AUNT_UNCLE,
                        ExtendedSubType.GRANDPARENT,
                        ExtendedSubType.GREAT_GRANDPARENT -> -1
                        ExtendedSubType.NIECE_NEPHEW -> +1
                        else -> 0
                    }
                    null -> 0
                }
                AutoLayoutEngine.suggestPositionNear(
                    anchor = relationContext?.anchorPerson,
                    relativeDirection = direction,
                    existingPersons = currentPersons
                )
            }

            val person = PersonEntity(
                id = personId,
                firstName = firstName.trim(),
                lastName = lastName.trim(),
                birthName = birthName?.trim()?.takeIf { it.isNotEmpty() },
                gender = gender,
                birthDate = birthDate,
                deathDate = deathDate,
                photoPath = finalPhotoPath,
                notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                posX = posX,
                posY = posY,
                isPinnedPosition = existingPerson?.isPinnedPosition ?: false,
                createdAt = existingPerson?.createdAt ?: System.currentTimeMillis()
            )
            repo.savePerson(person)

            if (relationContext != null && existingPerson == null) {
                createRelationshipInternal(
                    anchorId = relationContext.anchorPerson.id,
                    otherId = person.id,
                    kind = relationContext.kind,
                    partnershipSubType = partnershipSubType,
                    parentChildSubType = parentChildSubType,
                    extendedSubType = extendedSubType,
                    customExtendedLabel = customExtendedLabel
                )
            }

            repo.recomputeAndSaveLayout()
            _selectedPersonId.value = person.id
        }
    }

    fun linkExistingPerson(
        anchorPersonId: String,
        targetPersonId: String,
        kind: QuickRelationKind,
        partnershipSubType: PartnershipSubType = PartnershipSubType.MARRIED,
        parentChildSubType: ParentChildSubType = ParentChildSubType.BIOLOGICAL,
        extendedSubType: ExtendedSubType = ExtendedSubType.AUNT_UNCLE,
        customExtendedLabel: String? = null
    ) {
        linkExistingPersons(
            anchorPersonId = anchorPersonId,
            targetPersonIds = listOf(targetPersonId),
            kind = kind,
            partnershipSubType = partnershipSubType,
            parentChildSubType = parentChildSubType,
            extendedSubType = extendedSubType,
            customExtendedLabel = customExtendedLabel
        )
    }

    fun linkExistingPersons(
        anchorPersonId: String,
        targetPersonIds: List<String>,
        kind: QuickRelationKind,
        partnershipSubType: PartnershipSubType = PartnershipSubType.MARRIED,
        parentChildSubType: ParentChildSubType = ParentChildSubType.BIOLOGICAL,
        extendedSubType: ExtendedSubType = ExtendedSubType.AUNT_UNCLE,
        customExtendedLabel: String? = null
    ) {
        val validIds = targetPersonIds.distinct().filter { it != anchorPersonId }
        if (validIds.isEmpty()) return
        viewModelScope.launch {
            for (targetId in validIds) {
                createRelationshipInternal(
                    anchorId = anchorPersonId,
                    otherId = targetId,
                    kind = kind,
                    partnershipSubType = partnershipSubType,
                    parentChildSubType = parentChildSubType,
                    extendedSubType = extendedSubType,
                    customExtendedLabel = customExtendedLabel
                )
            }
            repo.recomputeAndSaveLayout()
            _messages.emit(
                if (validIds.size == 1) "Beziehung verknüpft"
                else "${validIds.size} Beziehungen verknüpft"
            )
        }
    }

    private suspend fun createRelationshipInternal(
        anchorId: String,
        otherId: String,
        kind: QuickRelationKind,
        partnershipSubType: PartnershipSubType,
        parentChildSubType: ParentChildSubType,
        extendedSubType: ExtendedSubType,
        customExtendedLabel: String?
    ) {
        val rel = when (kind) {
            QuickRelationKind.PARENT -> RelationshipEntity(
                fromPersonId = otherId,
                toPersonId = anchorId,
                type = RelationshipType.PARENT_CHILD,
                subType = parentChildSubType.name
            )
            QuickRelationKind.CHILD -> RelationshipEntity(
                fromPersonId = anchorId,
                toPersonId = otherId,
                type = RelationshipType.PARENT_CHILD,
                subType = parentChildSubType.name
            )
            QuickRelationKind.PARTNER -> RelationshipEntity(
                fromPersonId = anchorId,
                toPersonId = otherId,
                type = RelationshipType.PARTNERSHIP,
                subType = partnershipSubType.name
            )
            QuickRelationKind.EX_PARTNER -> RelationshipEntity(
                fromPersonId = anchorId,
                toPersonId = otherId,
                type = RelationshipType.PARTNERSHIP,
                subType = if (partnershipSubType.isFormer) partnershipSubType.name else PartnershipSubType.DIVORCED.name
            )
            QuickRelationKind.SIBLING -> RelationshipEntity(
                fromPersonId = anchorId,
                toPersonId = otherId,
                type = RelationshipType.EXTENDED,
                subType = ExtendedSubType.SIBLING.name
            )
            QuickRelationKind.EXTENDED -> RelationshipEntity(
                fromPersonId = anchorId,
                toPersonId = otherId,
                type = RelationshipType.EXTENDED,
                subType = extendedSubType.name,
                customLabel = customExtendedLabel?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
        repo.addRelationship(rel)
    }

    fun updatePersonCanvasPosition(personId: String, newX: Float, newY: Float) {
        val person = uiState.value.persons.firstOrNull { it.id == personId } ?: return
        viewModelScope.launch {
            repo.savePerson(
                person.copy(
                    posX = newX,
                    posY = newY,
                    isPinnedPosition = true
                )
            )
        }
    }

    fun tidyLayout() {
        val state = uiState.value
        if (state.persons.isEmpty()) return
        viewModelScope.launch {
            repo.recomputeAndSaveLayout()
            _messages.emit("Stammbaum aufgeräumt")
        }
    }

    fun deletePerson(person: PersonEntity) {
        viewModelScope.launch {
            if (_selectedPersonId.value == person.id) {
                _selectedPersonId.value = null
            }
            repo.deletePerson(person)
            repo.recomputeAndSaveLayout()
            _messages.emit("${person.fullName} gelöscht")
        }
    }

    fun deleteRelationship(relationshipId: String) {
        viewModelScope.launch {
            repo.deleteRelationship(relationshipId)
            repo.recomputeAndSaveLayout()
            _messages.emit("Beziehung entfernt")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefs.setDynamicColor(enabled) }
    }

    fun setGithubToken(token: String) {
        viewModelScope.launch {
            prefs.setGithubToken(token)
            _messages.emit("Update-Token gespeichert")
        }
    }

    fun exportZip(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        repo.exportZip(out)
                    } ?: throw IllegalStateException("Datei konnte nicht zum Schreiben geöffnet werden")
                }
            }.onSuccess {
                _messages.emit("Backup (.zip) erfolgreich exportiert")
            }.onFailure { err ->
                _messages.emit("Export fehlgeschlagen: ${err.localizedMessage ?: "Unbekannter Fehler"}")
            }
        }
    }

    fun importZip(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        repo.importZipReplaceAll(input)
                    } ?: throw IllegalStateException("Datei konnte nicht gelesen werden")
                }
            }.onSuccess { count ->
                _selectedPersonId.value = null
                _messages.emit("Backup wiederhergestellt ($count Personen)")
            }.onFailure { err ->
                _messages.emit("Import fehlgeschlagen: ${err.localizedMessage ?: "Ungültige Datei"}")
            }
        }
    }

    fun exportGedcom(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        repo.exportGedcom(out)
                    } ?: throw IllegalStateException("Datei konnte nicht zum Schreiben geöffnet werden")
                }
            }.onSuccess {
                _messages.emit("GEDCOM (.ged) exportiert")
            }.onFailure { err ->
                _messages.emit("GEDCOM-Export fehlgeschlagen: ${err.localizedMessage ?: "Fehler"}")
            }
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) {
                _updateState.value = UpdateUiState.Checking
            }
            val token = prefs.githubToken.first()
            updateManager.checkForUpdate(token)
                .onSuccess { info ->
                    if (info != null) {
                        _updateState.value = UpdateUiState.Available(info)
                    } else {
                        _updateState.value = UpdateUiState.Idle
                        if (!silent) {
                            _messages.emit("App ist auf dem neuesten Stand")
                        }
                    }
                }
                .onFailure { err ->
                    if (silent) {
                        _updateState.value = UpdateUiState.Idle
                    } else {
                        _updateState.value = UpdateUiState.Error(
                            err.localizedMessage ?: "Update-Prüfung fehlgeschlagen"
                        )
                    }
                }
        }
    }

    fun downloadAndInstallUpdate(info: AppUpdateInfo) {
        viewModelScope.launch {
            _updateState.value = UpdateUiState.Downloading(info, 0f)
            val token = prefs.githubToken.first()
            updateManager.downloadApk(
                info = info,
                githubToken = token,
                onProgress = { progress ->
                    _updateState.value = UpdateUiState.Downloading(info, progress)
                }
            ).onSuccess { apkFile ->
                if (updateManager.canRequestPackageInstalls()) {
                    _updateState.value = UpdateUiState.ReadyToInstall(info, apkFile)
                } else {
                    _updateState.value = UpdateUiState.NeedsInstallPermission(info, apkFile)
                }
            }.onFailure { err ->
                _updateState.value = UpdateUiState.Error(
                    err.localizedMessage ?: "Download fehlgeschlagen"
                )
            }
        }
    }

    fun onInstallPermissionReturned() {
        val current = _updateState.value
        if (current is UpdateUiState.NeedsInstallPermission && updateManager.canRequestPackageInstalls()) {
            _updateState.value = UpdateUiState.ReadyToInstall(current.info, current.apkFile)
        }
    }

    fun buildUnknownSourcesSettingsIntent(): Intent =
        updateManager.buildUnknownSourcesSettingsIntent()

    fun buildInstallIntent(apkFile: File): Intent =
        updateManager.buildInstallIntent(apkFile)

    fun dismissUpdateDialog() {
        _updateState.value = UpdateUiState.Idle
    }
}
