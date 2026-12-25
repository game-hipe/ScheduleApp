package ru.kit.schedule.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

@Composable
fun ScheduleRoot(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showGroupPicker by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            viewModel.setNotifications(false)
            scope.launch {
                snackbarHostState.showSnackbar("Уведомления выключены: разрешите их в настройках Android")
            }
        }
    }

    val toggleNotifications: (Boolean) -> Unit = { enabled ->
        when {
            !enabled -> viewModel.setNotifications(false)
            Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED -> {
                viewModel.setNotifications(true)
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> viewModel.setNotifications(true)
        }
    }

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(state.requestGroupPicker) {
        if (state.requestGroupPicker) {
            showGroupPicker = true
            viewModel.consumeGroupPickerRequest()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                        label = { Text("Расписание") },
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Настройки") },
                    )
                }
            }
        },
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(bottom = innerPadding.calculateBottomPadding())

        Crossfade(targetState = tab, label = "tabs") { index ->
            if (index == 0) {
                ScheduleScreen(
                    state = state,
                    onRefresh = { viewModel.refresh() },
                    onSelectDate = viewModel::selectDate,
                    onOpenGroupPicker = { showGroupPicker = true },
                    onOpenSettings = { tab = 1 },
                    onSelectSubgroup = { viewModel.selectSubgroup(it) },
                    onEnableNotifications = { toggleNotifications(true) },
                    onDismissError = viewModel::dismissError,
                    modifier = contentModifier,
                )
            } else {
                SettingsScreen(
                    state = state,
                    onSaveUrl = viewModel::saveUrlAndRefresh,
                    onRefresh = { viewModel.refresh() },
                    onOpenGroupPicker = { showGroupPicker = true },
                    onSelectSubgroup = { viewModel.selectSubgroup(it) },
                    onSetInterval = viewModel::setInterval,
                    onToggleNotifications = toggleNotifications,
                    onClearStorage = viewModel::clearStorage,
                    modifier = contentModifier,
                )
            }
        }
    }

    if (showGroupPicker) {
        val lessonCounts = remember(state.stored.lessons) {
            state.stored.lessons.groupingBy { it.group }.eachCount()
        }
        GroupPickerSheet(
            groups = state.stored.groups,
            selectedGroup = state.settings.group,
            lessonCounts = lessonCounts,
            onSelect = { group ->
                viewModel.selectGroup(group)
                showGroupPicker = false
            },
            onDismiss = { showGroupPicker = false },
        )
    }
}
