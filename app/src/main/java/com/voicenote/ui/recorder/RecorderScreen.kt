package com.voicenote.ui.recorder

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.voicenote.domain.stt.SttState

/** 실시간 텍스트 + STT 상태 인디케이터 + 일시정지/종료 (스펙 §8.2). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecorderScreen(nav: NavController, vm: RecorderViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        if (granted) vm.start()
    }

    // 저장 완료 후(STT Done → repo.addFromStt 완료) 자동으로 홈으로 복귀.
    // RecorderViewModel은 Done 받으면 비동기 저장만 트리거하므로, finalText 갱신을 시그널로 사용.
    LaunchedEffect(state.finalText) {
        if (state.finalText.isNotBlank()) {
            // 저장 코루틴이 충분히 진행되도록 작은 지연 후 pop
            kotlinx.coroutines.delay(300)
            nav.popBackStack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("녹음") },
                navigationIcon = {
                    IconButton(onClick = {
                        vm.stop()
                        nav.popBackStack()
                    }) {
                        Icon(Icons.Filled.Close, contentDescription = "닫기")
                    }
                },
            )
        },
    ) { padding ->
        Body(
            padding = padding,
            state = state,
            hasPermission = hasPermission,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onStart = vm::start,
            onStop = vm::stop,
        )
    }
}

@Composable
private fun Body(
    padding: PaddingValues,
    state: RecorderUiState,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StatusText(state)
        ControlButton(
            state = state,
            hasPermission = hasPermission,
            onRequestPermission = onRequestPermission,
            onStart = onStart,
            onStop = onStop,
        )
        if (state.partialText.isNotBlank()) {
            Text(
                text = state.partialText,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        state.error?.let { err ->
            Text(text = err, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun StatusText(state: RecorderUiState) {
    val label = when (state.sttState) {
        is SttState.Idle -> "대기 중"
        is SttState.Listening -> "듣고 있어요…"
        is SttState.Partial -> "받아쓰는 중…"
        is SttState.Done -> "저장 중…"
        is SttState.Error -> "오류 발생"
    }
    Text(text = label, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun ControlButton(
    state: RecorderUiState,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val recording = state.sttState is SttState.Listening || state.sttState is SttState.Partial
    when {
        !hasPermission -> Button(onClick = onRequestPermission) { Text("마이크 권한 허용") }
        recording -> Button(onClick = onStop) {
            Icon(Icons.Filled.Close, contentDescription = null)
            Text(text = "정지", modifier = Modifier.padding(start = 8.dp))
        }
        else -> Button(onClick = onStart) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Text(text = "녹음 시작", modifier = Modifier.padding(start = 8.dp))
        }
    }
}
