package app.hsocial.mobile.features.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.ControlTarget
import app.hsocial.mobile.core.GitBranchesState
import app.hsocial.mobile.core.GitChangesSummary
import app.hsocial.mobile.core.GitDiffPayload
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.launch
import java.util.Locale

private data class BranchChoice(val kind: String, val name: String)

/**
 * Git 分支切换器弹层（1:1 复刻 iOS BranchPicker.swift）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchPickerSheet(
    target: ControlTarget,
    projectId: String,
    projectName: String,
    onLoadBranches: suspend () -> GitBranchesState,
    onSwitchBranch: suspend (state: GitBranchesState, kind: String, name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<GitBranchesState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var issue by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var pendingChoice by remember { mutableStateOf<BranchChoice?>(null) }
    var switching by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }

    val writable = target.usable && target.canConfirmWrites

    LaunchedEffect(projectId, reloadTick) {
        loading = true
        issue = null
        try {
            state = onLoadBranches()
        } catch (e: Exception) {
            issue = e.message ?: "无法读取分支"
        } finally {
            loading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
                Text(
                    text = state?.display ?: "Git 分支",
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.ink,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = { reloadTick++ }) { Text("刷新", color = c.link) }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索或新建分支") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("${target.name} · $projectName", fontSize = 12.5.sp, color = c.ink3)
            if (!writable) {
                Text("当前设备仅可查看分支", fontSize = 12.5.sp, color = c.warning)
            }
            if (!issue.isNullOrBlank()) {
                Text(issue!!, fontSize = 13.sp, color = c.danger)
            }

            if (loading && state == null) {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
                }
            } else if (state != null) {
                val st = state!!
                val q = query.trim()
                val ql = q.lowercase(Locale.ROOT)
                val localList = st.local.filter { ql.isEmpty() || it.lowercase(Locale.ROOT).contains(ql) }
                val remoteList = st.remote.filter { ql.isEmpty() || it.lowercase(Locale.ROOT).contains(ql) }
                val occupiedSet = st.occupied.toSet()

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                ) {
                    if (writable && q.isNotEmpty() && q !in st.local && q !in st.remote) {
                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.primaryFill)
                                    .clickable { pendingChoice = BranchChoice("create", q) }
                                    .padding(12.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = c.primaryLabel, modifier = Modifier.size(18.dp))
                                Text("新建并切换到 $q", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.primaryLabel)
                            }
                        }
                    }

                    if (localList.isNotEmpty()) {
                        item { Text("本地分支", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.padding(top = 6.dp)) }
                        items(localList, key = { "local_$it" }) { name ->
                            val isCurrent = name == st.branch
                            val isOccupied = name in occupiedSet && !isCurrent
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.card)
                                    .clickable(enabled = writable && !isCurrent && !isOccupied && !switching) {
                                        pendingChoice = BranchChoice("local", name)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink3, modifier = Modifier.size(15.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(name, fontSize = 14.sp, fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal, color = if (isOccupied) c.faint else c.ink)
                                    if (isOccupied) Text("其他工作树占用", fontSize = 11.5.sp, color = c.ink3)
                                }
                                if (isCurrent) Icon(Icons.Rounded.Check, contentDescription = "当前分支", tint = c.ok, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (remoteList.isNotEmpty()) {
                        item { Text("跟踪远程分支", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.padding(top = 8.dp)) }
                        items(remoteList, key = { "remote_$it" }) { name ->
                            val short = name.substringAfter('/')
                            val existsLocal = short in st.local
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.card)
                                    .clickable(enabled = writable && !existsLocal && !switching) {
                                        pendingChoice = BranchChoice("remote", name)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.faint, modifier = Modifier.size(15.dp))
                                Text(name, fontSize = 14.sp, color = if (existsLocal) c.faint else c.ink, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }

    val choice = pendingChoice
    val st = state
    if (choice != null && st != null) {
        AlertDialog(
            onDismissRequest = { if (!switching) pendingChoice = null },
            title = { Text("切换到 ${choice.name}？") },
            text = { Text("会改变 ${target.name} 上 $projectName 的工作目录，使用它的其他对话也会受到影响。") },
            confirmButton = {
                TextButton(
                    enabled = !switching,
                    onClick = {
                        switching = true
                        scope.launch {
                            try {
                                onSwitchBranch(st, choice.kind, choice.name)
                                pendingChoice = null
                                onDismiss()
                            } catch (e: Exception) {
                                issue = e.message ?: "切换分支失败"
                                pendingChoice = null
                            } finally {
                                switching = false
                            }
                        }
                    },
                ) { Text(if (switching) "切换中…" else "确认切换") }
            },
            dismissButton = {
                TextButton(enabled = !switching, onClick = { pendingChoice = null }) { Text("取消") }
            },
        )
    }
}

/**
 * Git 差异审查与单文件补丁查看弹层（1:1 复刻 iOS GitReviewView + GitPatchView）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitReviewSheet(
    target: ControlTarget,
    projectId: String,
    shared: Boolean,
    onLoadSummary: suspend () -> GitChangesSummary,
    onLoadPatch: suspend (relPath: String, staged: Boolean) -> GitDiffPayload,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    var summary by remember { mutableStateOf<GitChangesSummary?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var selectedFile by remember { mutableStateOf<GitChangesSummary.File?>(null) }

    val allowed = shared && target.canConfirmWrites

    LaunchedEffect(projectId, reloadTick, allowed) {
        if (!allowed) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            summary = onLoadSummary()
        } catch (e: Exception) {
            error = e.message ?: "无法读取改动"
        } finally {
            loading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
    ) {
        val activeFile = selectedFile
        if (activeFile != null) {
            GitPatchContent(
                file = activeFile,
                onLoadPatch = onLoadPatch,
                onBack = { selectedFile = null },
                onClose = onDismiss,
            )
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
                    Text("Git 改动", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = { reloadTick++ }) { Text("刷新", color = c.link) }
                }

                when {
                    !allowed -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 20.dp),
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.ink3, modifier = Modifier.size(30.dp))
                            Text("尚未共享代码差异", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Text("在执行电脑的「项目」中开启 Git 差异共享。手机需有写入确认权限。", fontSize = 13.sp, color = c.ink2)
                        }
                    }
                    loading && summary == null -> {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
                        }
                    }
                    error != null -> {
                        Text(error!!, fontSize = 13.5.sp, color = c.danger, modifier = Modifier.padding(16.dp))
                    }
                    summary?.changedFiles.isNullOrEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("没有可查看的改动", fontSize = 14.sp, color = c.ink3)
                        }
                    }
                    else -> {
                        val s = summary!!
                        Text("${target.name} · ${s.branch ?: "HEAD"}", fontSize = 12.5.sp, color = c.ink3)
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        ) {
                            items(s.changedFiles, key = { it.path }) { f ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(c.card)
                                        .clickable { selectedFile = f }
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                ) {
                                    Text(f.code, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = c.orange)
                                    Text(f.path, fontSize = 13.5.sp, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    DiffCountBadge(f.additions, f.deletions)
                                }
                            }
                            item {
                                Text(
                                    text = if (s.limited) "只显示前 200 项中的已跟踪文件。" else "仅显示已跟踪文件的改动。",
                                    fontSize = 12.sp,
                                    color = c.ink3,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GitPatchContent(
    file: GitChangesSummary.File,
    onLoadPatch: suspend (relPath: String, staged: Boolean) -> GitDiffPayload,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val c = Theme.colors
    var staged by remember(file.path) { mutableStateOf(file.staged && !file.unstaged) }
    var payload by remember(file.path, staged) { mutableStateOf<GitDiffPayload?>(null) }
    var loading by remember(file.path, staged) { mutableStateOf(true) }
    var error by remember(file.path, staged) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.path, staged) {
        loading = true
        error = null
        try {
            payload = onLoadPatch(file.path, staged)
        } catch (e: Exception) {
            error = e.message ?: "读取差异失败"
        } finally {
            loading = false
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回列表", tint = c.ink)
            }
            Text(file.path.substringAfterLast('/'), fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("关闭", color = c.ink2) }
        }

        if (file.staged && file.unstaged) {
            FilterTabs(
                selection = staged,
                items = listOf(false to "工作区", true to "已暂存"),
                onSelect = { staged = it },
                horizontalPadding = 0.dp,
            )
        }

        when {
            loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
            }
            error != null -> Text(error!!, fontSize = 13.5.sp, color = c.danger)
            payload != null -> {
                val p = payload!!
                if (p.truncated) {
                    Text("内容过长，完整差异请在执行设备上查看。", fontSize = 12.sp, color = c.warning)
                }
                val lines = remember(p.diff) { p.diff.split("\n") }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.codeBlock)
                        .padding(10.dp),
                ) {
                    items(lines) { line ->
                        val color = when {
                            line.startsWith("+") && !line.startsWith("+++") -> c.ok
                            line.startsWith("-") && !line.startsWith("---") -> c.danger
                            line.startsWith("@@") -> c.link
                            else -> c.ink
                        }
                        Text(
                            text = line,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontFamily = FontFamily.Monospace,
                            color = color,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
fun DiffCountBadge(additions: Int?, deletions: Int?) {
    val c = Theme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if ((additions ?: 0) > 0) {
            Text("+${additions}", fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace, color = c.ok)
        }
        if ((deletions ?: 0) > 0) {
            Text("-${deletions}", fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace, color = c.danger)
        }
    }
}
