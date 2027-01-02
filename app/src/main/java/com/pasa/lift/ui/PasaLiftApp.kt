package com.pasa.lift.ui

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
import androidx.compose.material3.MaterialTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasaLiftApp(viewModel: PasaLiftViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    var infoOpen by remember { mutableStateOf(false) }
    var editorOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val message = viewModel.state.message
    LaunchedEffect(message) {
        if (!message.isNullOrBlank()) {
            snackbar.showSnackbar(message)
            viewModel.clearMessage()
        }
    }
    val title = when {
        infoOpen -> "Информация"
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
                            infoOpen = false
                            editorOpen = false
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    }
                },
                actions = {
                    if (!infoOpen) {
                        IconButton(onClick = {
                            editorOpen = false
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
                        editorOpen = false
                    },
                    icon = { Icon(Icons.Outlined.Person, contentDescription = "Профиль") },
                    label = { Text("Профиль", maxLines = 1, softWrap = false) },
                )
                NavigationBarItem(
                    selected = tab == 1 && !infoOpen && !editorOpen,
                    onClick = {
                        tab = 1
                        infoOpen = false
                        editorOpen = false
                    },
                    icon = { Icon(Icons.AutoMirrored.Outlined.List, contentDescription = "Каталог") },
                    label = { Text("Каталог", maxLines = 1, softWrap = false) },
                )
                NavigationBarItem(
                    selected = tab == 2 && !infoOpen && !editorOpen,
                    onClick = {
                        tab = 2
                        infoOpen = false
                        editorOpen = false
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
            editorOpen -> ProgramEditorScreen(
                viewModel = viewModel,
                modifier = modifier,
                onCreated = { editorOpen = false },
            )
            tab == 0 -> ProfileScreen(viewModel, modifier)
            tab == 1 -> CatalogScreen(viewModel, modifier)
            else -> ProgramScreen(
                viewModel = viewModel,
                modifier = modifier,
                onCreateProgram = {
                    tab = 2
                    editorOpen = true
                },
            )
        }
    }
}
