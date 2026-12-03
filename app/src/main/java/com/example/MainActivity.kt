package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.model.SearchResultItem
import com.example.core.model.SearchResultType
import com.example.feature.dashboard.DashboardScreen
import com.example.feature.diagnostics.DiagnosticsHubScreen
import com.example.feature.diagnostics.DiagnosticsSubTab
import com.example.feature.encyclopedia.EncyclopediaHubScreen
import com.example.feature.encyclopedia.EncyclopediaSection
import com.example.feature.servicehistory.MyTrucksAndHistoryScreen
import com.example.feature.settings.MoreAndSettingsScreen
import com.example.ui.ManAppViewModel
import com.example.ui.theme.ManDiagnosticProTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ManDiagnosticProApp()
        }
    }
}

private enum class MainTab(
    val labelAr: String,
    val labelEn: String,
    val icon: ImageVector,
    val tag: String
) {
    HOME("الرئيسية", "Home", Icons.Filled.Home, "nav_home"),
    DIAGNOSTICS("التشخيص", "Diagnostics", Icons.Filled.Analytics, "nav_diagnostics"),
    ENCYCLOPEDIA("الموسوعة", "Encyclopedia", Icons.Filled.MenuBook, "nav_encyclopedia"),
    MY_TRUCKS("شاحناتي", "My Trucks", Icons.Filled.LocalShipping, "nav_my_trucks"),
    MORE("المزيد", "More", Icons.Filled.MoreHoriz, "nav_more")
}

