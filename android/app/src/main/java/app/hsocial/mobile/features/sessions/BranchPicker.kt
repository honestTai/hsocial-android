package app.hsocial.mobile.features.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.ControlTarget
import app.hsocial.mobile.core.GitBranchesState
import app.hsocial.mobile.core.GitChangedFile
import app.hsocial.mobile.core.GitChangesSummary
import app.hsocial.mobile.core.GitCreatePrResp
import app.hsocial.mobile.core.GitDiffPayload
import app.hsocial.mobile.core.GitStatusResp
import app.hsocial.mobile.core.GitWorktreeInfo
import app.hsocial.mobile.core.RemoteError
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.launch
import java.util.Locale

private data class BranchChoice(val kind: String, val name: String)

internal fun looksLikeDeliverablesLossError(error: Throwable): Boolean {
    val code = (error as? RemoteError)?.code?.lowercase(Locale.ROOT).orEmpty()
    val msg = error.message.orEmpty().lowercase(Locale.ROOT)
    return "deliverable" in code || "untracked" in code ||
        "交付物" in msg || "deliverable" in msg || "confirmdeliverablesloss" in msg
}

/**
 * Git 分支切换器弹层（支持主工作区与隔离 Worktree 透传）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchPickerSheet(
    target: ControlTarget,
    projectId: String,
    projectName: String,
    worktreePath: String? = null,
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

    LaunchedEffect(projectId, worktreePath, reloadTick) {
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
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.lineControl) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${target.name} · $projectName", fontSize = 12.5.sp, color = c.ink3, modifier = Modifier.weight(1f))
                if (worktreePath != null) {
                    StatusChip("Worktree", tone = StatusChipTone.Good)
                }
            }
            if (!writable) {
                Text("当前设备仅可查看分支", fontSize = 12.5.sp, color = c.warning)
            }
            if (!issue.isNullOrBlank()) {
                Text(issue!!, fontSize = 13.sp, color = c.danger)
            }

            if (loading && state == null) {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    SquareSpinner(size = 22.dp)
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
                    item { Spacer(Modifier.height(14.dp)) }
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
            text = {
                Text(
                    if (worktreePath != null) {
                        "仅切换当前隔离 Worktree 的分支，不会影响 ${target.name} 上 $projectName 的主工作目录。"
                    } else {
                        "会改变 ${target.name} 上 $projectName 的工作目录，使用它的其他对话也会受到影响。"
                    },
                )
            },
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
 * Git 差异审查、单文件补丁查看与远程 Git 操作弹层（FULL 权限下底部提供 Stage/Unstage、Commit、Push、Create PR、Worktrees 清理）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitReviewSheet(
    target: ControlTarget,
    projectId: String,
    shared: Boolean,
    model: AppModel? = null,
    worktreePath: String? = null,
    onLoadSummary: suspend () -> GitChangesSummary,
    onLoadPatch: suspend (relPath: String, staged: Boolean) -> GitDiffPayload,
    onMutated: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp

    val gitClient = remember(model, target.hostId, target.viaHostId) {
        model?.gitWorktreeClient(target.hostId, target.viaHostId)
    }
    val canFullGit = gitClient != null && target.usable && target.hasFullAccess

    var summary by remember { mutableStateOf<GitChangesSummary?>(null) }
    var fullStatus by remember { mutableStateOf<GitStatusResp?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionBusy by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var selectedFile by remember { mutableStateOf<GitChangesSummary.File?>(null) }

    var showCommitDialog by remember { mutableStateOf(false) }
    var showPushConfirm by remember { mutableStateOf(false) }
    var showPrDialog by remember { mutableStateOf(false) }
    var showWorktreesSheet by remember { mutableStateOf(false) }
    var prResult by remember { mutableStateOf<GitCreatePrResp?>(null) }
    var pushCompareUrl by remember { mutableStateOf<String?>(null) }

    val allowed = shared && target.canConfirmWrites

    LaunchedEffect(projectId, worktreePath, reloadTick, allowed, canFullGit) {
        if (!allowed) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            if (canFullGit && gitClient != null) {
                val st = gitClient.gitStatus(projectId, worktreePath)
                fullStatus = st
                summary = runCatching { onLoadSummary() }.getOrElse { st.asReview() }
            } else {
                summary = onLoadSummary()
            }
        } catch (e: Exception) {
            error = e.message ?: "无法读取改动"
        } finally {
            loading = false
        }
    }

    fun runGitMutation(key: String, successMsg: String? = null, block: suspend () -> Unit) {
        if (actionBusy != null) return
        actionBusy = key
        scope.launch {
            try {
                block()
                if (!successMsg.isNullOrBlank()) {
                    model?.showToast("checkmark.circle.fill", successMsg)
                }
                reloadTick++
                onMutated?.invoke()
            } catch (e: Exception) {
                model?.showToast("exclamationmark.triangle.fill", e.message ?: "Git 操作失败", true)
            } finally {
                actionBusy = null
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.lineControl) },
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Git 改动", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        if (worktreePath != null) {
                            StatusChip("Worktree", tone = StatusChipTone.Good)
                        }
                    }
                    TextButton(onClick = { reloadTick++ }) { Text("刷新", color = c.link) }
                }

                // Compare / PR result link banner
                val linkUrl = prResult?.url ?: prResult?.fallbackUrl ?: pushCompareUrl
                if (!linkUrl.isNullOrBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.okTint)
                            .clickable { runCatching { uriHandler.openUri(linkUrl) } }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (prResult != null) "PR 链接已生成" else "推送成功 · 对比链接",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.successText,
                            )
                            Text(linkUrl, fontSize = 11.5.sp, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "打开链接", tint = c.successText, modifier = Modifier.size(16.dp))
                    }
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
                    loading && summary == null && fullStatus == null -> {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            SquareSpinner(size = 24.dp)
                        }
                    }
                    error != null -> {
                        Text(error!!, fontSize = 13.5.sp, color = c.danger, modifier = Modifier.padding(16.dp))
                    }
                    else -> {
                        val s = summary
                        val st = fullStatus
                        val branchTitle = st?.branch ?: s?.branch ?: "HEAD"
                        val headShort = st?.head?.take(7)
                        Text(
                            text = buildString {
                                append("${target.name} · $branchTitle")
                                if (!headShort.isNullOrBlank()) append(" ($headShort)")
                            },
                            fontSize = 12.5.sp,
                            color = c.ink3,
                        )

                        val statusByPath = remember(st) { st?.changedFiles.orEmpty().associateBy { it.path } }
                        val summaryByPath = remember(s) { s?.changedFiles.orEmpty().associateBy { it.path } }

                        val displayRows: List<Pair<GitChangedFile?, GitChangesSummary.File?>> = remember(st, s) {
                            if (st != null) {
                                st.changedFiles.map { cf -> cf to summaryByPath[cf.path] }
                            } else {
                                s?.changedFiles.orEmpty().map { sf -> null to sf }
                            }
                        }

                        if (displayRows.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                                Text("工作区干净，没有可查看的改动", fontSize = 14.sp, color = c.ink3)
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                            ) {
                                items(displayRows, key = { (cf, sf) -> cf?.path ?: sf!!.path }) { (cf, sf) ->
                                    val path = cf?.path ?: sf!!.path
                                    val code = cf?.code ?: sf!!.code
                                    val staged = cf?.staged ?: sf?.staged ?: false
                                    val unstaged = cf?.unstaged ?: sf?.unstaged ?: false
                                    val untracked = cf?.untracked == true
                                    val canPreviewDiff = sf != null || (cf != null && !cf.untracked)

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(c.card)
                                            .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp))
                                            .clickable(enabled = canPreviewDiff) {
                                                selectedFile = sf ?: GitChangesSummary.File(path, code, staged, unstaged)
                                            }
                                            .padding(horizontal = 11.dp, vertical = 9.dp),
                                    ) {
                                        Text(
                                            text = code.ifBlank { "?" },
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = when {
                                                staged && !unstaged -> c.ok
                                                untracked -> c.link
                                                else -> c.orange
                                            },
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(path, fontSize = 13.5.sp, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val tag = when {
                                                untracked -> "未跟踪"
                                                staged && unstaged -> "部分暂存"
                                                staged -> "已暂存"
                                                else -> "未暂存"
                                            }
                                            Text(tag, fontSize = 11.sp, color = if (staged) c.successText else c.ink3)
                                        }
                                        if (sf != null) {
                                            DiffCountBadge(sf.additions, sf.deletions)
                                        }
                                        if (canFullGit && gitClient != null) {
                                            val toggleKey = "idx:$path"
                                            if (actionBusy == toggleKey) {
                                                SquareSpinner(size = 15.dp)
                                            } else if (staged && !unstaged) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(c.subtle)
                                                        .clickable(enabled = actionBusy == null) {
                                                            runGitMutation(toggleKey) {
                                                                gitClient.gitUnstage(projectId, worktreePath, paths = listOf(path))
                                                            }
                                                        },
                                                ) {
                                                    Icon(Icons.Rounded.Remove, contentDescription = "取消暂存", tint = c.ink, modifier = Modifier.size(15.dp))
                                                }
                                            } else {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(c.subtle)
                                                        .clickable(enabled = actionBusy == null) {
                                                            runGitMutation(toggleKey) {
                                                                gitClient.gitStage(projectId, worktreePath, paths = listOf(path))
                                                            }
                                                        },
                                                ) {
                                                    Icon(Icons.Rounded.Add, contentDescription = "暂存", tint = c.ink, modifier = Modifier.size(15.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                                item {
                                    Text(
                                        text = if (s?.limited == true || st?.truncated == true) "只显示前 200 项文件改动。" else "点击已跟踪文件可查看详细补丁。",
                                        fontSize = 11.5.sp,
                                        color = c.ink3,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                        }

                        // ProjectGitActionsFooter (FULL permission only)
                        if (canFullGit && gitClient != null && st != null) {
                            ProjectGitActionsFooter(
                                status = st,
                                busyKey = actionBusy,
                                onStageAll = {
                                    runGitMutation("stage_all", "已暂存全部改动") {
                                        gitClient.gitStage(projectId, worktreePath, all = true)
                                    }
                                },
                                onUnstageAll = {
                                    runGitMutation("unstage_all", "已取消全部暂存") {
                                        gitClient.gitUnstage(projectId, worktreePath, all = true)
                                    }
                                },
                                onCommit = { showCommitDialog = true },
                                onPush = { showPushConfirm = true },
                                onCreatePr = { showPrDialog = true },
                                onOpenWorktrees = { showWorktreesSheet = true },
                            )
                        }
                    }
                }
            }
        }
    }

    // Commit dialog
    val st = fullStatus
    if (showCommitDialog && gitClient != null && st != null) {
        GitCommitDialog(
            branch = st.branch ?: "HEAD",
            stagedCount = st.changedFiles.count { it.staged },
            busy = actionBusy == "commit",
            onConfirm = { message ->
                runGitMutation("commit", "提交成功") {
                    val resp = gitClient.gitCommit(
                        projectId = projectId,
                        worktreePath = worktreePath,
                        message = message,
                        confirmed = true,
                        expectedBranch = st.branch,
                        expectedHead = st.head,
                    )
                    showCommitDialog = false
                    if (resp.summary.isNotBlank()) {
                        model?.showToast("checkmark.circle.fill", resp.summary)
                    }
                }
            },
            onDismiss = { if (actionBusy == null) showCommitDialog = false },
        )
    }

    // Push confirmation dialog
    if (showPushConfirm && gitClient != null && st != null) {
        AlertDialog(
            onDismissRequest = { if (actionBusy == null) showPushConfirm = false },
            title = { Text("推送分支 ${st.branch ?: "HEAD"}？") },
            text = { Text("将把 ${target.name} 上当前分支提交推送到远端仓库（expectedHead: ${st.head?.take(7) ?: "空"}）。") },
            confirmButton = {
                TextButton(
                    enabled = actionBusy == null,
                    onClick = {
                        runGitMutation("push") {
                            val resp = gitClient.gitPush(
                                projectId = projectId,
                                worktreePath = worktreePath,
                                confirmed = true,
                                expectedBranch = st.branch,
                                expectedHead = st.head,
                            )
                            pushCompareUrl = resp.compareUrl
                            showPushConfirm = false
                            model?.showToast("checkmark.circle.fill", "已推送到 ${resp.remote}")
                        }
                    },
                ) { Text(if (actionBusy == "push") "推送中…" else "确认推送") }
            },
            dismissButton = {
                TextButton(enabled = actionBusy == null, onClick = { showPushConfirm = false }) { Text("取消") }
            },
        )
    }

    // Create PR dialog
    if (showPrDialog && gitClient != null && st != null) {
        GitCreatePrDialog(
            branch = st.branch ?: "HEAD",
            busy = actionBusy == "pr",
            onConfirm = { title, body, baseBranch, draft ->
                runGitMutation("pr") {
                    val resp = gitClient.gitCreatePr(
                        projectId = projectId,
                        worktreePath = worktreePath,
                        title = title,
                        confirmed = true,
                        expectedBranch = st.branch,
                        expectedHead = st.head,
                        body = body,
                        baseBranch = baseBranch.trim().ifEmpty { null },
                        draft = draft,
                    )
                    prResult = resp
                    showPrDialog = false
                    model?.showToast(
                        "checkmark.circle.fill",
                        resp.message?.ifBlank { null } ?: if (resp.usedGh) "PR 已创建" else "已生成 PR 对比链接",
                    )
                }
            },
            onDismiss = { if (actionBusy == null) showPrDialog = false },
        )
    }

    // Worktrees list & cleanup sheet
    if (showWorktreesSheet && gitClient != null) {
        WorktreesManagerSheet(
            model = model,
            projectId = projectId,
            gitClient = gitClient,
            onChanged = {
                reloadTick++
                onMutated?.invoke()
            },
            onDismiss = { showWorktreesSheet = false },
        )
    }
}

@Composable
private fun ProjectGitActionsFooter(
    status: GitStatusResp,
    busyKey: String?,
    onStageAll: () -> Unit,
    onUnstageAll: () -> Unit,
    onCommit: () -> Unit,
    onPush: () -> Unit,
    onCreatePr: () -> Unit,
    onOpenWorktrees: () -> Unit,
) {
    val c = Theme.colors
    val hasChanges = status.changedFiles.isNotEmpty()
    val hasStaged = status.changedFiles.any { it.staged }
    val hasUnstaged = status.changedFiles.any { it.unstaged || it.untracked }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

        // Row 1: Staging & Worktree management
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            QuietButton(enabled = busyKey == null && hasUnstaged, onClick = onStageAll, height = 32.dp) {
                Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("全部暂存", fontSize = 12.sp)
            }
            QuietButton(enabled = busyKey == null && hasStaged, onClick = onUnstageAll, height = 32.dp) {
                Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("取消暂存", fontSize = 12.sp)
            }
            QuietButton(enabled = busyKey == null, onClick = onOpenWorktrees, height = 32.dp) {
                Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Worktrees", fontSize = 12.sp)
            }
        }

        // Row 2: Commit / Push / Create PR
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            PillButton(
                text = "Commit",
                solid = true,
                enabled = busyKey == null && (hasStaged || hasChanges),
                onClick = onCommit,
                modifier = Modifier.weight(1f),
            )
            PillButton(
                text = "Push",
                solid = false,
                enabled = busyKey == null && !status.branch.isNullOrBlank(),
                onClick = onPush,
                modifier = Modifier.weight(1f),
            )
            PillButton(
                text = "Create PR",
                solid = false,
                enabled = busyKey == null && !status.branch.isNullOrBlank(),
                onClick = onCreatePr,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun GitCommitDialog(
    branch: String,
    stagedCount: Int,
    busy: Boolean,
    onConfirm: (message: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    var message by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提交到 $branch") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (stagedCount > 0) "将提交已暂存的 $stagedCount 项改动。" else "当前暂无已暂存文件，请先暂存所需改动后再提交。",
                    fontSize = 12.5.sp,
                    color = if (stagedCount > 0) c.ink2 else c.warning,
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("提交说明 (Commit Message)") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && stagedCount > 0 && message.trim().isNotEmpty(),
                onClick = { onConfirm(message.trim()) },
            ) {
                Text(if (busy) "提交中…" else "确认提交")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun GitCreatePrDialog(
    branch: String,
    busy: Boolean,
    onConfirm: (title: String, body: String, baseBranch: String, draft: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    var title by remember(branch) { mutableStateOf(branch) }
    var body by remember { mutableStateOf("") }
    var baseBranch by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("创建 Pull Request") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("PR 标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = baseBranch,
                    onValueChange = { baseBranch = it },
                    label = { Text("目标基线分支（可选，如 main）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("PR 说明（可选）") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("设为 Draft PR", fontSize = 13.5.sp, color = c.ink, modifier = Modifier.weight(1f))
                    Switch(checked = draft, onCheckedChange = { draft = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && title.trim().isNotEmpty(),
                onClick = { onConfirm(title.trim(), body.trim(), baseBranch, draft) },
            ) {
                Text(if (busy) "创建中…" else "创建 PR")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorktreesManagerSheet(
    model: AppModel?,
    projectId: String,
    gitClient: app.hsocial.mobile.core.GitWorktreeClient,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var worktrees by remember { mutableStateOf<List<GitWorktreeInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var removingTarget by remember { mutableStateOf<GitWorktreeInfo?>(null) }

    LaunchedEffect(projectId, reloadTick) {
        loading = true
        error = null
        try {
            worktrees = gitClient.listWorktrees(projectId).worktrees
        } catch (e: Exception) {
            error = e.message ?: "无法读取 Worktree 列表"
        } finally {
            loading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.lineControl) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Git Worktrees", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(onClick = { reloadTick++ }) { Text("刷新", color = c.link) }
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
            }

            when {
                loading && worktrees.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        SquareSpinner(size = 22.dp)
                    }
                }
                error != null -> Text(error!!, fontSize = 13.5.sp, color = c.danger)
                worktrees.isEmpty() -> Text("暂无工作树记录", fontSize = 13.5.sp, color = c.ink3, modifier = Modifier.padding(vertical = 20.dp))
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    ) {
                        items(worktrees, key = { it.path }) { wt ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.card)
                                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                            ) {
                                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = wt.branch ?: "detached ${wt.head?.take(7).orEmpty()}",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (wt.isMain) StatusChip("主目录", tone = StatusChipTone.Neutral)
                                        if (wt.dirty) StatusChip("有改动", tone = StatusChipTone.Attention)
                                    }
                                    Text(wt.path, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (!wt.isMain) {
                                    IconButton(onClick = { removingTarget = wt }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "清理 Worktree", tint = c.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(14.dp)) }
                    }
                }
            }
        }
    }

    val targetWt = removingTarget
    if (targetWt != null) {
        RemoveWorktreeDialog(
            branchName = targetWt.branch ?: targetWt.path.substringAfterLast('/'),
            worktreePath = targetWt.path,
            onRemove = { deleteBranch, force, confirmDeliverablesLoss ->
                gitClient.removeWorktree(
                    projectId = projectId,
                    worktreePath = targetWt.path,
                    confirmed = true,
                    deleteBranch = deleteBranch,
                    force = force,
                    confirmDeliverablesLoss = confirmDeliverablesLoss,
                )
                removingTarget = null
                reloadTick++
                onChanged()
                model?.showToast("trash", "已移除 Worktree")
            },
            onDismiss = { removingTarget = null },
        )
    }
}

/**
 * 安全移除 Worktree 对话框（供 SessionDetailScreen 的 WorktreeBanner 与 WorktreesManagerSheet 复用）。
 */
