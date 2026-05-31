package com.voicenote.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.voicenote.data.model.Memo
import com.voicenote.data.model.TodoItem

/** 원문(편집)/요약/TODO 체크리스트(+마감·알림)/카테고리/키워드 (스펙 §8.3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(nav: NavController, vm: DetailViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("메모") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
            )
        },
    ) { padding ->
        when (val m = state.memo) {
            null -> Loading(padding)
            else -> MemoBody(m, padding)
        }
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
private fun MemoBody(memo: Memo, padding: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 요약 (있으면)
        memo.summary?.let {
            Section(title = "요약") {
                Text(it, style = MaterialTheme.typography.bodyLarge)
            }
        }
        // 원문
        Section(title = "원문") {
            Text(memo.originalText, style = MaterialTheme.typography.bodyMedium)
        }
        // 카테고리 / 키워드
        if (memo.category != null || memo.keywords.isNotEmpty()) {
            Section(title = "분류 / 키워드") {
                ChipRow(memo.category, memo.keywords)
            }
        }
        // TODOs
        if (memo.todos.isNotEmpty()) {
            Section(title = "할 일") {
                TodoList(memo.todos)
            }
        }
        HorizontalDivider()
        if (memo.needsReview) {
            Text(
                text = "⚠ 인식 신뢰도가 낮습니다. 원문 확인을 권장합니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(category: String?, keywords: List<String>) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        category?.let { AssistChip(onClick = {}, label = { Text(it) }) }
        keywords.forEach { kw -> AssistChip(onClick = {}, label = { Text(kw) }) }
    }
}

@Composable
private fun TodoList(todos: List<TodoItem>) {
    // LazyColumn 안 LazyColumn 회피: 상세 화면 자체가 스크롤 가능하므로 그냥 forEach.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        todos.forEach { t -> TodoRow(t) }
    }
}

@Composable
private fun TodoRow(t: TodoItem) {
    androidx.compose.foundation.layout.Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = t.done, onCheckedChange = null /* M2 편집 단계에서 활성화 */)
        Text(text = t.text, modifier = Modifier.padding(start = 8.dp))
    }
}
