package com.voicenote.ui.recorder

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.voicenote.domain.stt.SttState

/** 실시간 텍스트 + 마이크 펄스 + 일시정지/취소 + 미리보기 Save/Edit/Discard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecorderScreen(nav: NavController, vm: RecorderViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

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

    // 저장 완료(미리보기 → Save) 시 자동 popBackStack
    LaunchedEffect(state.saved) {
        if (state.saved) nav.popBackStack()
    }

    // 1회성 이벤트(저장 실패) → 스낵바
    LaunchedEffect(Unit) {
        vm.events.collect { ev ->
            when (ev) {
                is RecorderEvent.SaveFailed -> snackbarHostState.showSnackbar(
                    message = "저장에 실패했어요" + (ev.message?.let { " ($it)" } ?: ""),
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.previewing) "미리보기" else "녹음") },
                navigationIcon = {
                    IconButton(onClick = {
                        // 미리보기 단계에서 닫기 = Discard. 녹음 중 닫기 = cancel + 뒤로.
                        if (state.previewing) vm.discard()
                        else vm.cancel()
                        nav.popBackStack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "닫기")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (state.previewing) {
            PreviewBody(
                padding = padding,
                state = state,
                onChangeText = vm::updateEditable,
                onSave = vm::save,
                onDiscard = {
                    vm.discard()
                    nav.popBackStack()
                },
            )
        } else {
            RecordingBody(
                padding = padding,
                state = state,
                hasPermission = hasPermission,
                onRequestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onStart = vm::start,
                onPause = vm::pause,
                onResume = vm::resume,
                onStop = vm::stop,
                onCancel = {
                    vm.cancel()
                    nav.popBackStack()
                },
            )
        }
    }
}

// ─── 녹음 중/대기 화면 ───────────────────────────────────────────────────

@Composable
private fun RecordingBody(
    padding: PaddingValues,
    state: RecorderUiState,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit,
) {
    val listening = state.sttState is SttState.Listening || state.sttState is SttState.Partial
    val paused = state.sttState is SttState.Paused
    val active = listening || paused

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        val haptic = LocalHapticFeedback.current
        MicVisualizer(
            rms = state.rms,
            listening = listening,
            paused = paused,
            enabled = hasPermission,
            onTap = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                if (!hasPermission) onRequestPermission()
                else if (paused) onResume()
                else if (listening) onPause()
                else onStart()
            },
        )

        StatusBlock(state = state, hasPermission = hasPermission, paused = paused)

        // 컨트롤 행: 활성 중일 때 정지(저장 진행)/취소 버튼 노출
        if (active) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null)
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("취소")
                }
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null)
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("완료")
                }
            }
        }

        if (state.partialText.isNotBlank()) {
            TranscriptCard(state.partialText)
        }
        state.error?.let { err ->
            Text(err, color = MaterialTheme.colorScheme.error,
                 style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// ─── 미리보기/편집 화면 ──────────────────────────────────────────────────

@Composable
private fun PreviewBody(
    padding: PaddingValues,
    state: RecorderUiState,
    onChangeText: (String) -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "녹음을 마쳤어요. 본문을 확인하고 저장하거나, 다듬은 뒤 저장하세요.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = state.editableText,
            onValueChange = onChangeText,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp),
            label = { Text("메모 본문") },
            enabled = !state.isSaving,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onDiscard,
                modifier = Modifier.weight(1f),
                enabled = !state.isSaving,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Icon(Icons.Filled.Close, contentDescription = null)
                Spacer(modifier = Modifier.size(6.dp))
                Text("버리기")
            }
            Button(
                onClick = onSave,
                modifier = Modifier.weight(1f),
                enabled = !state.isSaving,
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("저장 중…")
                } else {
                    Icon(Icons.Filled.Check, contentDescription = null)
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("저장")
                }
            }
        }
    }
}

// ─── 비주얼/상태 UI ──────────────────────────────────────────────────────

@Composable
private fun MicVisualizer(
    rms: Float,
    listening: Boolean,
    paused: Boolean,
    enabled: Boolean,
    onTap: () -> Unit,
) {
    // RMS 기반 즉각 펄스 (가장 안쪽 코어 살짝 부풀기)
    val normalized = ((rms + 2f) / 12f).coerceIn(0f, 1f)
    val coreTargetScale = if (listening) 1f + 0.06f * normalized else 1f
    val coreScale by animateFloatAsState(
        targetValue = coreTargetScale,
        label = "mic-core-pulse",
    )

    val coreColor = if (enabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline

    Box(contentAlignment = Alignment.Center) {
        // 3개의 동심 펄스 링 (Listening 일 때만 활성)
        if (listening) {
            PulseRing(baseSize = 150.dp, phase = 0f, color = MaterialTheme.colorScheme.primaryContainer)
            PulseRing(baseSize = 150.dp, phase = 0.33f, color = MaterialTheme.colorScheme.primaryContainer)
            PulseRing(baseSize = 150.dp, phase = 0.66f, color = MaterialTheme.colorScheme.primaryContainer)
        } else if (paused) {
            // Paused: 외곽 1링 + 느린 호흡 (살아있다는 신호만)
            BreathingRing(
                baseSize = 200.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
            )
        }
        // 정지 상태 외곽 정적 링 (탭 영역 안내)
        if (!listening && !paused) {
            Box(
                modifier = Modifier
                    .size(180.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
            )
        }
        // 코어
        Box(
            modifier = Modifier
                .size(132.dp)
                .scale(coreScale)
                .clip(CircleShape)
                .background(coreColor)
                .clickable(onClick = onTap),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = when {
                    listening -> Icons.Filled.Edit          // ✎: 지금 받아쓰는 중
                    paused -> Icons.Filled.PlayArrow
                    else -> Icons.Filled.PlayArrow
                },
                contentDescription = when {
                    listening -> "일시정지"
                    paused -> "이어서 듣기"
                    else -> "녹음 시작"
                },
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(56.dp),
            )
        }
    }
}

/** 무한 반복 펄스 링: scale 1.0 → 1.4 + alpha 0.6 → 0. [phase]로 동심 링들의 시작 위상을 어긋나게. */
@Composable
private fun PulseRing(baseSize: androidx.compose.ui.unit.Dp, phase: Float, color: androidx.compose.ui.graphics.Color) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val progress by transition.animateFloat(
        initialValue = phase,
        targetValue = phase + 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse-progress",
    )
    val t = progress % 1f
    val scale = 1f + 0.4f * t
    val alpha = (0.6f * (1f - t)).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .size(baseSize)
            .scale(scale)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}

/** Paused 상태용 — 매우 느린 호흡. */
@Composable
private fun BreathingRing(baseSize: androidx.compose.ui.unit.Dp, color: androidx.compose.ui.graphics.Color) {
    val transition = rememberInfiniteTransition(label = "breathing")
    val scale by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathing-scale",
    )
    Box(
        modifier = Modifier
            .size(baseSize)
            .scale(scale)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun StatusBlock(state: RecorderUiState, hasPermission: Boolean, paused: Boolean) {
    val label = when {
        !hasPermission -> "마이크 권한이 필요합니다"
        paused -> "일시정지됨 — 탭하여 이어서"
        state.sttState is SttState.Idle -> "탭하여 녹음 시작"
        state.sttState is SttState.Listening -> "듣고 있어요…"
        state.sttState is SttState.Partial -> "받아쓰는 중…"
        state.sttState is SttState.Done -> "정리 중…"
        state.sttState is SttState.Error -> "오류"
        else -> ""
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (state.elapsedSec > 0L) {
            Text(
                text = formatElapsed(state.elapsedSec),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun TranscriptCard(text: String) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp, max = 280.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun formatElapsed(sec: Long): String {
    val m = sec / 60
    val s = sec % 60
    return "%d:%02d".format(m, s)
}
