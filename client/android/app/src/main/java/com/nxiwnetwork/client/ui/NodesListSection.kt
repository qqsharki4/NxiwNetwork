package com.nxiwnetwork.client.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nxiwnetwork.client.NxiwNetworkServer
import com.nxiwnetwork.client.StoredServerResolver
import com.nxiwnetwork.client.formatNodeAddress
import com.nxiwnetwork.client.parseNodeAddress
import com.nxiwnetwork.client.SettingsStore
import com.nxiwnetwork.client.TunnelManager
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NodesListSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember(context) { SettingsStore(context) }

    val peer by settingsStore.peer.collectAsStateWithLifecycle("")
    val hashes by settingsStore.vkHashes.collectAsStateWithLifecycle("")
    val secondaryHash by settingsStore.secondaryVkHash.collectAsStateWithLifecycle("")
    val workers by settingsStore.workersPerHash.collectAsStateWithLifecycle(12)
    val protocol by settingsStore.protocol.collectAsStateWithLifecycle("udp")
    val port by settingsStore.listenPort.collectAsStateWithLifecycle(9000)
    val sni by settingsStore.sni.collectAsStateWithLifecycle("")
    val connectionPassword by settingsStore.connectionPassword.collectAsStateWithLifecycle("")
    val selectedServerId by settingsStore.selectedServerId.collectAsStateWithLifecycle("")
    val savedServersJson by settingsStore.savedServersJson.collectAsStateWithLifecycle("[]")
    val tunnelRunning by TunnelManager.running.collectAsStateWithLifecycle()
    val activeTunnelNode by TunnelManager.activeTunnelNode.collectAsStateWithLifecycle()

    val serverList = remember { mutableStateListOf<NxiwNetworkServer>() }
    var serverToEdit by remember { mutableStateOf<NxiwNetworkServer?>(null) }
    var serverToImportPreview by remember { mutableStateOf<NxiwNetworkServer?>(null) }
    var nodeFabExpanded by remember { mutableStateOf(false) }

    fun saveServers() {
        scope.launch { settingsStore.saveServersList(StoredServerResolver.encode(serverList)) }
    }

    fun openNewNodeDialog() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        nodeFabExpanded = false
        serverToEdit = NxiwNetworkServer(name = "", ip = "", password = "")
    }

    fun importNodeFromClipboard() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        nodeFabExpanded = false
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
            ?.trim()
            .orEmpty()
        val imported = parseNodeClipboardText(text)
        if (imported == null) {
            Toast.makeText(context, "В буфере нет конфига ноды", Toast.LENGTH_SHORT).show()
            return
        }

        serverToImportPreview = imported.copy(id = UUID.randomUUID().toString())
    }

    fun openDeployNodePreview() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        nodeFabExpanded = false
        Toast.makeText(context, "Soon...", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(savedServersJson) {
        val decoded = StoredServerResolver.decode(savedServersJson)
        serverList.clear()
        serverList.addAll(decoded.servers)
        if (decoded.normalized) {
            settingsStore.saveServersList(StoredServerResolver.encode(decoded.servers))
        }
    }

    val activeSelectedServerId by remember(peer, connectionPassword, selectedServerId) {
        derivedStateOf {
            StoredServerResolver.findSelectedServer(
                servers = serverList,
                peer = peer,
                password = connectionPassword,
                selectedServerId = selectedServerId
            )?.id
                ?: ""
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Ноды",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (serverList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Список нод пуст",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(serverList, key = { it.id }) { server ->
                        val isSelected = server.id == activeSelectedServerId
                        NodeListItem(
                            server = server,
                            selected = isSelected,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch {
                                    settingsStore.save(
                                        peer = server.ip.trim(),
                                        vkHashes = hashes,
                                        secondaryVkHash = secondaryHash,
                                        workersPerHash = workers,
                                        protocol = protocol,
                                        listenPort = port,
                                        sni = sni
                                    )
                                    settingsStore.saveConnectionPassword(server.password.trim())
                                    settingsStore.saveSelectedServerId(server.id)
                                }
                                if (tunnelRunning && server.id != activeTunnelNode.serverId) {
                                    Toast.makeText(context, "Изменения применятся после перезапуска туннеля", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onEdit = {
                                serverToEdit = server
                            }
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 8.dp, bottom = 8.dp),
            contentAlignment = Alignment.BottomEnd
        ) {
            FloatingActionButtonMenu(
                expanded = nodeFabExpanded,
                horizontalAlignment = Alignment.End,
                button = {
                    ToggleFloatingActionButton(
                        checked = nodeFabExpanded,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            nodeFabExpanded = it
                        }
                    ) {
                        Icon(
                            imageVector = if (checkedProgress > 0.5f) Icons.Default.Close else Icons.Default.Add,
                            contentDescription = if (nodeFabExpanded) "Закрыть действия нод" else "Действия нод"
                        )
                    }
                }
            ) {
                FloatingActionButtonMenuItem(
                    onClick = { openNewNodeDialog() },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("Добавить ноду") }
                )
                FloatingActionButtonMenuItem(
                    onClick = { openDeployNodePreview() },
                    icon = { Icon(Icons.Default.CloudUpload, null) },
                    text = { Text("Развернуть ноду") }
                )
                FloatingActionButtonMenuItem(
                    onClick = { importNodeFromClipboard() },
                    icon = { Icon(Icons.Default.ContentPaste, null) },
                    text = { Text("Вставить из буфера") }
                )
            }
        }
    }

    serverToEdit?.let { editedServer ->
        AddEditServerDialog(
            server = editedServer,
            onDismiss = { serverToEdit = null },
            onSave = { updated ->
                val existingIndex = serverList.indexOfFirst { it.id == updated.id }
                val wasSelected = activeSelectedServerId == editedServer.id
                if (existingIndex == -1) {
                    serverList.add(updated)
                } else {
                    serverList[existingIndex] = updated
                }
                saveServers()
                if (wasSelected) {
                    scope.launch {
                        settingsStore.save(
                            peer = updated.ip.trim(),
                            vkHashes = hashes,
                            secondaryVkHash = secondaryHash,
                            workersPerHash = workers,
                            protocol = protocol,
                            listenPort = port,
                            sni = sni
                        )
                        settingsStore.saveConnectionPassword(updated.password.trim())
                        settingsStore.saveSelectedServerId(updated.id)
                    }
                }
                serverToEdit = null
            },
            onDelete = {
                serverList.removeAll { it.id == editedServer.id }
                saveServers()
                if (activeSelectedServerId == editedServer.id) {
                    scope.launch {
                        settingsStore.save("", hashes, secondaryHash, workers, protocol, port, sni)
                        settingsStore.saveConnectionPassword("")
                        settingsStore.saveSelectedServerId("")
                    }
                }
                serverToEdit = null
            }
        )
    }

    serverToImportPreview?.let { importedServer ->
        AddEditServerDialog(
            server = importedServer,
            title = "Предпросмотр ноды",
            allowDelete = false,
            onDismiss = { serverToImportPreview = null },
            onSave = { updated ->
                serverList.add(updated.copy(id = UUID.randomUUID().toString()))
                saveServers()
                Toast.makeText(context, "Нода добавлена из буфера", Toast.LENGTH_SHORT).show()
                serverToImportPreview = null
            },
            onDelete = { serverToImportPreview = null }
        )
    }
}

private fun parseNodeClipboardText(text: String): NxiwNetworkServer? {
    if (text.isBlank()) return null
    return runCatching {
        val json = when {
            text.startsWith("{") -> JSONObject(text)
            else -> {
                val uri = Uri.parse(text)
                if ((uri.scheme == "nxiwnetwork" || uri.scheme == "nxiw") && uri.host == "config") {
                    val base64Data = uri.getQueryParameter("data") ?: return null
                    JSONObject(String(Base64.decode(base64Data, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8))
                } else {
                    return null
                }
            }
        }

        val rawHost = listOf(
            json.optString("host", ""),
            json.optString("ip", ""),
            json.optString("peer", "")
        ).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val parsedAddress = parseNodeAddress(rawHost) ?: return null
        val port = json.optInt("port", parsedAddress.port ?: 56000).coerceIn(1, 65535)
        val address = formatNodeAddress(parsedAddress.host, port)
        NxiwNetworkServer(
            id = UUID.randomUUID().toString(),
            name = json.optString("name", "Импортированная нода").trim().ifBlank { "Импортированная нода" },
            ip = address,
            password = json.optString("password", json.optString("pass", "")).trim()
        )
    }.getOrNull()
}

@Composable
private fun NodeListItem(
    server: NxiwNetworkServer,
    selected: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val itemInteractionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(24.dp)
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = tween(durationMillis = 180),
        label = "nodeContainerColor"
    )
    val borderColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primary.copy(alpha = if (selected) 0.72f else 0f),
        animationSpec = tween(durationMillis = 180),
        label = "nodeBorderColor"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 180),
        label = "nodeIconTint"
    )
    val tonalElevation by animateDpAsState(
        targetValue = if (selected) 2.dp else 0.dp,
        animationSpec = tween(durationMillis = 180),
        label = "nodeTonalElevation"
    )
    val contentColor = MaterialTheme.colorScheme.onSurface

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = itemInteractionSource,
                indication = null,
                onClick = onClick
            ),
        shape = shape,
        color = containerColor,
        tonalElevation = tonalElevation,
        border = BorderStroke(1.4.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Dns,
                contentDescription = null,
                tint = iconTint
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = server.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = server.ip,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onEdit()
                },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Редактировать ноду",
                    tint = iconTint
                )
            }
        }
    }
}
