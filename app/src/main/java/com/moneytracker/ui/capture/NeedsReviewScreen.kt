package com.moneytracker.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moneytracker.data.local.NeedsReviewEntity
import com.moneytracker.ui.common.EmptyNote
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.formatDay
import com.moneytracker.ui.common.formatTime
import kotlinx.coroutines.launch

/**
 * Every financial-looking SMS no rule could read, kept verbatim. This screen is the promise that
 * a payment is never silently dropped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeedsReviewScreen(onBack: () -> Unit, onMakeRule: (sender: String, body: String) -> Unit) {
    val appContainer = container()
    val scope = rememberCoroutineScope()
    val reviews by produceState(initialValue = emptyList<NeedsReviewEntity>()) {
        appContainer.capture.openReviews.collect { value = it }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Needs review") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        if (reviews.isEmpty()) {
            EmptyNote(
                "Nothing here.\nAny bank SMS the parser cannot read will wait in this list instead of being lost.",
                Modifier.padding(padding),
            )
            return@Scaffold
        }
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            items(reviews, key = { it.id }) { review ->
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        "${review.sender} · ${formatDay(review.receivedAt)} ${formatTime(review.receivedAt)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        review.body,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Text(
                        review.reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onMakeRule(review.sender, review.body) }) {
                            Text("Make a rule")
                        }
                        TextButton(onClick = {
                            scope.launch { appContainer.capture.resolveReview(review.id, null) }
                        }) { Text("Dismiss") }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
