package app.hsocial.mobile.core

import app.hsocial.mobile.app.AppModel
import kotlinx.serialization.Serializable

@Serializable data class GitWorktreeInfo(
    val path: String, val branch: String?, val head: String?, val isMain: Boolean, val isManaged: Boolean, val dirty: Boolean,
)
@Serializable data class GitWorktreesResp(val projectId: String, val isGit: Boolean, val worktrees: List<GitWorktreeInfo>)
@Serializable data class GitCreateWorktreeResp(
    val projectId: String, val worktreePath: String, val branch: String, val head: String?, val baseBranch: String?,
)
@Serializable data class GitRemoveWorktreeResp(val ok: Boolean, val removedPath: String, val deletedBranch: String?)
private val hiddenReviewPath = Regex(
    """(?:^|/)(?:\.env(?:\.|$)|\.npmrc$|id_rsa|id_ed25519)|\.(?:pem|p12|key)$""", RegexOption.IGNORE_CASE,
)
@Serializable data class GitChangedFile(
    val path: String, val code: String, val staged: Boolean, val unstaged: Boolean, val untracked: Boolean,
    val oldPath: String? = null,
) {
    internal val reviewable get() = !untracked && !hiddenReviewPath.containsMatchIn(path)
}
@Serializable data class GitStatusResp(
    val projectId: String, val projectName: String, val isGit: Boolean, val branch: String?, val head: String?,
    val changedFiles: List<GitChangedFile>, val totalChangedCount: Int, val truncated: Boolean,
) {
    fun asReview() = GitChangesSummary(projectId, branch, changedFiles.filter { it.reviewable }.map {
        GitChangesSummary.File(it.path, it.code, it.staged, it.unstaged)
    }, truncated || changedFiles.size >= 200)
}
@Serializable data class GitCommitResp(val ok: Boolean, val sha: String?, val branch: String?, val summary: String)
@Serializable data class GitPushResp(val ok: Boolean, val branch: String?, val remote: String, val compareUrl: String? = null)
@Serializable data class GitCreatePrResp(
    val ok: Boolean, val url: String?, val fallbackUrl: String? = null, val usedGh: Boolean, val message: String? = null,
)

class GitWorktreeClient internal constructor(private val rpc: TargetRpc) {
    constructor(model: AppModel, hostId: String, viaHostId: String? = null) : this(TargetRpc(model, hostId, viaHostId))

    private suspend inline fun <reified T> request(
        action: String, projectId: String, worktreePath: String? = null,
        params: MutableMap<String, JSONValue>.() -> Unit = {},
    ): T {
        val timeout = when (action) {
            "gitPush", "gitCreatePr" -> 185.0
            "gitBranches" -> 15.0
            "gitSwitch" -> 30.0
            else -> 45.0
        }
        return rpc.call("projects.$action", buildMap {
            put("projectId", projectId.json)
            putString("worktreePath", worktreePath)
            params()
        }, timeout).decode()
    }

    suspend fun listWorktrees(projectId: String): GitWorktreesResp = request("worktrees", projectId)
    suspend fun createWorktree(
        projectId: String, branch: String? = null, baseBranch: String? = null, sessionTitle: String? = null,
    ): GitCreateWorktreeResp = request("createWorktree", projectId) {
        putString("branch", branch)
        putString("baseBranch", baseBranch)
        putString("sessionTitle", sessionTitle)
    }
    suspend fun removeWorktree(
        projectId: String, worktreePath: String, confirmed: Boolean, deleteBranch: Boolean = false,
        force: Boolean = false, confirmDeliverablesLoss: Boolean = false,
    ): GitRemoveWorktreeResp = request("removeWorktree", projectId, worktreePath) {
        put("confirmed", JSONValue.Bool(confirmed))
        put("deleteBranch", JSONValue.Bool(deleteBranch))
        put("force", JSONValue.Bool(force))
        put("confirmDeliverablesLoss", JSONValue.Bool(confirmDeliverablesLoss))
    }
    suspend fun gitStatus(projectId: String, worktreePath: String? = null): GitStatusResp =
        request("gitStatus", projectId, worktreePath)
    suspend fun gitDiff(
        projectId: String, worktreePath: String? = null, relPath: String? = null, staged: Boolean = false,
    ): GitDiffPayload = request("gitDiff", projectId, worktreePath) {
        putString("relPath", relPath)
        put("staged", JSONValue.Bool(staged))
    }
    suspend fun gitStage(
        projectId: String, worktreePath: String? = null, paths: List<String> = emptyList(), all: Boolean = false,
    ): OkResponse = index("gitStage", projectId, worktreePath, paths, all)
    suspend fun gitUnstage(
        projectId: String, worktreePath: String? = null, paths: List<String> = emptyList(), all: Boolean = false,
    ): OkResponse = index("gitUnstage", projectId, worktreePath, paths, all)

