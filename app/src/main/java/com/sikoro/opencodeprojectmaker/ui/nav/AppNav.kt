package com.sikoro.opencodeprojectmaker.ui.nav

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sikoro.opencodeprojectmaker.ui.export.ExportScreen
import com.sikoro.opencodeprojectmaker.ui.home.HomeScreen
import com.sikoro.opencodeprojectmaker.ui.models.FreeModelsScreen
import com.sikoro.opencodeprojectmaker.ui.progress.ProgressScreen
import com.sikoro.opencodeprojectmaker.ui.workspace.WorkspaceScreen

object Routes {
    const val HOME = "home"
    const val FREE_MODELS = "free-models"
    const val WORKSPACE = "workspace/{projectId}"
    const val PROGRESS = "progress/{projectId}"
    const val EXPORT = "export/{projectId}"

    fun workspace(projectId: String) = "workspace/$projectId"
    fun progress(projectId: String) = "progress/$projectId"
    fun export(projectId: String) = "export/$projectId"
}

@Composable
fun AppNav() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenModels = { navController.navigate(Routes.FREE_MODELS) },
                onOpenProject = { navController.navigate(Routes.workspace(it)) },
                onGenerationStarted = { navController.navigate(Routes.progress(it)) }
            )
        }
        composable(Routes.FREE_MODELS) {
            FreeModelsScreen(onBack = { navController.popBackStack() })
        }
        composable(
            Routes.WORKSPACE,
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { entry ->
            WorkspaceScreen(
                projectId = entry.arguments?.getString("projectId").orEmpty(),
                onBack = { navController.popBackStack() },
                onOpenProgress = { navController.navigate(Routes.progress(it)) },
                onOpenExport = { navController.navigate(Routes.export(it)) }
            )
        }
        composable(
            Routes.PROGRESS,
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { entry ->
            ProgressScreen(
                projectId = entry.arguments?.getString("projectId").orEmpty(),
                onBack = { navController.popBackStack() },
                onOpenExport = { navController.navigate(Routes.export(it)) }
            )
        }
        composable(
            Routes.EXPORT,
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { entry ->
            ExportScreen(
                projectId = entry.arguments?.getString("projectId").orEmpty(),
                onBack = { navController.popBackStack() }
            )
        }
    }
}
