package com.voicenote

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voicenote.ui.navigation.VoiceNoteNavHost
import com.voicenote.ui.theme.VoiceNoteTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 진입 Activity. 딥링크(voicenote://memo/{id})로 호출되면 시작 화면을 Detail로 우회.
 *
 * 딥링크 흐름:
 *   onCreate / onNewIntent → extractMemoId(intent) → deeplinkFlow.value 갱신
 *   Compose는 collectAsStateWithLifecycle로 구독 → NavHost LaunchedEffect → navigate
 *   NavHost가 onDeeplinkConsumed 호출 → deeplinkFlow.value = null
 *
 * StateFlow 1개로 모든 입력/소비 흐름을 단방향화 — 이전 property-setter 체인 방식보다
 * race condition 가능성 낮음.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val deeplinkFlow = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 콜드스타트에서만 1회 처리. 회전/프로세스 재생성(savedInstanceState != null) 시
        // 같은 VIEW 인텐트를 다시 읽어 Detail로 재이동하는 것을 방지(NavController 상태는 자체 복원).
        if (savedInstanceState == null) {
            deeplinkFlow.value = extractMemoId(intent)
        }

        setContent {
            VoiceNoteTheme {
                val flow = remember { deeplinkFlow }
                val memoId by flow.collectAsStateWithLifecycle()
                VoiceNoteNavHost(
                    deeplinkMemoId = memoId,
                    onDeeplinkConsumed = { deeplinkFlow.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractMemoId(intent)?.let { deeplinkFlow.value = it }
    }

    private fun extractMemoId(intent: Intent?): Long? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        if (uri.scheme != "voicenote" || uri.host != "memo") return null
        return uri.lastPathSegment?.toLongOrNull()
    }
}
