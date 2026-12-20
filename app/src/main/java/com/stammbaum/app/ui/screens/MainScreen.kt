package com.stammbaum.app.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.FilledTonalButton

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stammbaum.app.BuildConfig
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.model.CanvasViewMode
import com.stammbaum.app.data.model.ThemeMode
import com.stammbaum.app.domain.AutoLayoutEngine
import com.stammbaum.app.domain.MindmapEdge
import com.stammbaum.app.domain.MindmapLayoutEngine
import androidx.compose.material.icons.outlined.Cloud
import com.stammbaum.app.ui.QuickRelationContext
import com.stammbaum.app.ui.StammbaumViewModel
import com.stammbaum.app.ui.UpdateUiState
import com.stammbaum.app.ui.canvas.FamilyTreeCanvas
import com.stammbaum.app.ui.canvas.PersonAvatar
import com.stammbaum.app.ui.sheets.LinkExistingPersonSheet
import com.stammbaum.app.ui.sheets.PersonDetailSheet
import com.stammbaum.app.ui.sheets.PersonEditorSheet
import java.time.LocalDate

@Composable
fun MainScreen(viewModel: StammbaumViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()
    var showCloudDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val density = LocalDensity.current
    val snackbarHostState = remember { SnackbarHostState() }

    val installPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onInstallPermissionReturned()
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val manualOrder by viewModel.manualOrder.collectAsStateWithLifecycle()

    val layoutResult = remember(
        state.viewMode,
        state.focusPersonId,
        state.persons,
        state.relationships,
        manualOrder
    ) {
        MindmapLayoutEngine.compute(
            mode = state.viewMode,
            focusPersonId = state.focusPersonId,
            persons = state.persons,
            relationships = state.relationships,
            manualOrder = manualOrder
        )
    }

    var selectedEdge by remember { mutableStateOf<MindmapEdge?>(null) }

    LaunchedEffect(state.viewMode) {
        selectedEdge = null
    }

    val pathResult = remember(
        state.viewMode,
        state.pathStartId,
        state.pathEndId,
        state.relationships,
        layoutResult.edges
    ) {
        val startId = state.pathStartId
        val endId = state.pathEndId
        if (state.viewMode != CanvasViewMode.TREE && startId != null && endId != null) {
            MindmapLayoutEngine.findShortestPath(
                startId = startId,
                endId = endId,
                relationships = state.relationships,
                edges = layoutResult.edges
            )
        } else null
    }

    // Canvas viewport state
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset(180f, 320f)) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var hasInitializedCenter by remember { mutableStateOf(false) }

    fun focusOnPerson(person: PersonEntity) {
        if (canvasSize.width == 0 || canvasSize.height == 0) return
        val positioned = layoutResult.persons.find { it.id == person.id } ?: person
        val targetScale = scale.coerceIn(0.8f, 1.25f)
        val centerX = (positioned.posX + AutoLayoutEngine.CARD_WIDTH / 2f) * density.density
        val centerY = (positioned.posY + AutoLayoutEngine.CARD_HEIGHT / 2f) * density.density
        scale = targetScale
        panOffset = Offset(
            x = canvasSize.width / 2f - centerX * targetScale,
            y = canvasSize.height / 2f - centerY * targetScale
        )
    }

    fun fitToScreen() {
        val displayPersons = layoutResult.persons
        if (displayPersons.isEmpty() || canvasSize.width == 0 || canvasSize.height == 0) return
        val minX = displayPersons.minOf { it.posX } * density.density
        val maxX = (displayPersons.maxOf { it.posX } + AutoLayoutEngine.CARD_WIDTH) * density.density
        val minY = displayPersons.minOf { it.posY } * density.density
        val maxY = (displayPersons.maxOf { it.posY } + AutoLayoutEngine.CARD_HEIGHT) * density.density

        val contentW = (maxX - minX).coerceAtLeast(1f)
        val contentH = (maxY - minY).coerceAtLeast(1f)
        val padding = with(density) { 48.dp.toPx() }
        val availW = (canvasSize.width - padding * 2).coerceAtLeast(100f)
        val availH = (canvasSize.height - padding * 3).coerceAtLeast(100f)

        val newScale = minOf(availW / contentW, availH / contentH, 1.2f).coerceIn(0.05f, 1.5f)
        val centerX = (minX + maxX) / 2f
        val centerY = (minY + maxY) / 2f
        scale = newScale
        panOffset = Offset(
            x = canvasSize.width / 2f - centerX * newScale,
            y = canvasSize.height / 2f - centerY * newScale
        )
    }

    LaunchedEffect(state.persons.size, canvasSize, state.viewMode, layoutResult.focusId) {
        if (state.persons.isNotEmpty() && canvasSize.width > 0) {
            if (!hasInitializedCenter || state.viewMode != CanvasViewMode.TREE) {
                fitToScreen()
                hasInitializedCenter = true
            }
        }
    }

    // Sheet & dialog states
    var showEditor by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(false) }
    var editingPerson by remember { mutableStateOf<PersonEntity?>(null) }
    var quickRelationContext by remember { mutableStateOf<QuickRelationContext?>(null) }
    var linkExistingContext by remember { mutableStateOf<QuickRelationContext?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var pendingDeletePerson by remember { mutableStateOf<PersonEntity?>(null) }
    var pendingImportUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var showTokenDialog by remember { mutableStateOf(false) }

    // SAF Launchers for ZIP & GEDCOM
    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportZip(uri)
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            if (state.persons.isEmpty()) {
                viewModel.importZip(uri)
            } else {
                pendingImportUri = uri
            }
        }
    }

    val exportGedcomLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            viewModel.exportGedcom(uri)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding() * 0f)
        ) {
            // Infinite Zoom/Pan Canvas
            FamilyTreeCanvas(
                persons = layoutResult.persons,
                relationships = state.relationships,
                selectedPersonId = state.selectedPersonId,
                scale = scale,
                panOffset = panOffset,
                onTransformChange = { newScale, newPan ->
                    scale = newScale
                    panOffset = newPan
                },
                onCanvasSizeChanged = { canvasSize = it },
                onPersonClick = { person ->
                    selectedEdge = null
                    if (state.pathModeActive && state.viewMode != CanvasViewMode.TREE) {
                        viewModel.selectPersonForPath(person.id)
                    } else {
                        viewModel.selectPerson(person.id)
                    }
                },
                portraitFileProvider = { viewModel.getPortraitFile(it) },
                viewMode = state.viewMode,
                mindmapEdges = layoutResult.edges,
                showAllExtendedLines = state.showAllExtendedLines,
                focusPersonId = layoutResult.focusId,
                selectedEdge = selectedEdge,
                onEdgeClick = { edge ->
                    selectedEdge = edge
                },
                onCanvasTap = {
                    selectedEdge = null
                },
                onPersonLongClick = { person ->
                    if (state.viewMode != CanvasViewMode.TREE) {
                        selectedEdge = null
                        viewModel.selectPersonForPath(person.id)
                    }
                },
                highlightedPathNodes = pathResult?.nodeIds?.toSet().orEmpty(),
                highlightedPathEdges = pathResult?.edgePairs.orEmpty(),
                pathStartId = state.pathStartId,
                pathEndId = state.pathEndId
            )

            // Empty State Welcome Card
            if (state.persons.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccountTree,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Dein Stammbaum ist noch leer",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Starte mit der ersten Person oder stelle ein vorhandenes ZIP-Backup wieder her.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    editingPerson = null
                                    quickRelationContext = null
                                    showEditor = true
                                }
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Erste Person")
                            }
                            OutlinedButton(
                                onClick = {
                                    importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                }
                            ) {
                                Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ZIP-Import")
                            }
                        }
                    }
                }
            }

            // Floating Google-style Search Bar + Menu
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Suchen",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (state.searchQuery.isEmpty()) {
                                Text(
                                    text = "Person suchen (${state.persons.size})…",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = { viewModel.updateSearchQuery(it) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.updateSearchQuery("") },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Suche leeren")
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Menü")
                            }
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Backup exportieren (.zip)") },
                                    leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        exportZipLauncher.launch("stammbaum-${LocalDate.now()}.zip")
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Backup importieren (.zip)") },
                                    leadingIcon = { Icon(Icons.Outlined.Upload, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("GEDCOM exportieren (.ged)") },
                                    leadingIcon = { Icon(Icons.Outlined.AccountTree, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        exportGedcomLauncher.launch("stammbaum-${LocalDate.now()}.ged")
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Design: Hell") },
                                    leadingIcon = { Icon(Icons.Outlined.LightMode, contentDescription = null) },
                                    trailingIcon = {
                                        if (state.themeMode == ThemeMode.LIGHT) Text("✓")
                                    },
                                    onClick = {
                                        viewModel.setThemeMode(ThemeMode.LIGHT)
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Design: Dunkel") },
                                    leadingIcon = { Icon(Icons.Outlined.DarkMode, contentDescription = null) },
                                    trailingIcon = {
                                        if (state.themeMode == ThemeMode.DARK) Text("✓")
                                    },
                                    onClick = {
                                        viewModel.setThemeMode(ThemeMode.DARK)
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Design: System") },
                                    leadingIcon = { Icon(Icons.Outlined.SettingsBrightness, contentDescription = null) },
                                    trailingIcon = {
                                        if (state.themeMode == ThemeMode.SYSTEM) Text("✓")
                                    },
                                    onClick = {
                                        viewModel.setThemeMode(ThemeMode.SYSTEM)
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Material You Farben") },
                                    leadingIcon = { Icon(Icons.Outlined.Palette, contentDescription = null) },
                                    trailingIcon = {
                                        Switch(
                                            checked = state.dynamicColor,
                                            onCheckedChange = { viewModel.setDynamicColor(it) }
                                        )
                                    },
                                    onClick = {
                                        viewModel.setDynamicColor(!state.dynamicColor)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Alle Nebenlinien anzeigen") },
                                    leadingIcon = { Icon(Icons.Outlined.Visibility, contentDescription = null) },
                                    trailingIcon = {
                                        Switch(
                                            checked = state.showAllExtendedLines,
                                            onCheckedChange = { viewModel.setShowAllExtendedLines(it) }
                                        )
                                    },
                                    onClick = {
                                        viewModel.setShowAllExtendedLines(!state.showAllExtendedLines)
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (cloudSyncState.isSignedIn) "Cloud-Sync (${cloudSyncState.email ?: "aktiv"})"
                                            else "Cloud-Sync & Web-App"
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Cloud, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showCloudDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Nach Updates suchen (v${BuildConfig.VERSION_NAME})") },
                                    leadingIcon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        viewModel.checkForUpdates(silent = false)
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (state.githubToken.isBlank()) "GitHub Update-Token setzen"
                                            else "GitHub Update-Token ändern"
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        showTokenDialog = true
                                    }
                                )
                            }
                        }
                    }
                }

                // Compact View Mode Switcher (Stammbaum | Fokus | Netz | Horizontal | Weg)
                if (state.searchResults.isEmpty() && state.persons.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(CanvasViewMode.entries, key = { it.name }) { mode ->
                            val selected = state.viewMode == mode
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setViewMode(mode) },
                                label = {
                                    Text(
                                        text = mode.labelDe,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                        if (state.viewMode == CanvasViewMode.TREE) {
                            item(key = "sort_mode_chip") {
                                FilterChip(
                                    selected = sortMode,
                                    onClick = { sortMode = !sortMode },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.SwapHoriz,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "Sortieren",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                )
                            }
                        } else {
                            item(key = "path_mode_chip") {
                                FilterChip(
                                    selected = state.pathModeActive,
                                    onClick = { viewModel.togglePathMode() },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Timeline,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "Weg",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                )
                            }
                        }
                    }

                    if (state.pathModeActive && state.viewMode != CanvasViewMode.TREE) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val personById = remember(state.persons) { state.persons.associateBy { it.id } }
                        val startName = state.pathStartId?.let { personById[it]?.firstName }
                        val endName = state.pathEndId?.let { personById[it]?.firstName }
                        val bannerText = when {
                            startName == null -> "Weg: 1. Person antippen (oder gedrückt halten)"
                            endName == null -> "Start: $startName → 2. Person antippen"
                            pathResult != null -> {
                                val names = pathResult.nodeIds.mapNotNull { personById[it]?.firstName }
                                val steps = (pathResult.nodeIds.size - 1).coerceAtLeast(0)
                                "${names.joinToString(" → ")} ($steps ${if (steps == 1) "Schritt" else "Schritte"})"
                            }
                            else -> "Kein Verbindungsweg zwischen $startName und $endName"
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.95f),
                            tonalElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Timeline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = bannerText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.clearPath() },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Weg zurücksetzen",
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Search results dropdown
                if (state.searchResults.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 260.dp)
                        ) {
                            items(state.searchResults, key = { it.id }) { person ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.updateSearchQuery("")
                                            viewModel.selectPerson(person.id)
                                            focusOnPerson(person)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    PersonAvatar(
                                        person = person,
                                        portraitFile = viewModel.getPortraitFile(person.photoPath),
                                        sizeDp = 36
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
                    }
                }
            }

            // Floating Edge Info Card when a connection is tapped in Mindmap views
            val activeEdge = selectedEdge
            if (activeEdge != null && state.viewMode != CanvasViewMode.TREE) {
                val fromPerson = state.persons.firstOrNull { it.id == activeEdge.fromId }
                val toPerson = state.persons.firstOrNull { it.id == activeEdge.toId }
                if (fromPerson != null && toPerson != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, bottom = 16.dp, end = 124.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${fromPerson.firstName} ↔ ${toPerson.firstName}",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subtitle = listOfNotNull(
                                        activeEdge.typeLabel.takeIf { it.isNotBlank() } ?: activeEdge.label,
                                        activeEdge.dateInfo
                                    ).joinToString(" · ")
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (activeEdge.relationshipId != null) {
                                    IconButton(
                                        onClick = {
                                            viewModel.deleteRelationship(activeEdge.relationshipId)
                                            selectedEdge = null
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Beziehung löschen",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { selectedEdge = null },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Schließen",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AssistChip(
                                    onClick = {
                                        selectedEdge = null
                                        viewModel.selectPerson(fromPerson.id)
                                        focusOnPerson(fromPerson)
                                    },
                                    label = { Text(fromPerson.firstName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                                AssistChip(
                                    onClick = {
                                        selectedEdge = null
                                        viewModel.selectPerson(toPerson.id)
                                        focusOnPerson(toPerson)
                                    },
                                    label = { Text(toPerson.firstName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }
            }

            // Sortieren bottom bar
            val sortTarget = state.selectedPerson
            if (sortMode && state.viewMode == CanvasViewMode.TREE) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, bottom = 16.dp, end = 88.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(
                            text = if (sortTarget != null) "Sortieren: ${sortTarget.firstName}" else "Person antippen zum Sortieren",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (sortTarget != null) {
                                FilledTonalButton(
                                    onClick = { viewModel.moveSibling(sortTarget.id, -1) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("← Links", style = MaterialTheme.typography.labelMedium)
                                }
                                FilledTonalButton(
                                    onClick = { viewModel.moveSibling(sortTarget.id, 1) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("Rechts →", style = MaterialTheme.typography.labelMedium)
                                }
                                FilledTonalButton(
                                    onClick = { viewModel.flipCouple(sortTarget.id) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("Partner", style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(
                                    onClick = { viewModel.resetManualOrderForPerson(sortTarget.id) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text("Zurücksetzen", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom-right floating controls
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                if (state.persons.isNotEmpty()) {
                    FilledTonalIconButton(onClick = { fitToScreen() }) {
                        Icon(Icons.Outlined.CenterFocusStrong, contentDescription = "Alles einpassen")
                    }
                    FilledTonalIconButton(onClick = { viewModel.tidyLayout() }) {
                        Icon(Icons.Outlined.AccountTree, contentDescription = "Stammbaum aufräumen")
                    }
                }
                ExtendedFloatingActionButton(
                    onClick = {
                        editingPerson = null
                        quickRelationContext = null
                        showEditor = true
                    },
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text("Person") }
                )
            }
        }
    }

    // Person Detail Sheet
    val selectedPerson = state.selectedPerson
    if (selectedPerson != null && !showEditor && linkExistingContext == null && !sortMode) {
        val relations = remember(selectedPerson.id, state.persons, state.relationships) {
            viewModel.resolveRelationsFor(selectedPerson.id)
        }
        PersonDetailSheet(
            person = selectedPerson,
            portraitFile = viewModel.getPortraitFile(selectedPerson.photoPath),
            relations = relations,
            onDismiss = { viewModel.selectPerson(null) },
            onEditPerson = { person ->
                editingPerson = person
                quickRelationContext = null
                showEditor = true
            },
            onDeletePerson = { person ->
                pendingDeletePerson = person
            },
            onQuickAddNew = { kind ->
                editingPerson = null
                quickRelationContext = QuickRelationContext(selectedPerson, kind)
                showEditor = true
            },
            onQuickLinkExisting = { kind ->
                linkExistingContext = QuickRelationContext(selectedPerson, kind)
            },
            onSelectRelatedPerson = { other ->
                viewModel.selectPerson(other.id)
                focusOnPerson(other)
            },
            onDeleteRelationship = { relId ->
                viewModel.deleteRelationship(relId)
            },
            onStartPathFrom = { person ->
                viewModel.startPathFrom(person.id)
            }
        )
    }

    // Person Editor Sheet (Create / Edit / Quick-Add)
    if (showEditor) {
        PersonEditorSheet(
            existingPerson = editingPerson,
            existingPortraitFile = viewModel.getPortraitFile(editingPerson?.photoPath),
            relationContext = quickRelationContext,
            loadBitmapForCrop = { uri -> viewModel.loadOrientedBitmapFromUri(uri) },
            onDismiss = {
                showEditor = false
                editingPerson = null
                quickRelationContext = null
            },
            onSave = { first, last, birthName, gender, birthDate, deathDate, notes, uri, croppedBmp, removePhoto, partSub, pcSub, extSub, customLabel ->
                viewModel.savePersonAndOptionalRelation(
                    existingPerson = editingPerson,
                    firstName = first,
                    lastName = last,
                    birthName = birthName,
                    gender = gender,
                    birthDate = birthDate,
                    deathDate = deathDate,
                    notes = notes,
                    pickedPhotoUri = uri,
                    croppedBitmap = croppedBmp,
                    removeExistingPhoto = removePhoto,
                    relationContext = quickRelationContext,
                    partnershipSubType = partSub,
                    parentChildSubType = pcSub,
                    extendedSubType = extSub,
                    customExtendedLabel = customLabel
                )
                showEditor = false
                editingPerson = null
                quickRelationContext = null
            }
        )
    }

    // Link Existing Person Sheet
    val linkCtx = linkExistingContext
    if (linkCtx != null) {
        LinkExistingPersonSheet(
            relationContext = linkCtx,
            allPersons = state.persons,
            allRelationships = state.relationships,
            portraitFileProvider = { viewModel.getPortraitFile(it) },
            onDismiss = { linkExistingContext = null },
            onSelectPersons = { targets, partSub, pcSub, extSub, customLabel ->
                viewModel.linkExistingPersons(
                    anchorPersonId = linkCtx.anchorPerson.id,
                    targetPersonIds = targets.map { it.id },
                    kind = linkCtx.kind,
                    partnershipSubType = partSub,
                    parentChildSubType = pcSub,
                    extendedSubType = extSub,
                    customExtendedLabel = customLabel
                )
                linkExistingContext = null
            }
        )
    }

    // Delete Person Confirmation
    val toDelete = pendingDeletePerson
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeletePerson = null },
            title = { Text("${toDelete.fullName} löschen?") },
            text = { Text("Die Person und alle zugehörigen Verknüpfungen werden dauerhaft entfernt.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePerson(toDelete)
                        pendingDeletePerson = null
                    }
                ) {
                    Text("Löschen", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePerson = null }) {
                    Text("Abbrechen")
                }
            }
        )
    }

    // ZIP Import Confirmation
    val importUri = pendingImportUri
    if (importUri != null) {
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            title = { Text("Backup wiederherstellen?") },
            text = {
                Text("Beim Import werden alle aktuell in der App gespeicherten Personen, Beziehungen und Bilder durch das Backup ersetzt.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importZip(importUri)
                        pendingImportUri = null
                    }
                ) {
                    Text("Wiederherstellen")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportUri = null }) {
                    Text("Abbrechen")
                }
            }
        )
    }

    if (showTokenDialog) {
        var tokenInput by remember(state.githubToken) { mutableStateOf(state.githubToken) }
        AlertDialog(
            onDismissRequest = { showTokenDialog = false },
            title = { Text("GitHub Update-Token") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Für private GitHub-Repositories wird ein Personal Access Token (nur Leserecht auf Contents/Releases) benötigt.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("GitHub Token (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setGithubToken(tokenInput)
                        showTokenDialog = false
                    }
                ) {
                    Text("Speichern")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTokenDialog = false }) {
                    Text("Abbrechen")
                }
            }
        )
    }

    // In-App Update Dialog
    when (val uState = updateState) {
        UpdateUiState.Idle -> Unit

        UpdateUiState.Checking -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissUpdateDialog() },
                title = { Text("Suche nach Updates…") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Prüfe auf GitHub nach einer neuen Version.")
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                        Text("Abbrechen")
                    }
                }
            )
        }

        is UpdateUiState.Available -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissUpdateDialog() },
                title = { Text("Update verfügbar: v${uState.info.latestVersion}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Aktuelle Version: v${uState.info.currentVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (uState.info.releaseNotes.isNotBlank()) {
                            Text(
                                text = uState.info.releaseNotes,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = { viewModel.downloadAndInstallUpdate(uState.info) }) {
                        Text("Herunterladen & installieren")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                        Text("Später")
                    }
                }
            )
        }

        is UpdateUiState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Lade Update v${uState.info.latestVersion}…") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LinearProgressIndicator(
                            progress = { uState.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${(uState.progress * 100).toInt()} %",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateUiState.NeedsInstallPermission -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissUpdateDialog() },
                title = { Text("Berechtigung erforderlich") },
                text = {
                    Text("Bitte erlaube in den Android-Einstellungen, dass Stammbaum App-Updates installieren darf. Danach wird die Installation fortgesetzt.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            installPermissionLauncher.launch(viewModel.buildUnknownSourcesSettingsIntent())
                        }
                    ) {
                        Text("Einstellungen öffnen")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                        Text("Abbrechen")
                    }
                }
            )
        }

        is UpdateUiState.ReadyToInstall -> {
            LaunchedEffect(uState.apkFile.absolutePath) {
                context.startActivity(viewModel.buildInstallIntent(uState.apkFile))
                viewModel.dismissUpdateDialog()
            }
        }

        is UpdateUiState.Error -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissUpdateDialog() },
                title = { Text("Update fehlgeschlagen") },
                text = { Text(uState.message) },
                confirmButton = {
                    TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                        Text("OK")
                    }
                }
            )
        }
    }

    if (showCloudDialog) {
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { showCloudDialog = false },
            title = { Text("Cloud-Sync & Web-App") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (cloudSyncState.isSignedIn) {
                        Text(
                            text = "Angemeldet als ${cloudSyncState.email ?: "Google-Konto"}. Änderungen zwischen App und Browser werden automatisch synchronisiert.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text(
                            text = "Melde dich mit deinem Google-Konto an, um deinen Stammbaum in Echtzeit mit der Web-App zu synchronisieren.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    cloudSyncState.lastSyncMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(cloudSyncState.webAppUrl))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Web-Link kopieren")
                    }
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(cloudSyncState.webAppUrl)
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Im Browser öffnen")
                    }
                }
            },
            confirmButton = {
                if (cloudSyncState.isSignedIn) {
                    Button(onClick = { viewModel.syncCloudNow() }) {
                        Text(if (cloudSyncState.isSyncing) "Synchronisiert…" else "Jetzt syncen")
                    }
                } else {
                    Button(onClick = {
                        (context as? android.app.Activity)?.let { viewModel.signInCloud(it) }
                    }) {
                        Text("Mit Google anmelden")
                    }
                }
            },
            dismissButton = {
                Row {
                    if (cloudSyncState.isSignedIn) {
                        TextButton(onClick = { viewModel.signOutCloud() }) {
                            Text("Abmelden")
                        }
                    }
                    TextButton(onClick = { showCloudDialog = false }) {
                        Text("Schließen")
                    }
                }
            }
        )
    }
}
