package com.isecure.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.isecure.app.core.logic.PasswordGenerator
import com.isecure.app.core.logic.VaultLogic
import com.isecure.app.core.model.CustomField
import com.isecure.app.core.model.DEFAULT_CATEGORIES
import com.isecure.app.core.model.EntryType
import com.isecure.app.core.model.VaultEntry
import com.isecure.app.state.VaultState
import com.isecure.app.ui.components.ConfirmActionDialog
import com.isecure.app.ui.components.StatusBanner
import com.isecure.app.ui.components.strengthColor
import com.isecure.app.ui.theme.BrandBlue
import com.isecure.app.ui.theme.BrandIndigo
import com.isecure.app.ui.theme.BrandViolet
import com.isecure.app.ui.theme.DangerRose
import com.isecure.app.ui.theme.InfoSky
import com.isecure.app.ui.theme.SecureEmerald
import com.isecure.app.ui.theme.WarnAmber

private fun entryTypeIcon(type: EntryType): Pair<ImageVector, Color> = when (type) {
    EntryType.BANK -> Icons.Outlined.CreditCard to DangerRose
    EntryType.SOCIAL -> Icons.Outlined.People to InfoSky
    EntryType.EMAIL -> Icons.Outlined.Email to SecureEmerald
    EntryType.GAMING -> Icons.Outlined.SportsEsports to BrandViolet
    EntryType.CRYPTO -> Icons.Outlined.Language to WarnAmber
    EntryType.NOTE -> Icons.Outlined.Shield to BrandIndigo
    EntryType.LICENSE -> Icons.Outlined.Description to Color(0xFFF97316)
    EntryType.WEBSITE -> Icons.Outlined.Language to BrandBlue
    EntryType.CUSTOM -> Icons.Outlined.Add to Color(0xFF64748B)
}

