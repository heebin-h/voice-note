package com.voicenote.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.voicenote.ui.detail.DetailScreen
import com.voicenote.ui.home.HomeScreen
import com.voicenote.ui.recorder.RecorderScreen
import com.voicenote.ui.settings.SettingsScreen

/**
 * 스펙 §17-C 라우팅.
 * Detail은 path arg `memoId: Long`. NavHost가 자동으로 SavedStateHandle에 주입한다.
 *
 * [deeplinkMemoId]가 주어지면 시작 화면을 home으로 두되, 즉시 detail로 navigate
 * → 백스택에 home이 남아 뒤로 가기 시 홈으로 복귀.
 * [onDeeplinkConsumed]는 처리 완료 후 호출되어 동일 id로 재처리되지 않도록 함.
 */
@Composable
fun VoiceNoteNavHost(
    deeplinkMemoId: Long? = null,
    onDeeplinkConsumed: () -> Unit = {},
    openRecorder: Boolean = false,
    onRecorderOpened: () -> Unit = {},
) {
    val nav = rememberNavController()

    LaunchedEffect(deeplinkMemoId) {
        val id = deeplinkMemoId ?: return@LaunchedEffect
        nav.navigate(Routes.detail(id))
        onDeeplinkConsumed()
    }

    LaunchedEffect(openRecorder) {
        if (!openRecorder) return@LaunchedEffect
        nav.navigate(Routes.RECORDER)
        onRecorderOpened()
    }

    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScreen(nav) }
        composable(Routes.RECORDER) { RecorderScreen(nav) }
        composable(Routes.SETTINGS) { SettingsScreen(nav) }
        composable(
            route = Routes.DETAIL,
            arguments = listOf(navArgument("memoId") { type = NavType.LongType }),
        ) {
            DetailScreen(nav)
        }
    }
}
