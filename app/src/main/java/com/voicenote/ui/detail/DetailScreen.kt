package com.voicenote.ui.detail

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.voicenote.data.model.Memo
import com.voicenote.data.model.TodoItem
import com.voicenote.ui.util.dueTime
import com.voicenote.ui.util.relativeTime

/** 원문(편집)/요약/TODO 체크리스트/카테고리/키워드/핀/삭제 (스펙 §8.3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(nav: NavController, vm: DetailViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var editingDueAtIdx by remember { mutableStateOf<Int?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // 편집 중 시스템 백 → 편집 취소(메모는 그대로)
    BackHandler(enabled = state.isEditing) { vm.cancelEditing() }

    // 삭제 완료 시 자동 popBackStack
    LaunchedEffect(state.deleted) {
        if (state.deleted) nav.popBackStack()
    }

    // VM 1회성 이벤트(저장 실패 등) → 스낵바
    LaunchedEffect(Unit) {
        vm.events.collect { ev ->
            when (ev) {
                is DetailEvent.SaveFailed -> snackbarHostState.showSnackbar(
                    message = "저장에 실패했어요" + (ev.message?.let { " ($it)" } ?: ""),
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isEditing) "메모 편집" else "메모") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (state.isEditing) vm.cancelEditing() else nav.popBackStack()
                    }) {
                        Icon(
                            imageVector = if (state.isEditing) Icons.Filled.Close
                                          else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (state.isEditing) "편집 취소" else "뒤로",
                        )
                    }
                },
                actions = {
                    if (state.isEditing) {
                        IconButton(onClick = { vm.saveEdit() }, enabled = !state.isSaving) {
                            Icon(Icons.Filled.Check, contentDescription = "저장")
                        }
                    } else {
                        val pinned = state.memo?.pinned == true
                        val haptic = LocalHapticFeedback.current
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                vm.togglePin()
                            },
                            enabled = state.memo != null,
                        ) {
                            // material-icons-core에 StarBorder가 없어 Star만 사용, 상태는 tint/alpha로 표현.
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = if (pinned) "핀 해제" else "핀",
                                tint = if (pinned) MaterialTheme.colorScheme.primary
                                       else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            )
                        }
                        IconButton(onClick = { vm.startEditing() }, enabled = state.memo != null) {
                            Icon(Icons.Filled.Edit, contentDescription = "편집")
                        }
                        IconButton(onClick = { showMenu = true }, enabled = state.memo != null) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "더보기")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("삭제", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = { showMenu = false; showDeleteConfirm = true },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        when (val m = state.memo) {
            null -> Loading(padding)
            else -> if (state.isEditing) EditBody(state, padding, vm::updateDraft)
                    else MemoBody(
                        memo = m,
                        padding = padding,
                        onTodoToggle = vm::toggleTodo,
                        onEditTodoDue = { idx -> editingDueAtIdx = idx },
                    )
        }
    }

    val idx = editingDueAtIdx
    val memo = state.memo
    if (idx != null && memo != null) {
        val current = memo.todos.getOrNull(idx)?.dueAt
        TodoDueDialog(
            initialDueAt = current,
            onConfirm = { ms ->
                vm.updateTodoDueAt(idx, ms)
                editingDueAtIdx = null
            },
            onClear = if (current != null) {
                { vm.updateTodoDueAt(idx, null) }
            } else null,
            onDismiss = { editingDueAtIdx = null },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("메모를 삭제할까요?") },
            text = { Text("삭제된 메모와 연결된 알림은 함께 취소됩니다.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    vm.deleteMemo()
                }) {
                    Text("삭제", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("취소") }
            },
        )
    }
}

@Composable
private fun Loading(padding: PaddingValues) {
    Column(
        modifier = Modifier.fillMaxSize().padding(padding),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("불러오는 중…", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EditBody(
    state: DetailUiState,
    padding: PaddingValues,
    onChange: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "본문을 자유롭게 편집한 뒤 ✓ 를 누르세요. 저장 시 요약/키워드/TODO가 다시 계산됩니다.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = state.editDraft,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp),
            label = { Text("메모") },
            keyboardOptions = KeyboardOptions.Default,
        )
    }
}

@Composable
private fun MemoBody(
    memo: Memo,
    padding: PaddingValues,
    onTodoToggle: (Int) -> Unit,
    onEditTodoDue: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DateHeader(memo)
        if (memo.needsReview) ReviewWarning()
        memo.summary?.let { SummaryCard(it) }
        OriginalCard(memo.originalText)
        if (memo.category != null || memo.keywords.isNotEmpty()) {
            ChipsSection(memo.category, memo.keywords)
        }
        if (memo.todos.isNotEmpty()) {
            TodosSection(memo.todos, onTodoToggle, onEditTodoDue)
        }
        Spacer(modifier = Modifier.height(24.dp))
        HorizontalDivider()
    }
}

@Composable
private fun DateHeader(memo: Memo) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = formatDate(memo.createdAt),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        if (memo.updatedAt > memo.createdAt + 1_000L) {
            Text(
                text = "수정 · ${formatDate(memo.updatedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReviewWarning() {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Text(
            text = "⚠ 인식 신뢰도가 낮습니다. 원문 확인을 권장합니다.",
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SummaryCard(summary: String) {
    SectionCard(title = "요약") {
        Text(summary, style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun OriginalCard(text: String) {
    SectionCard(title = "메모") {
        Text(text, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipsSection(category: String?, keywords: List<String>) {
    SectionCard(title = "분류 / 키워드") {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            category?.let {
                AssistChip(
                    onClick = {},
                    label = { Text(it, fontWeight = FontWeight.SemiBold) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        labelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
            keywords.forEach { kw ->
                AssistChip(
                    onClick = {},
                    label = { Text(kw) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            }
        }
    }
}

@Composable
private fun TodosSection(
    todos: List<TodoItem>,
    onToggle: (Int) -> Unit,
    onEditDue: (Int) -> Unit,
) {
    SectionCard(title = "할 일 (${todos.count { !it.done }} / ${todos.size})") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            todos.forEachIndexed { idx, t ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                TodoRow(t, onToggle = { onToggle(idx) }, onEditDue = { onEditDue(idx) })
            }
        }
    }
}

@Composable
private fun TodoRow(
    t: TodoItem,
    onToggle: () -> Unit,
    onEditDue: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    // 상태 전환 시 색 부드럽게 — strikethrough/색 동시 변화로 즉각 피드백
    val textColor by animateColorAsState(
        targetValue = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant
                      else MaterialTheme.colorScheme.onSurface,
        label = "todo-text-color",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Checkbox(
            checked = t.done,
            onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggle()
            },
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                uncheckedColor = MaterialTheme.colorScheme.outline,
            ),
        )
        Column(
            modifier = Modifier.padding(start = 8.dp).weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = t.text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDecoration = if (t.done) TextDecoration.LineThrough else TextDecoration.None,
                ),
                color = textColor,
            )
            t.dueAt?.let { due ->
                Text(
                    text = "⏰ ${dueTime(due)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        IconButton(onClick = onEditDue) {
            Icon(
                imageVector = Icons.Filled.DateRange,
                contentDescription = if (t.dueAt != null) "마감 편집" else "마감 설정",
                tint = if (t.dueAt != null) MaterialTheme.colorScheme.primary
                       else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

private fun formatDate(epochMs: Long): String = relativeTime(epochMs)
