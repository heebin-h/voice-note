package com.voicenote.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.voicenote.data.model.Memo
import com.voicenote.ui.navigation.Routes
import com.voicenote.ui.util.relativeTime
import java.util.Calendar

/** 최근 메모 리스트 + 녹음 FAB + 검색/필터/정렬 + 빈 상태 (스펙 §8.1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: NavController, vm: HomeViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // 1회성 이벤트 수신 — 화면 재진입 시 같은 스낵바가 다시 뜨지 않음.
    LaunchedEffect(Unit) {
        vm.events.collect { ev ->
            when (ev) {
                is HomeEvent.Deleted -> {
                    val result = snackbarHostState.showSnackbar(
                        message = "메모를 삭제했어요",
                        actionLabel = "되돌리기",
                        duration = SnackbarDuration.Long,
                        withDismissAction = true,
                    )
                    if (result == SnackbarResult.ActionPerformed) vm.undoDelete(ev.memo)
                }
                is HomeEvent.DeleteFailed -> snackbarHostState.showSnackbar(
                    message = "삭제에 실패했어요" + (ev.message?.let { " ($it)" } ?: ""),
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "VoiceNote",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                },
                actions = {
                    IconButton(onClick = { vm.toggleSort() }) {
                        Icon(
                            imageVector = if (state.sortDesc) Icons.Filled.KeyboardArrowDown
                                          else Icons.Filled.KeyboardArrowUp,
                            contentDescription = if (state.sortDesc) "최신순" else "오래된순",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "설정",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        floatingActionButton = {
            val haptic = LocalHapticFeedback.current
            val onFab = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                nav.navigate(Routes.RECORDER)
            }
            if (state.memos.isEmpty() && !state.isLoading) {
                // 첫 진입 사용자를 위해 라벨 포함 FAB — 명확한 CTA
                ExtendedFloatingActionButton(
                    onClick = onFab,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("녹음 시작") },
                )
            } else {
                FloatingActionButton(
                    onClick = onFab,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "녹음 시작")
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // 검색바 — 비어 있으면 placeholder만 보임, 입력하면 X 표시
            SearchBar(
                query = state.query,
                onQueryChange = vm::setQuery,
                onClear = { vm.setQuery("") },
            )

            // 카테고리 필터 칩 (카테고리가 1개 이상일 때만)
            if (state.availableCategories.isNotEmpty()) {
                CategoryChipsRow(
                    categories = state.availableCategories,
                    selected = state.filterCategory,
                    onSelect = vm::setCategoryFilter,
                )
            }

            when {
                state.isLoading -> CenterMessage("불러오는 중…")
                state.memos.isEmpty() && state.query.isBlank() && state.filterCategory == null ->
                    EmptyState()
                state.memos.isEmpty() ->
                    CenterMessage("조건에 맞는 메모가 없어요")
                else -> SectionedMemoList(
                    memos = state.memos,
                    sortDesc = state.sortDesc,
                    onClick = { memo -> nav.navigate(Routes.detail(memo.id)) },
                    onDelete = vm::delete,
                )
            }
        }
    }
}

// ─── 헤더 영역 ───────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Filled.Clear, contentDescription = "검색어 지우기")
                }
            }
        },
        placeholder = { Text("본문/요약/키워드/카테고리 검색") },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryChipsRow(
    categories: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("전체") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
        items(categories, key = { it }) { cat ->
            FilterChip(
                selected = selected == cat,
                onClick = { onSelect(if (selected == cat) null else cat) },
                label = { Text(cat) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

// ─── 빈 상태 / 안내 ──────────────────────────────────────────────────────

@Composable
private fun CenterMessage(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(64.dp),
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "메모가 없습니다",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "오른쪽 아래 + 버튼을 눌러\n첫 녹음을 시작하세요",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ─── 리스트 + 섹션 헤더 ──────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionedMemoList(
    memos: List<Memo>,
    sortDesc: Boolean,
    onClick: (Memo) -> Unit,
    onDelete: (Memo) -> Unit,
) {
    // 섹션을 순서대로 미리 만들고, 비어 있는 섹션은 스킵.
    // 핀 메모는 별도 섹션("고정")으로 묶어 최상단 노출.
    val sections = buildSections(memos)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sections.forEach { (label, list) ->
            if (list.isEmpty()) return@forEach
            item(key = "h-$label") { SectionHeader(label, list.size) }
            itemsIndexed(list, key = { _, m -> m.id }) { _, memo ->
                SwipeableMemoCard(memo, onClick, onDelete)
            }
        }
    }
}

@Composable
private fun SectionHeader(label: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "· $count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class Section(val label: String, val memos: List<Memo>)

private fun buildSections(memos: List<Memo>): List<Section> {
    val cal = Calendar.getInstance()
    val now = cal.timeInMillis
    cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
    val todayStart = cal.timeInMillis
    val yesterdayStart = todayStart - 24 * 60 * 60 * 1000L
    // 주 시작(일요일 또는 월요일은 로케일 따름). 간단히 7일 전으로 처리.
    val weekStart = todayStart - 6 * 24 * 60 * 60 * 1000L

    val pinned = memos.filter { it.pinned }
    val rest = memos.filterNot { it.pinned }

    val today = rest.filter { it.createdAt >= todayStart && it.createdAt <= now }
    val yesterday = rest.filter { it.createdAt in yesterdayStart until todayStart }
    val thisWeek = rest.filter { it.createdAt in weekStart until yesterdayStart }
    val earlier = rest.filter { it.createdAt < weekStart }

    return listOf(
        Section("고정", pinned),
        Section("오늘", today),
        Section("어제", yesterday),
        Section("이번 주", thisWeek),
        Section("이전", earlier),
    )
}

// ─── 스와이프 카드 / 메모 카드 ───────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableMemoCard(
    memo: Memo,
    onClick: (Memo) -> Unit,
    onDelete: (Memo) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onDelete(memo); true
            } else false
        },
        positionalThreshold = { distance -> distance * 0.4f },
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = { DeleteBackground() },
    ) {
        MemoCard(memo, onClick)
    }
}

@Composable
private fun DeleteBackground() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.error)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Filled.Delete, contentDescription = "삭제",
                tint = MaterialTheme.colorScheme.onError)
            Text("삭제", color = MaterialTheme.colorScheme.onError,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}

@Composable
private fun MemoCard(memo: Memo, onClick: (Memo) -> Unit) {
    // 핀 메모는 살짝 다른 배경 + 좌측 컬러 스트라이프로 한눈에 구분.
    val container = if (memo.pinned) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.surface
    ElevatedCard(
        modifier = Modifier.fillMaxWidth().clickable { onClick(memo) },
        colors = CardDefaults.elevatedCardColors(
            containerColor = container,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.elevatedCardElevation(
            defaultElevation = if (memo.pinned) 2.dp else 1.dp,
        ),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            if (memo.pinned) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Column(
                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (memo.pinned) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "고정됨",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = formatDate(memo.createdAt),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (memo.needsReview) SmallBadge("재확인", MaterialTheme.colorScheme.error)
                }
            Text(
                text = memo.summary ?: memo.originalText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (memo.summary != null) {
                Text(
                    text = memo.originalText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (memo.category != null || memo.todos.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    memo.category?.let { cat ->
                        AssistChip(
                            onClick = {},
                            label = { Text(cat) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                    if (memo.todos.isNotEmpty()) {
                        val undone = memo.todos.count { !it.done }
                        AssistChip(
                            onClick = {},
                            label = { Text("할 일 $undone / ${memo.todos.size}") },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun SmallBadge(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = color,
    )
}

private fun formatDate(epochMs: Long): String = relativeTime(epochMs)
