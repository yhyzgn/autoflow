package dev.neo.autoflow.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.validVariableName
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun GlobalVariablesScreen(
    variables: Map<String, String>,
    busy: Boolean,
    snackbar: SnackbarHostState,
    onSave: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val sorted = remember(variables, query) {
        val needle = query.trim()
        variables.entries
            .filter { (k, v) -> needle.isEmpty() || k.contains(needle, true) || v.contains(needle, true) }
            .sortedBy { it.key }
    }
    val nameValid = validVariableName(name)
    val valueValid = value.length <= 65_536
    val editingExisting = name in variables
    val canAdd = !busy && nameValid && valueValid && (editingExisting || variables.size < 200)
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("全局变量（${variables.size} / 200）", style = MaterialTheme.typography.titleLarge) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        IconButton(onClick = onBack, enabled = !busy) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回设置")
                        }
                    },
                )
                HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }
        },
    ) { padding ->
        val layoutDirection = LocalLayoutDirection.current
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDirection),
                    bottom = maxOf(padding.calculateBottomPadding(), imeBottom),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "form") {
                    AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                        Text(
                            "全局变量跨自动化持久化，可在任意文本输入框点击右侧变量图标直接引用；同名局部变量优先于全局变量，值不会写入运行日志。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = name,
                            onValueChange = { if (it.length <= 64) name = it.trim() },
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
                            shape = MaterialTheme.shapes.small,
                            label = { Text("变量名（英文 / 数字 / 下划线）") },
                            singleLine = true,
                            enabled = !busy,
                            isError = name.isNotEmpty() && !nameValid,
                            supportingText = if (name.isNotEmpty() && !nameValid) {
                                { Text("须以英文或下划线开头，不能使用 task / time / date") }
                            } else null,
                        )
                        if (!editingExisting) {
                            ChipFlowRow {
                                listOf("webhook_url" to "Webhook", "api_token" to "API 密钥", "daily_count" to "每日计数", "last_note" to "最近备注").forEach { (preset, label) ->
                                    AutoFlowChoiceChip(
                                        selected = name == preset,
                                        onClick = { name = preset },
                                        label = "$label ($preset)",
                                        enabled = !busy,
                                    )
                                }
                            }
                        }
                        if (nameValid) {
                            StatusPill("模板引用：\${$name}", PillTone.ACCENT)
                        }
                        OutlinedTextField(
                            value = value,
                            onValueChange = { value = it },
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
                            shape = MaterialTheme.shapes.small,
                            label = { Text("变量值") },
                            maxLines = 4,
                            enabled = !busy,
                            isError = !valueValid,
                            supportingText = if (!valueValid) { { Text("最多 65536 字符") } } else null,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (name.isNotEmpty() || value.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { name = ""; value = "" },
                                    enabled = !busy,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                                ) { Text("清空") }
                            }
                            Button(
                                onClick = {
                                    onSave(name, value)
                                    name = ""
                                    value = ""
                                },
                                enabled = canAdd,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp),
                            ) {
                                Text(if (editingExisting) "更新变量「$name」" else "保存全局变量")
                            }
                        }
                    }
                }
                item(key = "list-heading") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionGroupLabel("已保存的全局变量（${variables.size}）")
                        if (variables.isNotEmpty()) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { if (it.length <= 64) query = it },
                                modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
                                shape = MaterialTheme.shapes.small,
                                label = { Text("搜索变量名或值") },
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
                                },
                            )
                        }
                    }
                }
                if (sorted.isEmpty()) {
                    item(key = "empty") {
                        AutoFlowCard(contentPadding = 24.dp, verticalSpacing = 10.dp) {
                            IconBadge(Icons.Default.DataObject)
                            Text(if (variables.isEmpty()) "还没有全局变量" else "没有匹配的全局变量", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (variables.isEmpty()) "在上方添加第一个全局变量后，所有自动化都可以直接读取、插入和更新它。" else "试试换个关键词，或清空搜索条件。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(sorted, key = { it.key }) { (key, current) ->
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
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("\${$key}", style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                                    Text(
                                        if (current.isEmpty()) "（空文本）" else "${current.take(120)}${if (current.length > 120) "…" else ""}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val token = "\${$key}"
                                        runCatching {
                                            context.getSystemService(ClipboardManager::class.java)
                                                ?.setPrimaryClip(ClipData.newPlainText("AutoFlow variable", token))
                                        }
                                        scope.launch { snackbar.showSnackbar("已复制引用 $token") }
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) { Icon(Icons.Default.ContentCopy, "复制变量引用 $key") }
                                IconButton(
                                    onClick = { name = key; value = current },
                                    enabled = !busy,
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) { Icon(Icons.Default.Edit, "编辑全局变量 $key") }
                                IconButton(
                                    onClick = { onDelete(key) },
                                    enabled = !busy,
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) { Icon(Icons.Default.Delete, "删除全局变量 $key", tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
        }
    }
}
