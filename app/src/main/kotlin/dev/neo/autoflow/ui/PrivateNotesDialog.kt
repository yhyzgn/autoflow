package dev.neo.autoflow.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.io.File
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PrivateNoteEntry(val name: String, val sizeBytes: Long, val lastModified: Long)

private suspend fun listPrivateNotes(context: Context): List<PrivateNoteEntry> = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, "autoflow_notes")
    if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
    dir.listFiles().orEmpty()
        .filter { it.isFile && !it.name.endsWith(".tmp") }
        .sortedByDescending { it.lastModified() }
        .map { PrivateNoteEntry(it.name, it.length(), it.lastModified()) }
}

private suspend fun readPrivateNotePreview(context: Context, name: String): String = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, "autoflow_notes").canonicalFile
    val target = File(dir, name).canonicalFile
    if (target.parentFile != dir || !target.isFile || target.length() > 65_536) return@withContext ""
    runCatching { target.readText(StandardCharsets.UTF_8) }.getOrDefault("")
}

private suspend fun deletePrivateNote(context: Context, name: String): Boolean = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, "autoflow_notes").canonicalFile
    val target = File(dir, name).canonicalFile
    target.parentFile == dir && target.isFile && target.delete()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivateNotesScreen(
    snackbar: SnackbarHostState,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf<List<PrivateNoteEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var previewName by remember { mutableStateOf<String?>(null) }
    var previewText by remember { mutableStateOf("") }

    fun reload() {
        scope.launch {
            loading = true
            notes = listPrivateNotes(context)
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("私有笔记文件（${notes.size} 个）", style = MaterialTheme.typography.titleLarge) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回设置")
                        }
                    },
                )
                HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "intro") {
                    Text(
                        "由“写入私有文件”动作保存在应用私有沙箱目录内，单文件上限 64 KiB，不会随外部应用共享。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    loading -> item(key = "loading") { Text("正在读取文件列表…", style = MaterialTheme.typography.bodyMedium) }
                    notes.isEmpty() -> item(key = "empty") {
                        AutoFlowCard(contentPadding = 24.dp, verticalSpacing = 10.dp) {
                            IconBadge(Icons.Default.Description)
                            Text("当前没有私有笔记文件", style = MaterialTheme.typography.titleMedium)
                            Text("使用“写入私有文件”动作运行自动化后，生成的文件会显示在这里。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> items(notes, key = { it.name }) { entry ->
                        AutoFlowCard(
                            modifier = Modifier.animateItem(
                                fadeInSpec = AutoFlowMotion.ListFadeSpring,
                                placementSpec = AutoFlowMotion.ListPlacementSpring,
                                fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                            ),
                            contentPadding = 14.dp,
                            verticalSpacing = 4.dp,
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                IconBadge(Icons.Default.Description, size = 36.dp)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(entry.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${entry.sizeBytes} B · ${timestamp(entry.lastModified)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            previewText = readPrivateNotePreview(context, entry.name)
                                            previewName = entry.name
                                        }
                                    },
                                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                                ) { Text("查看") }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            if (deletePrivateNote(context, entry.name)) {
                                                onMessage("已删除私有文件「${entry.name}」")
                                                reload()
                                            }
                                        }
                                    },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(Icons.Default.Delete, "删除 ${entry.name}", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewName?.let { name ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { previewName = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { previewName = null }) { Icon(Icons.Default.Close, "关闭预览") }
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp).verticalScroll(rememberScrollState())) {
                        Text(
                            previewText.ifEmpty { "（文件为空）" },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText(name, previewText))
                        onMessage("已复制文件内容")
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).sizeIn(minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("复制全部内容")
                }
            }
        }
    }
}