@Composable
fun RemoveWorktreeDialog(
    branchName: String,
    worktreePath: String,
    onRemove: suspend (deleteBranch: Boolean, force: Boolean, confirmDeliverablesLoss: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var deleteBranch by remember { mutableStateOf(false) }
    var force by remember { mutableStateOf(false) }
    var confirmDeliverablesLoss by remember { mutableStateOf(false) }
    var needsDeliverablesConfirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("移除 Worktree · $branchName？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(worktreePath, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.ink3)
                if (!error.isNullOrBlank()) {
                    Text(error!!, fontSize = 12.5.sp, color = c.danger)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { deleteBranch = !deleteBranch }) {
                    Checkbox(checked = deleteBranch, onCheckedChange = { deleteBranch = it })
                    Text("同时删除关联本地分支", fontSize = 13.5.sp, color = c.ink)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { force = !force }) {
                    Checkbox(checked = force, onCheckedChange = { force = it })
                    Text("强制移除（忽略未提交改动）", fontSize = 13.5.sp, color = c.ink)
                }
                if (needsDeliverablesConfirm) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.warningTint)
                            .clickable { confirmDeliverablesLoss = !confirmDeliverablesLoss }
                            .padding(end = 8.dp),
                    ) {
                        Checkbox(checked = confirmDeliverablesLoss, onCheckedChange = { confirmDeliverablesLoss = it })
                        Text("确认放弃未跟踪交付物并继续移除", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = c.warning)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && (!needsDeliverablesConfirm || confirmDeliverablesLoss),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            onRemove(deleteBranch, force, confirmDeliverablesLoss)
                        } catch (e: Exception) {
                            error = e.message ?: "移除 Worktree 失败"
                            if (looksLikeDeliverablesLossError(e)) {
                                needsDeliverablesConfirm = true
                            }
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(if (busy) "移除中…" else "确认移除", color = c.danger)
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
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
            .navigationBarsPadding()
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
                SquareSpinner(size = 24.dp)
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
fun WorktreeBanner(
    branchLabel: String,
    removed: Boolean,
    canRemove: Boolean,
    onRemoveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(if (removed) c.subtle else c.desk)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.AccountTree,
            contentDescription = null,
            tint = if (removed) c.ink3 else c.ok,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = if (removed) "Worktree 已移除" else "Worktree · $branchLabel",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (removed) c.ink3 else c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (canRemove) {
            Text(
                text = "移除",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.danger,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .clickable(onClick = onRemoveClick)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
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