@Composable
fun ManDiagnosticProApp(
    viewModel: ManAppViewModel = viewModel()
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.flushSession() }

    var currentTabName by rememberSaveable { mutableStateOf(MainTab.HOME.name) }
    val currentTab = MainTab.valueOf(currentTabName)

    var diagSubTab by remember { mutableStateOf(DiagnosticsSubTab.BATCH_FAULTS) }
    var diagTargetTreeId by remember { mutableStateOf<String?>(null) }
    var diagTargetSymptomId by remember { mutableStateOf<String?>(null) }

    var encSection by remember { mutableStateOf(EncyclopediaSection.SENSORS) }
    var encTargetEntityId by remember { mutableStateOf<String?>(null) }

    fun navigateToTab(tab: MainTab) {
        currentTabName = tab.name
    }

    fun handleSearchResult(item: SearchResultItem) {
        when (item.type) {
            SearchResultType.FAULT_CODE -> {
                encSection = EncyclopediaSection.FAULTS
                encTargetEntityId = item.id
                navigateToTab(MainTab.ENCYCLOPEDIA)
            }
            SearchResultType.SENSOR -> {
                encSection = EncyclopediaSection.SENSORS
                encTargetEntityId = item.id
                navigateToTab(MainTab.ENCYCLOPEDIA)
            }
            SearchResultType.CONTROL_UNIT, SearchResultType.PIN -> {
                encSection = EncyclopediaSection.CONTROL_UNITS
                encTargetEntityId = item.id
                navigateToTab(MainTab.ENCYCLOPEDIA)
            }
            SearchResultType.TRUCK -> {
                encSection = EncyclopediaSection.TRUCKS
                encTargetEntityId = item.id
                navigateToTab(MainTab.ENCYCLOPEDIA)
            }
            SearchResultType.ENGINE -> {
                encSection = EncyclopediaSection.ENGINES
                encTargetEntityId = item.id
                navigateToTab(MainTab.ENCYCLOPEDIA)
            }
            SearchResultType.DIAGRAM -> {
                encSection = EncyclopediaSection.DIAGRAMS
                encTargetEntityId = item.id
                navigateToTab(MainTab.ENCYCLOPEDIA)
            }
            SearchResultType.SYMPTOM -> {
                diagSubTab = DiagnosticsSubTab.SYMPTOMS
                diagTargetSymptomId = item.id
                navigateToTab(MainTab.DIAGNOSTICS)
            }
            SearchResultType.WORKSHOP_NOTE -> {
                navigateToTab(MainTab.MY_TRUCKS)
            }
        }
    }

    // Return to Home tab on hardware back when on another main tab
    BackHandler(enabled = currentTab != MainTab.HOME) {
        navigateToTab(MainTab.HOME)
    }

    val layoutDir = if (prefs.isArabicRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val baseDensity = LocalDensity.current
    val customDensity = Density(
        density = baseDensity.density,
        fontScale = baseDensity.fontScale * prefs.fontScaleMultiplier
    )

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDir,
        LocalDensity provides customDensity
    ) {
        ManDiagnosticProTheme(darkTheme = prefs.isDarkTheme) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp

                    Scaffold(
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                        bottomBar = {
                            if (!useNavRail) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 4.dp
                                ) {
                                    MainTab.entries.forEach { tab ->
                                        NavigationBarItem(
                                            selected = currentTab == tab,
                                            onClick = { navigateToTab(tab) },
                                            icon = { Icon(tab.icon, contentDescription = tab.labelAr) },
                                            label = {
                                                Text(
                                                    text = if (prefs.isArabicRtl) tab.labelAr else tab.labelEn,
                                                    maxLines = 1,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            },
                                            modifier = Modifier.testTag(tab.tag)
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (useNavRail) {
                                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                                    MainTab.entries.forEach { tab ->
                                        NavigationRailItem(
                                            selected = currentTab == tab,
                                            onClick = { navigateToTab(tab) },
                                            icon = { Icon(tab.icon, contentDescription = tab.labelAr) },
                                            label = {
                                                Text(
                                                    text = if (prefs.isArabicRtl) tab.labelAr else tab.labelEn,
                                                    maxLines = 1
                                                )
                                            },
                                            modifier = Modifier.testTag(tab.tag)
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                when (currentTab) {
                                    MainTab.HOME -> DashboardScreen(
                                        viewModel = viewModel,
                                        onOpenBatchDiagnosis = {
                                            diagSubTab = DiagnosticsSubTab.BATCH_FAULTS
                                            navigateToTab(MainTab.DIAGNOSTICS)
                                        },
                                        onOpenGuidedDiagnosis = {
                                            diagSubTab = DiagnosticsSubTab.GUIDED_TREE
                                            navigateToTab(MainTab.DIAGNOSTICS)
                                        },
                                        onOpenSensors = {
                                            encSection = EncyclopediaSection.SENSORS
                                            encTargetEntityId = null
                                            navigateToTab(MainTab.ENCYCLOPEDIA)
                                        },
                                        onOpenControlUnits = {
                                            encSection = EncyclopediaSection.CONTROL_UNITS
                                            encTargetEntityId = null
                                            navigateToTab(MainTab.ENCYCLOPEDIA)
                                        },
                                        onOpenDiagrams = {
                                            encSection = EncyclopediaSection.DIAGRAMS
                                            encTargetEntityId = null
                                            navigateToTab(MainTab.ENCYCLOPEDIA)
                                        },
                                        onOpenFaultLibrary = {
                                            encSection = EncyclopediaSection.FAULTS
                                            encTargetEntityId = null
                                            navigateToTab(MainTab.ENCYCLOPEDIA)
                                        },
                                        onOpenMultimeter = {
                                            encSection = EncyclopediaSection.MULTIMETER
                                            encTargetEntityId = null
                                            navigateToTab(MainTab.ENCYCLOPEDIA)
                                        },
                                        onOpenSymptoms = {
                                            diagSubTab = DiagnosticsSubTab.SYMPTOMS
                                            diagTargetSymptomId = null
                                            navigateToTab(MainTab.DIAGNOSTICS)
                                        },
                                        onOpenMyTrucks = {
                                            navigateToTab(MainTab.MY_TRUCKS)
                                        },
                                        onSearchResultClick = ::handleSearchResult
                                    )

                                    MainTab.DIAGNOSTICS -> DiagnosticsHubScreen(
                                        viewModel = viewModel,
                                        initialSubTab = diagSubTab,
                                        initialTreeId = diagTargetTreeId,
                                        initialSymptomId = diagTargetSymptomId
                                    )

                                    MainTab.ENCYCLOPEDIA -> EncyclopediaHubScreen(
                                        viewModel = viewModel,
                                        initialSection = encSection,
                                        initialEntityId = encTargetEntityId,
                                        onLaunchGuidedTree = { treeId ->
                                            diagTargetTreeId = treeId
                                            diagSubTab = DiagnosticsSubTab.GUIDED_TREE
                                            navigateToTab(MainTab.DIAGNOSTICS)
                                        }
                                    )

                                    MainTab.MY_TRUCKS -> MyTrucksAndHistoryScreen(viewModel = viewModel)

                                    MainTab.MORE -> MoreAndSettingsScreen(viewModel = viewModel)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
