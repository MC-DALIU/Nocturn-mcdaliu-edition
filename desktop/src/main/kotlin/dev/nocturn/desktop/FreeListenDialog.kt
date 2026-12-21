package dev.nocturn.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.FreeListenRights
import kotlinx.coroutines.delay

@Composable
internal fun FreeListenDialog(
    visible: Boolean,
    rights: FreeListenRights?,
    isLoading: Boolean,
    autoClaim: Boolean,
    onAutoClaimChange: (Boolean) -> Unit,
    onClaim: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    var remaining by remember(rights?.remainingMs) { mutableLongStateOf(rights?.remainingMs ?: 0L) }
    LaunchedEffect(rights?.remainingMs) {
        remaining = rights?.remainingMs ?: 0L
        while (remaining > 0) {
            delay(1000)
            remaining = (remaining - 1000).coerceAtLeast(0L)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Headphones, null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Text(
                text = rights?.title?.takeIf { it.isNotBlank() } ?: "免费听",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (remaining > 0) "剩余可用时长" else "免费听",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (remaining > 0) formatDuration(remaining) else "暂未领取",
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (remaining > 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                rights?.vipInfoContent?.takeIf { it.isNotBlank() }?.let { info ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = info,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                if (rights?.upperLimit == true) {
                    Spacer(Modifier.height(6.dp))
                    Text("今日领取已达上限", color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall)
                } else if (rights?.coverToday == true) {
                    Spacer(Modifier.height(6.dp))
                    Text("今日已领取", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start,
                ) {
                    Checkbox(checked = autoClaim, onCheckedChange = onAutoClaimChange)
                    Column(Modifier.weight(1f)) {
                        Text("自动领取", style = MaterialTheme.typography.titleSmall)
                        Text("不足 15 分钟或启动时自动领取",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onClaim,
                enabled = !isLoading && rights?.upperLimit != true,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        Modifier.size(16.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(rights?.actionTitle?.takeIf { it.isNotBlank() } ?: "领取 30 分钟")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
