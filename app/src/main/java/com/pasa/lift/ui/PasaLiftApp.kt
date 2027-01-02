package com.pasa.lift.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasaLiftApp(viewModel: PasaLiftViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    var infoOpen by remember { mutableStateOf(false) }
    var editorOpen by remember { mutableStateOf(false) }
    var editorCatalogOpen by remember { mutableStateOf(false) }
    var editorCatalogExerciseId by remember { mutableStateOf<String?>(null) }
    var editorDraft by remember { mutableStateOf<ProgramEditorDraft?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val message = viewModel.state.message
    LaunchedEffect(message) {
        if (!message.isNullOrBlank()) {
            snackbar.showSnackbar(message)
            viewModel.clearMessage()
        }
    }
    fun closeEditor() {
        editorOpen = false
        editorCatalogOpen = false
        editorCatalogExerciseId = null
        editorDraft = null
    }
    fun returnToEditor() {
        editorCatalogOpen = false
        editorCatalogExerciseId = null
        infoOpen = false
        tab = 2
    }
    BackHandler(enabled = infoOpen || editorOpen) {
        if (editorOpen && editorCatalogOpen) {
            returnToEditor()
        } else {
            infoOpen = false
            closeEditor()
        }
    }
    val title = when {
        infoOpen -> "Информация"
        editorOpen && editorCatalogOpen -> "Каталог"
        editorOpen && editorDraft?.editingId != null -> "Программа"
        editorOpen -> "Новая программа"
        tab == 0 -> "Профиль"
        tab == 1 -> "Каталог"
        else -> "Программа"
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(title, maxLines = 1, softWrap = false)
                },
                navigationIcon = {
                    if (infoOpen || editorOpen) {
                        IconButton(onClick = {
                            if (editorOpen && editorCatalogOpen) {
                                returnToEditor()
                            } else {
                                infoOpen = false
                                closeEditor()
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    }
                },
                actions = {
                    if (!infoOpen) {
                        IconButton(onClick = {
                            closeEditor()
                            infoOpen = true
                        }) {
                            Icon(Icons.Outlined.Info, contentDescription = "Информация")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0 && !infoOpen && !editorOpen,
                    onClick = {
                        tab = 0
                        infoOpen = false
                        closeEditor()
                    },
                    icon = { Icon(Icons.Outlined.Person, contentDescription = "Профиль") },
                    label = { Text("Профиль", maxLines = 1, softWrap = false) },
                )
                NavigationBarItem(
                    selected = (tab == 1 && !infoOpen && !editorOpen) || (editorOpen && editorCatalogOpen),
                    onClick = {
                        infoOpen = false
                        if (editorOpen) {
                            editorCatalogOpen = true
                            editorCatalogExerciseId = null
                        } else {
                            tab = 1
                        }
                    },
                    icon = { Icon(Icons.AutoMirrored.Outlined.List, contentDescription = "Каталог") },
                    label = { Text("Каталог", maxLines = 1, softWrap = false) },
                )
                NavigationBarItem(
                    selected = (tab == 2 && !infoOpen && !editorOpen) || (editorOpen && !editorCatalogOpen),
                    onClick = {
                        tab = 2
                        infoOpen = false
                        if (editorOpen) {
                            returnToEditor()
                        }
                    },
                    icon = { Icon(Icons.Outlined.DateRange, contentDescription = "Программа") },
                    label = { Text("Программа", maxLines = 1, softWrap = false) },
                )
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when {
            infoOpen -> InfoScreen(modifier)
            editorOpen && editorCatalogOpen -> CatalogScreen(
                viewModel = viewModel,
                modifier = modifier,
                focusExerciseId = editorCatalogExerciseId,
            )
            editorOpen && editorDraft != null -> ProgramEditorScreen(
                viewModel = viewModel,
                draft = editorDraft!!,
                modifier = modifier,
                onCreated = { closeEditor() },
                onOpenExercise = { id ->
                    editorCatalogExerciseId = id
                    editorCatalogOpen = true
                },
            )
            tab == 0 -> ProfileScreen(viewModel, modifier)
            tab == 1 -> CatalogScreen(viewModel, modifier)
            else -> ProgramScreen(
                viewModel = viewModel,
                modifier = modifier,
                onCreateProgram = {
                    tab = 2
                    editorDraft = ProgramEditorDraft(viewModel.state.snapshot.profile)
                    editorCatalogOpen = false
                    editorCatalogExerciseId = null
                    editorOpen = true
                },
                onEditProgram = {
                    val program = viewModel.state.snapshot.activeProgram ?: return@ProgramScreen
                    tab = 2
                    editorDraft = ProgramEditorDraft(viewModel.state.snapshot.profile, program)
                    editorCatalogOpen = false
                    editorCatalogExerciseId = null
                    editorOpen = true
                },
            )
        }
    }
}
