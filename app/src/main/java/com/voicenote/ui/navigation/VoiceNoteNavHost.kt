package com.voicenote.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.voicenote.ui.detail.DetailScreen
import com.voicenote.ui.home.HomeScreen
import com.voicenote.ui.recorder.RecorderScreen

/**
 * 스펙 §17-C 라우팅.
 * Detail은 path arg `memoId: Long`. NavHost가 자동으로 SavedStateHandle에 주입한다.
 */
@Composable
fun VoiceNoteNavHost() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScreen(nav) }
        composable(Routes.RECORDER) { RecorderScreen(nav) }
        composable(
            route = Routes.DETAIL,
            arguments = listOf(navArgument("memoId") { type = NavType.LongType }),
        ) {
            DetailScreen(nav)
        }
    }
}
