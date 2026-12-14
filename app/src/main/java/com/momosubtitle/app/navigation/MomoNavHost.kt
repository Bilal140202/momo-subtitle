package com.momosubtitle.app.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import android.app.Activity
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.momosubtitle.core.ui.IndigoPrimary
import com.momosubtitle.core.ui.Slate400
import com.momosubtitle.feature.editor.EditorScreen
import com.momosubtitle.feature.home.HomeScreen
import com.momosubtitle.feature.imports.ImportScreen
import com.momosubtitle.feature.models.ModelsScreen
import com.momosubtitle.feature.processing.ProcessingScreen
import com.momosubtitle.feature.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val MODELS = "models"
    const val SETTINGS = "settings"
    const val IMPORT = "import"
    const val PROCESSING = "processing/{runId}"
    const val EDITOR = "editor/{runId}"
    const val EXPORT = "export/{runId}"

    fun processing(runId: String) = "processing/$runId"
    fun editor(runId: String) = "editor/$runId"
    fun export(runId: String) = "export/$runId"
}

enum class TopLevelDestination(val route: String, val label: String, val icon: ImageVector) {
    HOME(Routes.HOME, "Home", Icons.Filled.Home),
    MODELS(Routes.MODELS, "Models", Icons.Filled.List)
}

@Composable
fun MomoRoot(initialMediaUri: String? = null) {
    val navController = rememberNavController()
    // The host activity, to tell a navigation apart from one issued while the
    // screen is already going away (see the import route below).
    val activity = LocalContext.current as? Activity

    // Opened from the share sheet or "Open with": start on Import with that file.
    // Navigating before the graph exists throws, so this is the start destination
    // rather than a LaunchedEffect.
    val startRoute = if (initialMediaUri.isNullOrBlank()) Routes.HOME else Routes.IMPORT
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val topLevel = TopLevelDestination.entries

    Scaffold(
        // Take the window insets ourselves (see the NavHost modifier), so a screen
        // can never draw under the status bar because the Scaffold already
        // consumed the inset and left nothing for statusBarsPadding to add.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentRoute in listOf(Routes.HOME, Routes.MODELS, Routes.SETTINGS)) {
                MomoBottomNavBar(
                    selectedRoute = currentRoute,
                    onSelect = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onAdd = { navController.navigate(Routes.IMPORT) }
                )
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startRoute,
            modifier = Modifier.padding(padding).safeDrawingPadding()
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onStartProject = { navController.navigate(Routes.IMPORT) },
                    onOpenRun = { runId -> navController.navigate(Routes.processing(runId)) },
                    onOpenStudio = { runId -> navController.navigate(Routes.editor(runId)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                )
            }
            composable(Routes.MODELS) { ModelsScreen() }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(Routes.IMPORT) {
                ImportScreen(
                    incomingUri = initialMediaUri,
                    onStarted = { runId ->
                        // A run that starts while the activity is finishing pushed an
                        // entry that never reached CREATED, and Navigation threw moving
                        // it to DESTROYED, which took the process with it. The run is
                        // already in the database and Home lists it, so skipping the
                        // push loses nothing. The import entry is the one popped, so a
                        // share launch (which starts on Import, with no Home beneath)
                        // ends up with the same stack as a normal import.
                        if (activity?.isFinishing != true) {
                            navController.navigate(Routes.processing(runId)) {
                                popUpTo(Routes.IMPORT) { inclusive = true }
                            }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.PROCESSING) { entry ->
                val runId = entry.arguments?.getString("runId").orEmpty()
                ProcessingScreen(
                    runId = runId,
                    onBack = { navController.popBackStack() },
                    onOpenStudio = { id -> navController.navigate(Routes.editor(id)) },
                    onExport = { id -> navController.navigate(Routes.export(id)) },
                    onOpenModels = { navController.navigate(Routes.MODELS) }
                )
            }
            composable(Routes.EDITOR) { entry ->
                val runId = entry.arguments?.getString("runId").orEmpty()
                EditorScreen(runId = runId, onBack = { navController.popBackStack() })
            }
            composable(Routes.EXPORT) { entry ->
                val runId = entry.arguments?.getString("runId").orEmpty()
                ExportRoute(runId = runId, onBack = { navController.popBackStack() })
            }
        }
    }
}

/**
 * The family bottom bar, as MomoStack builds it: a 72 dp surface with a hairline
 * top border, the tabs spread evenly and the primary action as a 50 dp indigo
 * circle in the middle. Momo Subtitle has two tabs, so the circle sits dead
 * centre with one tab either side.
 */
@Composable
private fun MomoBottomNavBar(
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit
) {
    Surface(
        // The Scaffold takes no window insets (the nav host does), so the bar
        // sits above the gesture area itself instead of being clipped by it.
        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            BottomNavItem(
                icon = Icons.Filled.Home,
                label = "Home",
                isSelected = selectedRoute == Routes.HOME,
                onClick = { onSelect(Routes.HOME) },
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    onClick = onAdd,
                    shape = CircleShape,
                    color = IndigoPrimary,
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "New subtitle project",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
            BottomNavItem(
                icon = Icons.Filled.List,
                label = "Models",
                isSelected = selectedRoute == Routes.MODELS,
                onClick = { onSelect(Routes.MODELS) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (isSelected) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = IndigoPrimary.copy(alpha = 0.22f),
                modifier = Modifier.padding(bottom = 2.dp)
            ) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = IndigoPrimary,
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .size(22.dp)
                )
            }
        } else {
            Icon(
                icon,
                contentDescription = label,
                tint = Slate400,
                modifier = Modifier.padding(bottom = 2.dp).size(22.dp)
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) IndigoPrimary else Slate400
        )
    }
}