@Composable
fun VaultScreen(state: VaultState) {
    val strings = state.strings
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") } // "all", "favorites", "trash", or category name
    var selectedEntryId by remember { mutableStateOf<String?>(null) }
    var editingEntry by remember { mutableStateOf<VaultEntry?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showPurgeConfirm by remember { mutableStateOf(false) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    // Consume deep-navigation from Dashboard / Audit
    LaunchedEffect(state.pendingVaultEntryId) {
        val targetId = state.pendingVaultEntryId ?: return@LaunchedEffect
        val target = state.entries.firstOrNull { it.id == targetId }
        if (target != null) {
            filter = if (target.isTrash) "trash" else "all"
            selectedEntryId = target.id
        }
        state.pendingVaultEntryId = null
    }

    val allCategories = remember(state.customCategories) {
        val merged = DEFAULT_CATEGORIES.toMutableList()
        for (cat in state.customCategories) {
            if (merged.none { it.equals(cat, ignoreCase = true) }) {
                merged.add(cat)
            }
        }
        merged
    }

    val visible = remember(state.entries, filter, query) {
        val q = query.trim().lowercase()
        state.entries.filter { entry ->
            val bucketOk = when (filter) {
                "trash" -> entry.isTrash
                "favorites" -> !entry.isTrash && entry.isFavorite
                "all" -> !entry.isTrash
                else -> !entry.isTrash && entry.category.equals(filter, ignoreCase = true)
            }
            if (!bucketOk) return@filter false
            if (q.isEmpty()) return@filter true
            entry.title.lowercase().contains(q) ||
                entry.username.lowercase().contains(q) ||
                entry.url.orEmpty().lowercase().contains(q) ||
                entry.category.lowercase().contains(q) ||
                entry.tags.any { it.lowercase().contains(q) }
        }
    }

    val selectedEntry = state.entries.firstOrNull { it.id == selectedEntryId }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            if (filter != "trash") {
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = strings.addEntry)
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; state.touch() },
                placeholder = { Text(strings.searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = strings.cancel)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filter == "all",
                        onClick = { filter = "all"; state.touch() },
                        label = { Text(strings.allItems) },
                    )
                }
                item {
                    FilterChip(
                        selected = filter == "favorites",
                        onClick = { filter = "favorites"; state.touch() },
                        label = { Text(strings.favorites) },
                        leadingIcon = {
                            Icon(Icons.Outlined.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                    )
                }
                item {
                    FilterChip(
                        selected = filter == "trash",
                        onClick = { filter = "trash"; state.touch() },
                        label = {
                            val count = state.entries.count { it.isTrash }
                            Text(if (count > 0) "${strings.trashBin} ($count)" else strings.trashBin)
                        },
                    )
                }
                items(allCategories) { cat ->
                    FilterChip(
                        selected = filter.equals(cat, ignoreCase = true),
                        onClick = { filter = cat; state.touch() },
                        label = { Text(cat) },
                    )
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = { showAddCategoryDialog = true },
                        label = { Text("+ ${strings.customCategoryHint}") },
                    )
                }
            }

            if (filter == "trash" && visible.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                StatusBanner(
                    text = strings.trashAutoPurgeNote,
                    color = DangerRose,
                    actionLabel = strings.purgeAll,
                    onAction = { showPurgeConfirm = true },
                )
            }

            if (state.clipboardCountdown > 0) {
                Spacer(Modifier.height(8.dp))
                StatusBanner(
                    text = "${strings.clipboardClearIn} ${state.clipboardCountdown}s",
                    color = BrandIndigo,
                )
            } else if (state.lastCopyFailed) {
                Spacer(Modifier.height(8.dp))
                StatusBanner(text = strings.copyFailed, color = DangerRose)
            }

            Spacer(Modifier.height(10.dp))

            if (visible.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        strings.noEntries,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    items(visible, key = { it.id }) { entry ->
                        val (icon, tint) = entryTypeIcon(EntryType.fromWire(entry.entryType))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedEntryId = entry.id; copiedLabel = null; state.touch() },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(tint.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (entry.username.isNotEmpty()) {
                                        Text(
                                            text = entry.username,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = entry.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tint,
                                    )
                                }
                                if (entry.isFavorite) {
                                    Icon(
                                        Icons.Outlined.Star,
                                        contentDescription = strings.favorites,
                                        tint = WarnAmber,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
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
    }

    if (selectedEntry != null) {
        EntryDetailSheet(
            state = state,
            entry = selectedEntry,
            copiedLabel = copiedLabel,
            onCopy = { label, value, sensitive ->
                val ok = state.copySecret(value, sensitive)
                if (ok) copiedLabel = label
            },
            onDismiss = { selectedEntryId = null },
            onEdit = {
                editingEntry = selectedEntry
                selectedEntryId = null
            },
        )
    }

    if (showCreateDialog) {
        EntryEditorDialog(
            state = state,
            categories = allCategories,
            initial = null,
            onDismiss = { showCreateDialog = false },
            onSave = { draft ->
                state.addEntry(draft)
                showCreateDialog = false
            },
        )
    }

    editingEntry?.let { current ->
        EntryEditorDialog(
            state = state,
            categories = allCategories,
            initial = current,
            onDismiss = { editingEntry = null },
            onSave = { draft ->
                state.editEntry(current.id, draft)
                editingEntry = null
            },
        )
    }

    if (showAddCategoryDialog) {
        var newCat by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text(strings.customCategoryHint) },
            text = {
                OutlinedTextField(
                    value = newCat,
                    onValueChange = { newCat = it },
                    label = { Text(strings.category) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        state.addCustomCategory(newCat)
                        showAddCategoryDialog = false
                    },
                    enabled = newCat.isNotBlank(),
                ) {
                    Text(strings.addBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    if (showPurgeConfirm) {
        ConfirmActionDialog(
            title = strings.confirmPurgeTitle,
            message = strings.trashAutoPurgeNote,
            confirmLabel = strings.purgeAll,
            cancelLabel = strings.cancel,
            isDestructive = true,
            onConfirm = {
                showPurgeConfirm = false
                state.purgeTrash()
                selectedEntryId = null
            },
            onDismiss = { showPurgeConfirm = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryDetailSheet(
    state: VaultState,
    entry: VaultEntry,
    copiedLabel: String?,
    onCopy: (label: String, value: String, isSensitive: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
) {
    val strings = state.strings
    val context = LocalContext.current
    var showPassword by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var revealedFieldIdx by remember { mutableStateOf<Int?>(null) }
    var confirmPermanentDelete by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val safeUrl = remember(entry.url) { VaultLogic.safeExternalUrl(entry.url) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (icon, tint) = entryTypeIcon(EntryType.fromWire(entry.entryType))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = tint)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        entry.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                    )
                }
                if (!entry.isTrash) {
                    IconButton(onClick = { state.toggleFavorite(entry.id) }) {
                        Icon(
                            imageVector = if (entry.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                            contentDescription = strings.isFavorite,
                            tint = if (entry.isFavorite) WarnAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Outlined.Edit, contentDescription = strings.editEntry)
                    }
                    IconButton(
                        onClick = {
                            state.trashEntry(entry.id)
                            onDismiss()
                        },
                    ) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = strings.deleteEntry,
                            tint = DangerRose,
                        )
                    }
                }
            }

            if (entry.isTrash) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            state.restoreEntry(entry.id)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.restore)
                    }
                    OutlinedButton(
                        onClick = { confirmPermanentDelete = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.DeleteForever, contentDescription = null, tint = DangerRose, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.permanentlyDelete, color = DangerRose)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            if (entry.username.isNotEmpty()) {
                DetailCopyCard(
                    label = strings.username,
                    value = entry.username,
                    isCopied = copiedLabel == "username",
                    copyDesc = strings.copy,
                    onCopy = { onCopy("username", entry.username, false) },
                )
            }

            entry.password?.takeIf { it.isNotEmpty() }?.let { pwd ->
                val entropy = VaultLogic.calculateEntropy(pwd)
                val strength = VaultLogic.passwordStrength(pwd)
                val sColor = strengthColor(strength)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    strings.password,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (showPassword) pwd else "••••••••••••",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                            }
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showPassword) strings.hide else strings.show,
                                )
                            }
                            IconButton(onClick = { onCopy("password", pwd, true) }) {
                                Icon(
                                    imageVector = if (copiedLabel == "password") Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                    contentDescription = strings.copy,
                                    tint = if (copiedLabel == "password") SecureEmerald else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("${strings.genEntropy}: $entropy bits", style = MaterialTheme.typography.labelSmall)
                            Text(strength.name, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = sColor)
                        }
                    }
                }
            }

            entry.url?.takeIf { it.isNotEmpty() }?.let { rawUrl ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                strings.url,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                rawUrl,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (safeUrl == null) {
                                Text(
                                    strings.unsafeUrlBlocked,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DangerRose,
                                )
                            }
                        }
                        if (safeUrl != null) {
                            IconButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)),
                                        )
                                    }
                                },
                            ) {
                                Icon(Icons.Outlined.OpenInNew, contentDescription = strings.launch)
                            }
                        }
                        IconButton(onClick = { onCopy("url", rawUrl, false) }) {
                            Icon(
                                imageVector = if (copiedLabel == "url") Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                contentDescription = strings.copy,
                                tint = if (copiedLabel == "url") SecureEmerald else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            entry.customFields?.takeIf { it.isNotEmpty() }?.let { fields ->
                Text(strings.customFields, style = MaterialTheme.typography.titleSmall)
                fields.forEachIndexed { idx, field ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    field.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    if (field.isSecret && revealedFieldIdx != idx) "••••••••" else field.value,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                            if (field.isSecret) {
                                IconButton(onClick = {
                                    revealedFieldIdx = if (revealedFieldIdx == idx) null else idx
                                }) {
                                    Icon(
                                        imageVector = if (revealedFieldIdx == idx) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (revealedFieldIdx == idx) strings.hide else strings.show,
                                    )
                                }
                            }
                            IconButton(onClick = { onCopy("cf-$idx", field.value, field.isSecret) }) {
                                Icon(
                                    imageVector = if (copiedLabel == "cf-$idx") Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                    contentDescription = strings.copy,
                                    tint = if (copiedLabel == "cf-$idx") SecureEmerald else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            entry.notes?.takeIf { it.isNotEmpty() }?.let { note ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            strings.notes,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(note, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (entry.tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    entry.tags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            if (entry.history.isNotEmpty()) {
                TextButton(onClick = { showHistory = !showHistory }) {
                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${strings.history} (${entry.history.size})")
                }
                if (showHistory) {
                    entry.history.reversed().forEach { h ->
                        DetailCopyCard(
                            label = h.changedAt.take(10),
                            value = h.password,
                            isCopied = copiedLabel == "h-${h.id}",
                            copyDesc = strings.copy,
                            onCopy = { onCopy("h-${h.id}", h.password, true) },
                            maskValue = true,
                        )
                    }
                }
            }
        }
    }

    if (confirmPermanentDelete) {
        ConfirmActionDialog(
            title = strings.confirmDeleteForeverTitle,
            message = entry.title,
            confirmLabel = strings.permanentlyDelete,
            cancelLabel = strings.cancel,
            isDestructive = true,
            onConfirm = {
                confirmPermanentDelete = false
                state.deleteForever(entry.id)
                onDismiss()
            },
            onDismiss = { confirmPermanentDelete = false },
        )
    }
}

@Composable
private fun DetailCopyCard(
    label: String,
    value: String,
    isCopied: Boolean,
    copyDesc: String,
    onCopy: () -> Unit,
    maskValue: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (maskValue) "••••••••" else value,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    imageVector = if (isCopied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = copyDesc,
                    tint = if (isCopied) SecureEmerald else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EntryEditorDialog(
    state: VaultState,
    categories: List<String>,
    initial: VaultEntry?,
    onDismiss: () -> Unit,
    onSave: (VaultEntry) -> Unit,
) {
    val strings = state.strings
    var entryType by remember { mutableStateOf(EntryType.fromWire(initial?.entryType)) }
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf(initial?.password.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var tagsText by remember { mutableStateOf(initial?.tags?.joinToString(", ").orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: "Personal") }
    var isFavorite by remember { mutableStateOf(initial?.isFavorite ?: false) }
    var customFields by remember { mutableStateOf(initial?.customFields ?: emptyList()) }
    var showPassword by remember { mutableStateOf(false) }
    var catMenuExpanded by remember { mutableStateOf(false) }
    var titleError by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (initial == null) strings.addEntry else strings.editEntry,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = strings.cancel)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(strings.entryType, style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EntryType.entries.forEach { t ->
                            val (icon, tint) = entryTypeIcon(t)
                            FilterChip(
                                selected = entryType == t,
                                onClick = { entryType = t },
                                label = { Text(t.wireValue.replaceFirstChar { it.uppercase() }) },
                                leadingIcon = {
                                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                                },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; titleError = false },
                        label = { Text("${strings.title} *") },
                        isError = titleError,
                        supportingText = if (titleError) {
                            { Text(strings.titleRequiredError) }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    ExposedDropdownMenuBox(
                        expanded = catMenuExpanded,
                        onExpandedChange = { catMenuExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(strings.category) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(catMenuExpanded) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        )
                        ExposedDropdownMenu(
                            expanded = catMenuExpanded,
                            onDismissRequest = { catMenuExpanded = false },
                        ) {
                            categories.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        category = option
                                        catMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(strings.username) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(strings.password) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Row {
                                IconButton(
                                    onClick = {
                                        password = PasswordGenerator.generate(
                                            state.random,
                                            PasswordGenerator.Options(length = 20),
                                        ).orEmpty()
                                        showPassword = true
                                    },
                                ) {
                                    Icon(Icons.Outlined.AutoAwesome, contentDescription = strings.generateBtn)
                                }
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (showPassword) strings.hide else strings.show,
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(strings.url) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = tagsText,
                        onValueChange = { tagsText = it },
                        label = { Text(strings.tags) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(strings.notes) },
                        minLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(strings.isFavorite, modifier = Modifier.weight(1f))
                        Switch(checked = isFavorite, onCheckedChange = { isFavorite = it })
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(strings.customFields, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { customFields = customFields + CustomField("", "", false) }) {
                            Text("+ ${strings.addField}")
                        }
                    }

                    customFields.forEachIndexed { idx, field ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = field.label,
                                        onValueChange = { v ->
                                            customFields = customFields.toMutableList().also { it[idx] = field.copy(label = v) }
                                        },
                                        label = { Text(strings.fieldLabel) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = field.value,
                                        onValueChange = { v ->
                                            customFields = customFields.toMutableList().also { it[idx] = field.copy(value = v) }
                                        },
                                        label = { Text(strings.fieldValue) },
                                        singleLine = true,
                                        visualTransformation = if (field.isSecret) PasswordVisualTransformation() else VisualTransformation.None,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = field.isSecret,
                                        onCheckedChange = { checked ->
                                            customFields = customFields.toMutableList().also { it[idx] = field.copy(isSecret = checked) }
                                        },
                                    )
                                    Text(strings.secretField, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    IconButton(onClick = {
                                        customFields = customFields.filterIndexed { i, _ -> i != idx }
                                    }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = strings.deleteEntry, tint = DangerRose)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text(strings.cancel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (title.isBlank()) {
                                titleError = true
                            } else {
                                onSave(
                                    VaultEntry(
                                        id = initial?.id.orEmpty(),
                                        title = title.trim(),
                                        username = username.trim(),
                                        password = password.ifEmpty { null },
                                        url = url.trim().ifEmpty { null },
                                        notes = notes.ifEmpty { null },
                                        tags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                        category = category.ifBlank { "Personal" },
                                        isFavorite = isFavorite,
                                        isTrash = initial?.isTrash ?: false,
                                        deletedAt = initial?.deletedAt,
                                        createdDate = initial?.createdDate.orEmpty(),
                                        modifiedDate = initial?.modifiedDate.orEmpty(),
                                        entryType = entryType.wireValue,
                                        history = initial?.history ?: emptyList(),
                                        customFields = customFields
                                            .filter { it.label.isNotBlank() || it.value.isNotBlank() }
                                            .ifEmpty { null },
                                    ),
                                )
                            }
                        },
                    ) {
                        Text(strings.save)
                    }
                }
            }
        }
    }
}
