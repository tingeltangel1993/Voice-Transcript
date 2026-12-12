package app.voicetranscriber.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.voicetranscriber.MainEvent
import app.voicetranscriber.ui.compare.CompareScreen
import app.voicetranscriber.ui.dictionary.DictionaryScreen
import app.voicetranscriber.ui.history.HistoryDetailScreen
import app.voicetranscriber.ui.history.HistoryScreen
import app.voicetranscriber.ui.home.HomeScreen
import app.voicetranscriber.ui.models.ModelsScreen
import app.voicetranscriber.ui.record.RecordScreen
import app.voicetranscriber.ui.settings.SettingsScreen
import app.voicetranscriber.ui.transcribe.TranscribeScreen
import kotlinx.coroutines.flow.Flow

object Routes {
    const val HOME = "home"
    const val TRANSCRIBE = "transcribe/{jobId}"
    const val HISTORY = "history"
    const val HISTORY_DETAIL = "history/{id}"
    const val MODELS = "models"
    const val COMPARE = "compare?jobId={jobId}&historyId={historyId}"
    const val RECORD = "record"
    const val SETTINGS = "settings"
    const val DICTIONARY = "dictionary"

    fun transcribe(jobId: String) = "transcribe/$jobId"
    fun historyDetail(id: Long) = "history/$id"
    fun compare(jobId: String? = null, historyId: Long? = null) =
        "compare?jobId=${jobId.orEmpty()}&historyId=${historyId ?: -1}"
}

@Composable
fun AppNavHost(events: Flow<MainEvent>) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        events.collect { e ->
            when (e) {
                is MainEvent.OpenJob -> {
                    nav.navigate(Routes.transcribe(e.jobId)) { launchSingleTop = true }
                    if (e.more > 0) snackbar.showSnackbar("${e.more} weitere Datei(en) in der Warteschlange")
                }
                is MainEvent.OpenModels -> {
                    nav.navigate(Routes.MODELS) { launchSingleTop = true }
                    snackbar.showSnackbar(e.message)
                }
                is MainEvent.Message -> snackbar.showSnackbar(e.text)
            }
        }
    }

    val back: () -> Unit = { if (!nav.popBackStack()) nav.navigate(Routes.HOME) }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(bottom = padding.calculateBottomPadding())) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenJob = { nav.navigate(Routes.transcribe(it)) },
                    onOpenHistory = { nav.navigate(Routes.HISTORY) },
                    onOpenHistoryEntry = { nav.navigate(Routes.historyDetail(it)) },
                    onOpenModels = { nav.navigate(Routes.MODELS) },
                    onOpenCompare = { nav.navigate(Routes.compare()) },
                    onOpenRecord = { nav.navigate(Routes.RECORD) },
                    onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                    snackbar = snackbar,
                )
            }
            composable(Routes.TRANSCRIBE, arguments = listOf(navArgument("jobId") { type = NavType.StringType })) { entry ->
                TranscribeScreen(
                    jobId = entry.arguments?.getString("jobId").orEmpty(),
                    onBack = back,
                    onOpenJob = { nav.navigate(Routes.transcribe(it)) { popUpTo(Routes.HOME) } },
                    onCompare = { nav.navigate(Routes.compare(jobId = it)) },
                    onOpenModels = { nav.navigate(Routes.MODELS) },
                    snackbar = snackbar,
                )
            }
            composable(Routes.HISTORY) {
                HistoryScreen(onBack = back, onOpen = { nav.navigate(Routes.historyDetail(it)) })
            }
            composable(Routes.HISTORY_DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                HistoryDetailScreen(
                    id = entry.arguments?.getLong("id") ?: -1,
                    onBack = back,
                    onOpenJob = { nav.navigate(Routes.transcribe(it)) },
                    onCompare = { nav.navigate(Routes.compare(historyId = it)) },
                    snackbar = snackbar,
                )
            }
            composable(Routes.MODELS) {
                ModelsScreen(onBack = back, onOpenJob = { nav.navigate(Routes.transcribe(it)) { popUpTo(Routes.HOME) } }, snackbar = snackbar)
            }
            composable(
                Routes.COMPARE,
                arguments = listOf(
                    navArgument("jobId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("historyId") { type = NavType.LongType; defaultValue = -1L },
                ),
            ) { entry ->
                CompareScreen(
                    jobId = entry.arguments?.getString("jobId").orEmpty(),
                    historyId = entry.arguments?.getLong("historyId") ?: -1L,
                    onBack = back,
                    onOpenModels = { nav.navigate(Routes.MODELS) },
                    snackbar = snackbar,
                )
            }
            composable(Routes.RECORD) {
                RecordScreen(onBack = back, onOpenJob = { nav.navigate(Routes.transcribe(it)) { popUpTo(Routes.HOME) } },
                    onOpenModels = { nav.navigate(Routes.MODELS) }, snackbar = snackbar)
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = back,
                    onOpenDictionary = { nav.navigate(Routes.DICTIONARY) },
                    onOpenModels = { nav.navigate(Routes.MODELS) },
                    onOpenHistory = { nav.navigate(Routes.HISTORY) },
                    snackbar = snackbar,
                )
            }
            composable(Routes.DICTIONARY) { DictionaryScreen(onBack = back) }
        }
    }
}
