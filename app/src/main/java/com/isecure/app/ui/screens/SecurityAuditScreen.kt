package com.isecure.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.isecure.app.core.logic.VaultLogic
import com.isecure.app.core.model.VaultEntry
import com.isecure.app.state.VaultState
import com.isecure.app.ui.components.SectionCard
import com.isecure.app.ui.theme.DangerRose
import com.isecure.app.ui.theme.InfoSky
import com.isecure.app.ui.theme.SecureEmerald
import com.isecure.app.ui.theme.WarnAmber
import java.time.Duration
import java.time.Instant

@Composable
fun SecurityAuditScreen(state: VaultState) {
    val strings = state.strings
    val audit = remember(state.entries) { VaultLogic.auditVault(state.entries) }
    val byId = remember(state.entries) { state.entries.associateBy { it.id } }

    val scoreColor = when {
        audit.score >= 80 -> SecureEmerald
        audit.score >= 50 -> WarnAmber
        else -> DangerRose
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = scoreColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, scoreColor.copy(alpha = 0.35f)),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (audit.score >= 80) Icons.Outlined.Shield else Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = scoreColor,
                        modifier = Modifier.size(36.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(strings.auditTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            strings.auditScoreDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "${audit.score}%",
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace),
                        color = scoreColor,
                    )
                }
            }
        }

        item {
            AuditBucketCard(
                title = strings.weak,
                description = strings.auditWeakDesc,
                emptyMessage = strings.noWeakFound,
                accent = DangerRose,
                entries = audit.weakIds.mapNotNull { byId[it] },
                badgeText = { e -> "${VaultLogic.calculateEntropy(e.password.orEmpty())} bits" },
                onClickEntry = { state.navigateToEntry(it.id) },
            )
        }

        item {
            AuditBucketCard(
                title = strings.reused,
                description = strings.auditReuseDesc,
                emptyMessage = strings.noReusedFound,
                accent = WarnAmber,
                entries = audit.reusedIds.mapNotNull { byId[it] },
                badgeText = { strings.reused },
                onClickEntry = { state.navigateToEntry(it.id) },
            )
        }

        item {
            val now = Instant.now()
            AuditBucketCard(
                title = strings.old,
                description = strings.auditOldDesc,
                emptyMessage = strings.noOldFound,
                accent = InfoSky,
                entries = audit.oldIds.mapNotNull { byId[it] },
                badgeText = { e ->
                    val mod = VaultLogic.parseInstantOrNull(e.modifiedDate) ?: now
                    val days = Duration.between(mod, now).toDays().coerceAtLeast(0)
                    "$days ${strings.daysAgo}"
                },
                onClickEntry = { state.navigateToEntry(it.id) },
            )
        }
    }
}

@Composable
private fun AuditBucketCard(
    title: String,
    description: String,
    emptyMessage: String,
    accent: Color,
    entries: List<VaultEntry>,
    badgeText: (VaultEntry) -> String,
    onClickEntry: (VaultEntry) -> Unit,
) {
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = accent,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = accent.copy(alpha = 0.14f),
            ) {
                Text(
                    entries.size.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        if (entries.isEmpty()) {
            Text(
                emptyMessage,
                style = MaterialTheme.typography.bodySmall,
                color = SecureEmerald,
            )
        } else {
            entries.forEachIndexed { idx, entry ->
                if (idx > 0) Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onClickEntry(entry) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall)
                            if (entry.username.isNotEmpty()) {
                                Text(
                                    entry.username,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                badgeText(entry),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = accent,
                            )
                        }
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