    private suspend fun index(action: String, projectId: String, path: String?, paths: List<String>, all: Boolean): OkResponse =
        request(action, projectId, path) {
            put("paths", JSONValue.from(paths))
            put("all", JSONValue.Bool(all))
        }

    // Explicit null means detached HEAD or an unborn branch. Omitting the field disables that check.
    private fun MutableMap<String, JSONValue>.approval(confirmed: Boolean, branch: String?, head: String?) {
        put("confirmed", JSONValue.Bool(confirmed))
        put("expectedBranch", branch.json)
        put("expectedHead", head.json)
    }

    suspend fun gitCommit(
        projectId: String, worktreePath: String? = null, message: String, confirmed: Boolean,
        expectedBranch: String?, expectedHead: String?,
    ): GitCommitResp = request("gitCommit", projectId, worktreePath) {
        approval(confirmed, expectedBranch, expectedHead)
        put("message", message.json)
    }
    suspend fun gitPush(
        projectId: String, worktreePath: String? = null, confirmed: Boolean, expectedBranch: String?,
        expectedHead: String?, setUpstream: Boolean = true,
    ): GitPushResp = request("gitPush", projectId, worktreePath) {
        approval(confirmed, expectedBranch, expectedHead)
        put("setUpstream", JSONValue.Bool(setUpstream))
    }
    suspend fun gitCreatePr(
        projectId: String, worktreePath: String? = null, title: String, confirmed: Boolean, expectedBranch: String?,
        expectedHead: String?, body: String = "", baseBranch: String? = null, draft: Boolean = false,
    ): GitCreatePrResp = request("gitCreatePr", projectId, worktreePath) {
        approval(confirmed, expectedBranch, expectedHead)
        put("title", title.json)
        put("body", body.json)
        putString("baseBranch", baseBranch)
        put("draft", JSONValue.Bool(draft))
    }

    suspend fun gitBranches(projectId: String, summaryOnly: Boolean = false, worktreePath: String? = null): GitBranchesState =
        request("gitBranches", projectId, worktreePath) { put("summaryOnly", JSONValue.Bool(summaryOnly)) }

    suspend fun gitSwitch(state: GitBranchesState, kind: String, name: String, worktreePath: String? = null,
        confirmed: Boolean): GitBranchesState = request("gitSwitch", state.projectId, worktreePath) {
        approval(confirmed, state.branch, state.head)
        put("kind", kind.json)
        put("name", name.json)
    }

    // mobile-link strips worktreePath from legacy gitReview. Never silently review the main checkout.
    internal suspend fun review(projectId: String, relPath: String?, staged: Boolean, worktreePath: String?): JSONValue {
        if (worktreePath != null) {
            if (gitBranches(projectId, summaryOnly = true, worktreePath = worktreePath).shareGit != true)
                throw RemoteError("restricted", "请先在执行设备的项目设置中开启 Git 差异共享")
            val status = gitStatus(projectId, worktreePath)
            if (relPath == null) return JSONValue.from(status.asReview())
            if (relPath.isEmpty() || '\\' in relPath || status.changedFiles.none {
                    it.reviewable && it.path == relPath && (if (staged) it.staged else it.unstaged)
                }) throw RemoteError("invalid_target", "该文件不在当前可查看的改动中，请刷新")
            return JSONValue.from(gitDiff(projectId, worktreePath, relPath, staged))
        }
        return rpc.call("projects.gitReview", buildMap {
            put("projectId", projectId.json)
            if (relPath != null) {
                put("relPath", relPath.json)
                put("staged", JSONValue.Bool(staged))
            }
        }, 15.0)
    }
}
