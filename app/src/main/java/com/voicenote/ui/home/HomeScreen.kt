package com.voicenote.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.voicenote.data.model.Memo
import com.voicenote.ui.navigation.Routes
import java.text.DateFormat
import java.util.Date

/** 최근 메모 리스트 + 녹음 FAB + 필터/검색 (스펙 §8.1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: NavController, vm: HomeViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text("VoiceNote") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { nav.navigate(Routes.RECORDER) }) {
                Icon(Icons.Filled.Add, contentDescription = "녹음 시작")
            }
        },
    ) { padding ->
        when {
            state.isLoading -> CenterMessage(padding, "불러오는 중…")
            state.memos.isEmpty() -> CenterMessage(
                padding,
                "아직 메모가 없습니다.\n오른쪽 아래 + 버튼을 눌러 녹음을 시작하세요.",
            )
            else -> MemoList(state.memos, padding) { memo ->
                nav.navigate(Routes.detail(memo.id))
            }
        }
    }
}

@Composable
private fun CenterMessage(padding: PaddingValues, text: String) {
    Box(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MemoList(memos: List<Memo>, padding: PaddingValues, onClick: (Memo) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(memos, key = { it.id }) { memo -> MemoCard(memo, onClick) }
    }
}

@Composable
private fun MemoCard(memo: Memo, onClick: (Memo) -> Unit) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth().clickable { onClick(memo) },
        colors = CardDefaults.elevatedCardColors(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = memo.summary ?: memo.originalText,
                style = MaterialTheme.typography.titleMedium,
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
            MetaRow(memo)
        }
    }
}

@Composable
private fun MetaRow(memo: Memo) {
    androidx.compose.foundation.layout.Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = formatDate(memo.createdAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        memo.category?.let { cat ->
            AssistChip(
                onClick = {},
                label = { Text(cat) },
                colors = AssistChipDefaults.assistChipColors(),
            )
        }
        if (memo.todos.isNotEmpty()) {
            AssistChip(onClick = {}, label = { Text("TODO ${memo.todos.size}") })
        }
        if (memo.needsReview) {
            AssistChip(onClick = {}, label = { Text("재확인") })
        }
    }
}

private val DATE_FMT: DateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
private fun formatDate(epochMs: Long): String = DATE_FMT.format(Date(epochMs))
