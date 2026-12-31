package app.hsocial.mobile.core

import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

@Serializable
enum class PermissionMode(val rawValue: String, val label: String, val shortLabel: String, val icon: String, val detail: String) {
    readonly("readonly", "只读分析", "只读", "lock", "只允许读取类命令，所有写入动作一律拦截"),
    @SerialName("confirm_writes") confirmWrites("confirm_writes", "写入确认", "确认写入", "checkmark.shield", "按 Agent 的权限规则审批文件修改、命令或发布操作"),
    full("full", "完全访问", "完全访问", "bolt.shield", "不再逐条确认，直接修改文件和运行命令");

    val id get() = rawValue
    val rank get() = ordinal
    fun capped(limit: PermissionMode) = minOf(this, limit)
    companion object {
        fun from(raw: String?) = entries.firstOrNull { it.rawValue == raw }
        fun tighter(a: String?, b: String?) = (from(a) ?: readonly).capped(from(b) ?: readonly)
    }
}

@Serializable enum class SessionTone { waiting, running, failed, idle }

@Serializable(with = EntryKind.Serializer::class)
enum class EntryKind {
    user, thought, assistant, error, tool, permission, question, unknown;
    object Serializer : KSerializer<EntryKind> {
        override val descriptor = PrimitiveSerialDescriptor("EntryKind", PrimitiveKind.STRING)
        override fun serialize(encoder: Encoder, value: EntryKind) = encoder.encodeString(value.name)
        override fun deserialize(decoder: Decoder): EntryKind {
            val name = decoder.decodeString()
            return entries.firstOrNull { it.name == name } ?: unknown
        }
    }
}

class PromptAttempt {
    private var last: Map<String, JSONValue>? = null
    private var requestId = ""
    fun prepare(payload: Map<String, JSONValue>): Map<String, JSONValue> {
        if (payload != last) {
            last = payload.toMap()
            requestId = UUID.randomUUID().toString().uppercase()
        }
        return Prepared(payload + ("clientRequestId" to JSONValue.Str(requestId)))
    }

    // Keep the receipt with the submitted map, never in a process-wide registry. A delayed
    // success from a previous edit must not clear the retry ID of the current draft.
    internal inner class Prepared(params: Map<String, JSONValue>) : AbstractMap<String, JSONValue>() {
        override val entries = params.entries
        fun acknowledge() {
            if (get("clientRequestId")?.string == requestId) last = null
        }
    }
}

data class QuestionDraft(var picked: List<String> = emptyList(), var custom: String = "", var flag: Boolean? = null) {
    constructor(q: AgentQuestion) : this() {
        val preset = q.defaultValue
        when (q.kind) {
            "single", "multi" -> {
                val ids = preset?.array?.mapNotNull { it.string } ?: listOfNotNull(preset?.string)
                picked = ids.filter { id -> q.choices.any { it.id == id } }.ifEmpty {
                    q.choices.filter { it.recommended == true }.map { it.id }
                }
                if (q.kind == "single") picked = picked.take(1)
            }
            "boolean" -> flag = preset?.bool ?: true
            else -> custom = preset?.string.orEmpty()
        }
    }
    private val text get() = custom.trim()
    fun toggle(id: String, q: AgentQuestion) {
        picked = if (q.kind == "multi") {
            if (id in picked) picked - id else picked + id
        } else if (picked == listOf(id)) emptyList() else listOf(id)
    }
    fun answer(q: AgentQuestion): JSONValue? = when (q.kind) {
        "multi" -> {
            val all = q.choices.map { it.id }.filter { it in picked } + listOfNotNull(text.takeIf(String::isNotEmpty))
            all.takeIf { it.isNotEmpty() }?.let { JSONValue.Array(it.map(JSONValue::Str)) }
        }
        "single" -> picked.firstOrNull()?.let { JSONValue.Str(if (text.isEmpty()) it else "$it ($text)") }
            ?: text.takeIf(String::isNotEmpty)?.let(JSONValue::Str)
        "boolean" -> flag?.let(JSONValue::Bool)
        "number" -> text.toDoubleOrNull()?.takeIf(Double::isFinite)?.let { JSONValue.Number(it) }
        else -> text.takeIf(String::isNotEmpty)?.let(JSONValue::Str)
    }
    fun isReady(q: AgentQuestion) = answer(q) != null || (q.required == false && (q.kind != "number" || text.isEmpty()))
}

data class PlanProgress(val done: Int, val total: Int, val current: String?)
private fun progress(plan: JSONValue?): PlanProgress? {
    val steps = plan?.get("entries")?.array?.takeIf { it.isNotEmpty() } ?: return null
    return PlanProgress(steps.count { it["status"]?.string == "completed" }, steps.size,
        steps.firstOrNull { it["status"]?.string == "in_progress" }?.get("content")?.string)
}
private val sessionOrder = compareBy<SessionDigest> { if (it.needsYou) 0 else if (it.running) 1 else 2 }.thenByDescending { it.updatedAt }

@Serializable
data class EffortOption(
    val id: String,
    val label: String,
    val description: String? = null,
)

@Serializable
data class AgentModel(
    val id: String,
    val name: String,
    val description: String? = null,
    val efforts: List<String>? = null,
    val effortOptions: List<EffortOption>? = null,
    val defaultEffort: String? = null,
)

@Serializable
data class AgentCapabilities(
    val attachments: String? = null,
    val mcp: String? = null,
    val delegation: String? = null,
    val steering: String? = null,
    val resume: String? = null,
    val reasoning: String? = null,
) {
    val summary get() = listOf(attachments to "文件引用", delegation to "委派任务", steering to "实时追问", resume to "恢复上下文", reasoning to "思考强度")
        .filter { it.first == "supported" }.joinToString(" · ") { it.second }
}

@Serializable
data class AgentPrefs(
    val followUp: String? = null,
    val modelId: String? = null,
    val effort: String? = null,
)

@Serializable
data class AgentInfo(
    val capabilities: AgentCapabilities? = null,
    var prefs: AgentPrefs? = null,
    val id: String,
    val name: String,
    val vendor: String? = null,
    val badge: String? = null,
    val accent: String? = null,
    val installed: Boolean,
    val models: List<AgentModel>,
    val defaultModel: String,
    val efforts: List<String>? = null,
    val defaultEffort: String? = null,
    var installedVersion: String? = null,
    var latestVersion: String? = null,
    var updateAvailable: Boolean? = null,
    var supportsAutoInstall: Boolean? = null,
    var supportsAutoUpdate: Boolean? = null,
) {
    fun model(id: String?) = models.firstOrNull { it.id == id } ?: models.firstOrNull { it.id == defaultModel } ?: models.firstOrNull()
}

@Serializable
data class AgentsResponse(
    var agentSettings: Settings? = null,
    val agents: List<AgentInfo>,
    val defaultAgent: String,
) {
    @Serializable
    data class Settings(
        val autoUpdateEnabled: Boolean,
    )

    val installed get() = agents.filter { it.installed }
    val preferred get() = installed.let { list -> list.firstOrNull { it.id == defaultAgent } ?: list.firstOrNull() }
}

@Serializable
data class ExecutionWorkspace(
    val projects: List<Project>,
    val agentId: String,
    val projectId: String? = null,
    val mcpServers: List<Tool>,
    val skills: List<Tool>,
) {
    @Serializable
    data class Project(
        val id: String,
        val name: String,
        val isGit: Boolean? = null,
        val branch: String? = null,
        val exists: Boolean? = null,
        val shareExports: Boolean? = null,
    )

    @Serializable
    data class Tool(
        val id: String,
        val name: String,
    )
}

data class SessionTreeNode(
    val session: SessionDigest,
    val children: List<SessionTreeNode>,
    val descendantCount: Int,
) {
    val id get() = session.id
    val hasChildren get() = children.isNotEmpty()
    val anyDescendantRunning: Boolean get() = children.any { it.session.running || it.anyDescendantRunning }
    val anyDescendantNeedsYou: Boolean get() = children.any { it.session.needsYou || it.anyDescendantNeedsYou }
}

data class ConversationFolder(
    val projectId: String? = null,
    val name: String,
    val branch: String? = null,
    val available: Boolean,
    val sessions: List<SessionDigest>,
) {
    val id get() = projectId.orEmpty()
    val waitingCount get() = sessions.count { it.needsYou }
    val runningCount get() = sessions.count { it.running && !it.needsYou }
    val sessionTree get() = buildSessionTree(sessions)

    companion object {
        fun buildSessionTree(list: List<SessionDigest>): List<SessionTreeNode> {
            val byId = list.associateBy { it.id }
            val (children, roots) = list.partition {
                val parent = it.parentSessionId
                !parent.isNullOrEmpty() && parent != it.id && parent in byId
            }
            val grouped = children.groupBy { it.parentSessionId }
            val visited = mutableSetOf<String>()
            fun build(session: SessionDigest, depth: Int): SessionTreeNode? {
                if (!visited.add(session.id)) return null
                val nodes = if (depth < 4) grouped[session.id].orEmpty().mapNotNull { build(it, depth + 1) } else emptyList()
                return SessionTreeNode(session, nodes, nodes.sumOf { 1 + it.descendantCount })
            }
            // Cycles and children beyond the depth cap become additional roots.
            return (roots + list).mapNotNull { build(it, 0) }
        }
        fun group(projects: List<ExecutionWorkspace.Project>?, sessions: List<SessionDigest>): List<ConversationFolder> {
            val grouped = sessions.groupBy { it.projectId.orEmpty() }
            fun sorted(key: String) = grouped[key].orEmpty().sortedWith(sessionOrder)
            val folders = projects.orEmpty().map {
                ConversationFolder(it.id, it.name, if (it.isGit == true) it.branch else null, it.exists != false, sorted(it.id))
            }
            val known = folders.map { it.id }.toSet()
            val orphans = grouped.keys.filter { it.isNotEmpty() && it !in known }.map { key ->
                ConversationFolder(key, grouped[key]?.firstNotNullOfOrNull { it.projectName } ?: "已移除的文件夹",
                    null, projects == null, sorted(key))
            }.sortedWith(compareBy({ it.name }, { it.id }))
            return folders + orphans + ConversationFolder(null, "未归入文件夹", null, true, sorted(""))
        }
    }
}

data class ScheduledSessionGroup(
    val id: String,
    val title: String,
    val scheduleId: String? = null,
    val sessions: List<SessionDigest>,
) {
    val waitingCount get() = sessions.count { it.needsYou }
    val runningCount get() = sessions.count { it.running && !it.needsYou }
    val latestUpdatedAt get() = sessions.maxOfOrNull { it.updatedAt }.orEmpty()
    val sessionTree get() = ConversationFolder.buildSessionTree(sessions)
    companion object {
        fun group(sessions: List<SessionDigest>): List<ScheduledSessionGroup> {
            val byId = sessions.associateBy { it.id }
            fun root(s: SessionDigest): SessionDigest {
                var current = s
                val visited = mutableSetOf(s.id)
                while (true) {
                    val id = current.parentSessionId ?: break
                    if (id.isEmpty() || !visited.add(id)) break
                    current = byId[id] ?: break
                }
                return current
            }
            return sessions.groupBy { root(it).scheduleGroupKey }.map { (key, list) ->
                val sorted = list.sortedWith(sessionOrder)
                val anchor = sorted.firstOrNull { !it.isSubagent } ?: sorted.first()
                ScheduledSessionGroup(key, anchor.scheduleGroupTitle,
                    sorted.firstNotNullOfOrNull { it.scheduleId?.takeIf(String::isNotEmpty) }, sorted)
            }.sortedWith(compareByDescending<ScheduledSessionGroup> { it.waitingCount }
                .thenByDescending { it.runningCount }.thenByDescending { it.latestUpdatedAt })
        }
    }
}

@Serializable
data class PromptResponse(
    val sessionId: String,
    var queued: Boolean? = null,
    var steered: Boolean? = null,
    var queueReason: String? = null,
)

@Serializable
data class QueueActionResponse(
    val ok: Boolean,
    var action: String? = null,
    var steered: Boolean? = null,
    var promoted: Boolean? = null,
    var started: Boolean? = null,
    var interrupted: Boolean? = null,
    var reason: String? = null,
    var queuedPrompts: List<QueuedPrompt>? = null,
)

@Serializable
data class PendingPermission(
    val id: String,
    val command: String,
    val at: String,
    val destructive: Boolean? = null,
    var onceOnly: Boolean? = null,
) {
    val approvalTitle get() = if (onceOnly == true) "请确认本次操作" else "Agent 请求确认操作"
    fun accepts(decision: String) = decision == "reject" || decision == "allow_once" || (decision == "allow_always" && onceOnly != true)
}

@Serializable
data class SessionDigest(
    val id: String,
    var title: String,
    var agentId: String,
    var modelId: String,
    var effort: String? = null,
    var permissionMode: PermissionMode? = null,
    var projectId: String? = null,
    var projectName: String? = null,
    val createdAt: String,
    var updatedAt: String,
    var entryCount: Double? = null,
    var running: Boolean,
    var tone: SessionTone,
    var line: String,
    var toolCount: Double? = null,
    var pending: List<PendingPermission>,
    var questionCount: Int? = null,
    var origin: String? = null,
    var scheduleId: String? = null,
    var scheduleName: String? = null,
    var plan: JSONValue? = null,
    var parentSessionId: String? = null,
    var delegateRole: String? = null,
    var remoteOrigin: RemoteOriginRef? = null,
    var activeCollab: ActiveCollabSummary? = null,
    val archived: Boolean = false,
    val failed: Boolean = false,
    val pendingCount: Int = 0,
    var worktreePath: String? = null,
    var worktreeBranch: String? = null,
    var worktreeRemoved: Boolean? = null,
) {
    val openQuestions get() = questionCount ?: 0
    val needsYou get() = pending.isNotEmpty() || openQuestions > 0
    val isScheduled get() = origin == "schedule" || !scheduleId.isNullOrBlank() || hasScheduledTitlePrefix(title)
    val isSubagent get() = !parentSessionId.isNullOrEmpty()
    val planProgress get() = progress(plan)
    val scheduleGroupKey: String get() {
        scheduleId?.trim()?.takeIf(String::isNotEmpty)?.let { return "id:$it" }
        scheduleName?.trim()?.takeIf(String::isNotEmpty)?.let { return "name:$it" }
        val cleaned = strippedScheduleTitle(title)
        return if (cleaned.isEmpty()) "unnamed" else "title:$cleaned"
    }
    val scheduleGroupTitle get() = scheduleName?.trim()?.takeIf(String::isNotEmpty) ?: strippedScheduleTitle(title).ifEmpty { "定时任务" }

    data class Partition(val normal: List<SessionDigest>, val scheduled: List<SessionDigest>)
    companion object {
        fun hasScheduledTitlePrefix(raw: String): Boolean {
            val s = raw.trim()
            fun matches(text: String) = listOf("[定时]", "[定时诊断]", "[定时：", "[定时:").any { text.startsWith(it) }
            return matches(s) || (s.startsWith('[') && ']' in s && matches(s.substringAfter(']').trim(' ', '\t')))
        }
        fun strippedScheduleTitle(raw: String): String {
            var s = raw.trim()
            if (s.startsWith('[') && !s.startsWith("[定时") && ']' in s) {
                val rest = s.substringAfter(']').trim(' ', '\t')
                if (rest.startsWith("[定时")) s = rest
            }
            for (marker in listOf("[定时诊断：", "[定时诊断:", "[定时：", "[定时:")) {
                if (s.startsWith(marker) && ']' in s) {
                    val name = s.substring(marker.length, s.indexOf(']')).trim()
                    if (name.isNotEmpty()) return name
                }
            }
            for (marker in listOf("[定时诊断]", "[定时]")) if (s.startsWith(marker)) return s.removePrefix(marker).trim(' ', '\t')
            return s
        }
        fun partitionBySchedule(sessions: List<SessionDigest>): Partition {
            val byId = sessions.associateBy { it.id }
            val memo = mutableMapOf<String, Boolean>()
            fun scheduled(s: SessionDigest): Boolean {
                val visited = mutableSetOf<String>()
                var current = s
                while (visited.add(current.id)) {
                    val found = memo[current.id] ?: current.isScheduled.takeIf { it }
                    if (found != null) {
                        visited.forEach { memo[it] = found }
                        return found
                    }
                    val id = current.parentSessionId?.takeIf(String::isNotEmpty) ?: break
                    current = byId[id] ?: break
                }
                visited.forEach { memo[it] = false }
                return false
            }
            val (scheduled, normal) = sessions.partition(::scheduled)
            return Partition(normal, scheduled)
        }
        fun buildSessionTree(sessions: List<SessionDigest>) = ConversationFolder.buildSessionTree(sessions)
    }
}

@Serializable
data class MobileSessionsResponse(
    val epoch: String? = null,
    val seq: Int? = null,
    val sessions: List<SessionDigest>,
)

@Serializable
data class OkResponse(
    val ok: Boolean,
)

@Serializable
data class RunRoutineResponse(
    val started: Boolean? = null,
    val alreadyRunning: Boolean? = null,
    val routineId: String? = null,
)

@Serializable
data class QueuedPrompt(
    val id: String,
    val text: String,
    val at: String,
    var deliveryUncertain: Boolean? = null,
)

@Serializable
data class AgentQuestion(
    val id: String,
    var header: String? = null,
    var prompt: String? = null,
    val kind: String,
    var required: Boolean? = null,
    var allowOther: Boolean? = null,
    var isSecret: Boolean? = null,
    var options: List<Option>? = null,
    var defaultValue: JSONValue? = null,
) {
    @Serializable
    data class Option(
        val id: String,
        val label: String,
        var description: String? = null,
        var recommended: Boolean? = null,
    )

    val choices get() = options.orEmpty()
    val isChoice get() = kind == "single" || kind == "multi"
    val acceptsCustom get() = isChoice && allowOther != false
}

@Serializable
data class CollabHostRef(
    val hostId: String,
    val hostName: String,
    val platform: String? = null,
    val headless: Boolean? = null,
) {
    val isServer get() = headless == true || platform.equals("linux", ignoreCase = true)
    val isMac get() = platform.equals("darwin", ignoreCase = true) || platform.equals("macos", ignoreCase = true)
}

@Serializable
data class CollabTargetRef(
    val sessionId: String,
    val title: String,
    val agentId: String? = null,
    val hostId: String? = null,
    val hostName: String? = null,
)

@Serializable
data class CollabMeta(
    val id: String,
    val scope: String,
    val action: String,
    val direction: String,
    val status: String,
    val sourceHost: CollabHostRef,
    val targetHost: CollabHostRef? = null,
    val sourceAgentId: String? = null,
    val targetAgentId: String? = null,
    val targetModelId: String? = null,
    val targetSessionId: String? = null,
    val targetTitle: String? = null,
    val role: String? = null,
    val summary: String? = null,
    val targets: List<CollabTargetRef>? = null,
    val startedAt: String,
    val finishedAt: String? = null,
    val durationMs: Double? = null,
    val error: String? = null,
    val toolEntryId: String? = null,
    val native: Boolean? = null,
    val targetEffort: String? = null,
    val dispatchAccepted: Boolean? = null,
    val targetStatus: String? = null,
) {
    val isDevice get() = scope == "device"
    val isRunning get() = status == "running"
    val isError get() = status == "error"
    val isRichAction get() = action in setOf(
        "start_session", "send_message", "get_session", "watch_sessions",
        "stop_session", "archive_session", "send_attachment", "schedule", "connect_provider",
    )
    val isSessionAction get() = action in setOf("start_session", "send_message", "get_session", "stop_session")

    val actionLabel: String get() {
        val hostLabel = targetHost?.hostName ?: "远端设备"
        if (isError) return if (isDevice) "与「$hostLabel」协作未完成" else "子智能体协作未完成"
        return when (action) {
            "start_session" -> if (isDevice) {
                if (isRunning) "正在向「$hostLabel」派发任务" else "已在「$hostLabel」执行任务"
            } else {
                if (isRunning) "正在委派子智能体执行" else "子智能体已完成协作"
            }
            "send_message" -> if (isDevice) {
                if (isRunning) "正在向「$hostLabel」发送协作消息" else "已与「$hostLabel」完成消息交互"
            } else {
                if (isRunning) "正在向子智能体发送指令" else "已与子智能体完成接力"
            }
            "get_session" -> if (isDevice) {
                if (isRunning) "正在接收「$hostLabel」执行结果" else "已接收「$hostLabel」执行结果"
            } else {
                if (isRunning) "正在等待子智能体回报" else "已收回子智能体结论"
            }
            "watch_sessions" -> "已挂载子智能体完成后自动继续"
            "stop_session" -> if (isDevice) "已停止「$hostLabel」上的会话" else "已停止子智能体会话"
            "archive_session" -> if (isDevice) "已归档「$hostLabel」上的会话" else "已归档子智能体会话"
            "send_attachment" -> if (isRunning) "正在向「$hostLabel」跨设备传输文件" else "已传输文件到「$hostLabel」"
            "schedule" -> if (isRunning) "正在「$hostLabel」配置定时任务" else "已在「$hostLabel」同步定时任务"
            "connect_provider" -> if (isRunning) "正在为「$hostLabel」配置模型供应商" else "已为「$hostLabel」配置模型供应商"
            "list_targets" -> if (isRunning) "正在探测在线配对设备" else "已确认在线配对设备"
            "list_agents" -> if (isDevice) {
                if (isRunning) "正在查询「$hostLabel」可用智能体" else "已获取「$hostLabel」可用智能体"
            } else "已查看可用智能体"
            "list_workspace" -> if (isDevice) {
                if (isRunning) "正在查看「$hostLabel」项目与工具" else "已读取「$hostLabel」项目与工具"
            } else "已查看本地工作区"
            "list_sessions" -> if (isDevice) {
                if (isRunning) "正在获取「$hostLabel」会话列表" else "已获取「$hostLabel」会话列表"
            } else "已查看会话列表"
            else -> if (isDevice) "跨设备协作" else "子智能体协作"
        }
    }

    val formattedDuration: String? get() {
        val ms = durationMs ?: return null
        if (ms < 500.0) return null
        if (ms < 10_000.0) return String.format(java.util.Locale.US, "%.1fs", ms / 1000.0)
        val sec = (ms / 1000.0).toInt()
        return if (sec < 60) "${sec}s" else "${sec / 60}分${sec % 60}秒"
    }

    companion object {
        fun shortAgentName(agentId: String?): String = when (agentId?.trim()?.lowercase()) {
            "codex" -> "Codex"
            "claude", "claude-code" -> "Claude"
            "antigravity" -> "Antigravity"
            "gemini" -> "Gemini"
            "kimi" -> "Kimi"
            "opencode" -> "OpenCode"
            "qwen" -> "Qwen"
            else -> agentId?.takeIf(String::isNotBlank)?.take(18) ?: "Agent"
        }
    }
}

@Serializable
data class RemoteOriginRef(
    val hostId: String,
    val hostName: String,
    val platform: String? = null,
    val headless: Boolean? = null,
    val sessionId: String? = null,
    val sessionTitle: String? = null,
    val agentId: String? = null,
    val collabId: String? = null,
) {
    val isServer get() = headless == true || platform.equals("linux", ignoreCase = true)
    val isMac get() = platform.equals("darwin", ignoreCase = true) || platform.equals("macos", ignoreCase = true)
}

@Serializable
data class ActiveCollabSummary(
    val id: String,
    val scope: String,
    val action: String,
    val direction: String,
    val targetHostId: String? = null,
    val targetHostName: String? = null,
    val targetPlatform: String? = null,
    val targetAgentId: String? = null,
    val targetSessionId: String? = null,
    val targetTitle: String? = null,
    val role: String? = null,
    val startedAt: String,
) {
    val liveLine: String get() {
        val who = if (scope == "agent") "子智能体" else targetHostName?.takeIf(String::isNotBlank)?.let { "「$it」" } ?: "其他设备"
        if (action == "send_attachment") return "正在向${who}发送文件"
        if (action == "list_targets") return "正在查看在线设备"
        val label = role?.takeIf(String::isNotBlank) ?: targetTitle?.takeIf(String::isNotBlank) ?: ""
        return "正在与${who}协作" + if (label.isEmpty()) "" else " · $label"
    }
}

@Serializable
data class SessionEntry(
    val id: String,
    var attachments: List<Attachment>? = null,
    var localOnly: Boolean? = null,
    var onceOnly: Boolean? = null,
    var streaming: Boolean? = null,
    var auto: String? = null,
    val kind: EntryKind,
    val at: String,
    val text: String? = null,
    val toolCallId: String? = null,
    val title: String? = null,
    val command: String? = null,
    var status: String? = null,
    val output: String? = null,
    val durationMs: Double? = null,
    val datasetIds: List<String>? = null,
    val collab: CollabMeta? = null,
    var message: String? = null,
    var questions: List<AgentQuestion>? = null,
    var answers: Map<String, JSONValue>? = null,
) {
    @Serializable
    data class Attachment(
        val id: String,
        val name: String,
    )

    fun answerText(q: AgentQuestion): String? {
        fun label(v: String) = q.choices.firstOrNull { it.id == v }?.label ?: v
        return when (val answer = answers?.get(q.id)) {
            is JSONValue.Array -> answer.values.mapNotNull { it.string }.joinToString("、", transform = ::label)
            is JSONValue.Bool -> if (answer.value) "是" else "否"
            else -> answer?.string?.let(::label)
        }
    }
}

@Serializable
data class AgentRetry(
    val attempt: Int,
    val status: Int? = null,
) {
    val label get() = "模型服务暂时不可用${status?.let { "（HTTP $it）" }.orEmpty()}，第 $attempt 次重试中。可停止后切换模型。"
}

@Serializable
data class SessionArtifact(
    val id: String,
    val title: String,
    val kind: String,
    val relPath: String,
    val projectId: String? = null,
    val createdAt: Double? = null,
    val updatedAt: Double? = null,
)

@Serializable
data class SessionWatch(
    val at: String? = null,
    val prompt: String? = null,
    val sessions: List<WatchedSession>,
) {
    @Serializable
    data class WatchedSession(
        val id: String,
        val title: String,
    )
}

@Serializable
data class SessionDetail(
    val id: String,
    var title: String,
    var agentId: String,
    var modelId: String,
    var effort: String? = null,
    var permissionMode: PermissionMode? = null,
    var projectId: String? = null,
    var projectName: String? = null,
    val createdAt: String,
    var updatedAt: String,
    var entries: List<SessionEntry>,
    var retry: AgentRetry? = null,
    var queuedPrompts: List<QueuedPrompt>? = null,
    var mcpServerIds: List<String>? = null,
    var usage: JSONValue? = null,
    var plan: JSONValue? = null,
    var origin: String? = null,
    var scheduleId: String? = null,
    var scheduleName: String? = null,
    var scheduleRunId: String? = null,
    var artifacts: List<SessionArtifact>? = null,
    var parentSessionId: String? = null,
    var delegateRole: String? = null,
    var watch: SessionWatch? = null,
    var collabs: List<CollabMeta>? = null,
    var remoteOrigin: RemoteOriginRef? = null,
    val archived: Boolean = false,
    val pinned: Boolean = false,
    var worktreePath: String? = null,
    var worktreeBranch: String? = null,
    var worktreeRemoved: Boolean? = null,
) {
    val activeCollab: ActiveCollabSummary?
        get() = collabs?.lastOrNull { it.isRunning }?.let { c ->
            ActiveCollabSummary(
                id = c.id,
                scope = c.scope,
                action = c.action,
                direction = c.direction,
                targetHostId = c.targetHost?.hostId,
                targetHostName = c.targetHost?.hostName,
                targetPlatform = c.targetHost?.platform,
                targetAgentId = c.targetAgentId,
                targetSessionId = c.targetSessionId,
                targetTitle = c.targetTitle,
                role = c.role,
                startedAt = c.startedAt,
            )
        }
    data class PlanStep(
        val index: Int,
        val content: String,
        val status: String,
    ) {
        val id get() = "$index-$content"
    }

    val planSteps get() = plan?.get("entries")?.array.orEmpty().mapIndexedNotNull { idx, item ->
        val content = item["content"]?.string?.takeIf(String::isNotEmpty) ?: return@mapIndexedNotNull null
        PlanStep(idx, content, item["status"]?.string ?: "pending")
    }
    val contextFraction: Double? get() {
        val used = usage?.get("contextUsed")?.double ?: return null
        val size = usage?.get("contextSize")?.double ?: return null
        return if (size > 0 && used >= 0) minOf(1.0, used / size) else null
    }
    val planProgress get() = progress(plan)
    val pendingQuestions get() = entries.filter { it.kind == EntryKind.question && it.status == "pending" && !it.questions.isNullOrEmpty() }
    val pendingPermissions get() = entries.filter { it.kind == EntryKind.permission && it.status == "pending" && it.localOnly != true }
}

@Serializable
data class SessionResponse(
    val session: SessionDetail? = null,
    val running: Boolean? = null,
)

data class NeedsYouItem(
    val hostId: String,
    val viaHostId: String? = null,
    val viaHostName: String? = null,
    val hostName: String,
    val hostPlatform: String,
    val sessionId: String,
    val sessionTitle: String,
    val agentId: String,
    val permission: PendingPermission,
    val questionCount: Int = 0,
) {
    val id get() = "$hostId:${permission.id}"
    val isQuestion get() = questionCount > 0
    val isDestructive get() = permission.destructive == true
    val fitsQuickApproval get() = permission.command.trim().let {
        !isQuestion && !isDestructive && it.isNotEmpty() && it.codePointCount(0, it.length) <= 80 && '\n' !in it
    }
    val commandHeadline get() = when {
        questionCount == 1 -> "有一个问题等你回答"
        isQuestion -> "有 $questionCount 个问题等你回答"
        else -> permission.command.trim().ifEmpty { permission.approvalTitle }
    }
    companion object {
        fun all(s: SessionDigest, hostId: String, viaHostId: String? = null, viaHostName: String? = null,
                hostName: String, hostPlatform: String): List<NeedsYouItem> {
            fun item(p: PendingPermission, questions: Int = 0) = NeedsYouItem(hostId, viaHostId, viaHostName, hostName,
                hostPlatform, s.id, s.title.ifEmpty { "未命名对话" }, s.agentId, p, questions)
            val items = s.pending.map { item(it) }
            return if (s.openQuestions > 0) items + item(PendingPermission("question:${s.id}", "", s.updatedAt), s.openQuestions) else items
        }
    }
}

data class AnsweredItem(
    val id: String,
    val hostId: String,
    val viaHostId: String? = null,
    val hostName: String,
    val sessionId: String,
    val sessionTitle: String,
    val agentId: String,
    val command: String,
    val decision: String,
    val answeredAt: Instant,
) {
    val outcomeLabel get() = when (decision) {
        "allow_once" -> "已允许一次"
        "allow_always" -> "本对话始终允许"
        else -> "已拒绝"
    }
    val approved get() = decision != "reject"
}

@Serializable
data class MeshPeerSystemInfo(
    val cpuCount: Double? = null,
    val cpuLoad1m: Double? = null,
    val memoryTotalMb: Double? = null,
    val memoryFreeMb: Double? = null,
    val memoryUsedPct: Double? = null,
    val uptimeSec: Double? = null,
    val cpuPercent: Double? = null,
)

@Serializable
data class MeshPeerAgentSummary(
    val id: String,
    val name: String? = null,
    val installed: Boolean? = null,
)

@Serializable
data class MeshPeerInfo(
    val hostId: String,
    val name: String,
    val platform: String? = null,
    val arch: String? = null,
    val version: String? = null,
    val headless: Boolean? = null,
    val online: Boolean,
    val revoked: Boolean? = null,
    val viaReverseTunnel: Boolean? = null,
    val transport: String? = null,
    val latencyMs: Double? = null,
    val grant: String? = null,
    val system: MeshPeerSystemInfo? = null,
    val agents: List<MeshPeerAgentSummary>? = null,
    val sessionCount: Double? = null,
    val activeSessionCount: Double? = null,
    val routineCount: Double? = null,
    var direct: DirectRoute? = null,
    val deviceId: String? = null,
) {
    @Serializable
    data class DirectRoute(
        val hostStatic: String,
        val addresses: List<String>? = null,
        val relays: List<String>? = null,
    )

    val id get() = hostId
    val safePlatform get() = platform ?: "unknown"
    val isLinuxNode get() = safePlatform.equals("linux", true)
}

@Serializable
data class MobilePeersListResponse(
    val peers: List<MeshPeerInfo>,
    val allowPeerMesh: Boolean? = null,
)

data class ControlTarget(
    val hostId: String,
    val viaHostId: String? = null,
    val viaHostName: String? = null,
    val name: String,
    val platform: String,
    val headless: Boolean,
    val online: Boolean,
    val usable: Boolean,
    val transportLabel: String,
    var latencyMs: Int? = null,
    val grant: String? = null,
    val sessionCount: Int,
    val runningCount: Int,
    val pendingCount: Int,
) {
    val id get() = viaHostId?.let { "$it->$hostId" } ?: hostId
    val ceiling get() = PermissionMode.from(grant) ?: PermissionMode.readonly
    val canConfirmWrites get() = ceiling != PermissionMode.readonly
    val hasFullAccess get() = ceiling == PermissionMode.full
    val allowedPermissions get() = PermissionMode.entries.filter { it.rank <= ceiling.rank }
    fun mobilePermission(mode: PermissionMode?) = (mode ?: PermissionMode.readonly).capped(ceiling)
    val isProxied get() = viaHostId != null
    val isLinuxNode get() = platform.equals("linux", true)
    val hostsAssistants get() = headless || isLinuxNode
    val routeCaption get() = viaHostName?.let { if (online) "经 $it 转发" else "经 $it · 离线" } ?: transportLabel
    companion object {
        fun preferredRoutes(routes: List<ControlTarget>): List<ControlTarget> {
            val best = linkedMapOf<String, ControlTarget>()
            for (target in routes) {
                val old = best[target.hostId]
                if (old == null || (if (target.usable != old.usable) target.usable else old.isProxied && !target.isProxied)) {
                    best[target.hostId] = target
                }
            }
            return best.values.toList()
        }
    }
}

@Serializable
data class RemoteFileMeta(
    val id: String,
    val name: String,
    var projectName: String? = null,
    val relPath: String,
    val ext: String,
    val kind: String,
    val mime: String,
    val size: Double,
    val updatedAt: String,
) {
    companion object {
        fun target(path: String, projectId: String?, sessionId: String? = null, fullAccess: Boolean = false): String {
            val clean = path.removePrefix("./")
            if (projectId != null && clean.startsWith("exports/")) return "project-exports/$projectId/${clean.removePrefix("exports/")}"
            if (!fullAccess || clean.startsWith("exports/") || clean.startsWith("project-exports/") ||
                (projectId != null && clean.startsWith("workspace/"))) return path
            val absolute = clean.startsWith('/') || clean.startsWith("~/") || clean.getOrNull(1) == ':'
            if (projectId != null && !absolute) return "project-files/$projectId/$clean"
            return sessionId?.let { "session-files/$it/$clean" } ?: path
        }
        fun isAgentFile(target: String) = target.startsWith("project-files/") || target.startsWith("session-files/")
    }
    val sizeText get() = when {
        size >= 1048576 -> "%.1f MB".format(Locale.ROOT, size / 1048576)
        size >= 1024 -> "%.1f KB".format(Locale.ROOT, size / 1024)
        else -> "${size.toLong()} B"
    }
    val kindLabel get() = when (kind) {
        "markdown" -> "报告"
        "html" -> "网页报告"
        "pdf" -> "PDF"
        "pptx" -> "演示文稿"
        "docx" -> "Word"
        "xlsx" -> "Excel"
        "csv" -> "表格"
        "svg" -> "矢量图"
        "image" -> "图片"
        "json" -> "JSON"
        else -> "文档"
    }
    val iconName get() = when (kind) {
        "markdown" -> "doc.richtext"
        "html" -> "globe"
        "pdf" -> "doc.text.fill"
        "pptx" -> "rectangle.on.rectangle.angled"
        "docx" -> "doc.append"
        "xlsx", "csv" -> "tablecells"
        "svg", "image" -> "photo"
        "json" -> "curlybraces"
        else -> "doc.plaintext"
    }
}

@Serializable
data class RemoteFilesResponse(
    val files: List<RemoteFileMeta>,
)

@Serializable
data class XlsxSheetData(
    val name: String,
    val rows: List<List<String>>,
    val totalRows: Int? = null,
    val truncated: Boolean? = null,
) {
    val id get() = name
}

@Serializable
data class PresentationSlide(
    val index: Int,
    val title: String,
    val bullets: List<String>,
    val notes: String? = null,
) {
    val id get() = index
}

@Serializable
data class RemoteFilePayload(
    val slides: List<PresentationSlide>? = null,
    val totalSlides: Int? = null,
    val file: RemoteFileMeta,
    val encoding: String,
    val text: String? = null,
    val base64: String? = null,
    val sheets: List<XlsxSheetData>? = null,
    val truncated: Boolean? = null,
)

data class AggregatedFileItem(
    val hostId: String,
    val viaHostId: String? = null,
    val viaHostName: String? = null,
    val hostName: String,
    val hostPlatform: String,
    val file: RemoteFileMeta,
) {
    val id get() = "$hostId:${viaHostId ?: "direct"}:${file.relPath}"
}

@Serializable
data class BotRateLimits(
    val maxActionsPerHour: Int,
    val maxActionsPerDay: Int,
    val cooldownSec: Int,
)

@Serializable
data class BotCircuitBreaker(
    val tripped: Boolean,
    val reason: String? = null,
    val trippedAt: String? = null,
)

@Serializable
data class BotMemoryItem(
    val id: String,
    val text: String,
    val category: String,
    val createdAt: String,
) {
    val categoryLabel get() = when (category) {
        "style" -> "人设风格"
        "lead" -> "客户线索"
        "rule" -> "运营规则"
        else -> "业务事实"
    }
}

@Serializable
data class BotNotice(
    val id: String,
    val kind: String,
    val title: String,
    val summary: String,
    val sessionId: String? = null,
    val targetHostId: String? = null,
    val datasetId: String? = null,
    val artifacts: List<String>? = null,
    val createdAt: String,
)

@Serializable
data class BotWorkLedgerItem(
    val id: String,
    val kind: String,
    val status: String,
    val prompt: String,
    val summary: String,
    val targetHostId: String,
    val targetHostName: String,
    val sessionId: String? = null,
    val fromBotHandle: String? = null,
    val permissionMode: String? = null,
    val artifacts: List<String>? = null,
    val datasetId: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val finishedAt: String? = null,
    val error: String? = null,
) {
    val statusLabel get() = when (status) {
        "queued" -> "离线排队"
        "running" -> "执行中"
        "waiting_approval" -> "待审批"
        "done" -> "已完成"
        "failed" -> "执行失败"
        else -> status
    }
}

@Serializable
data class BotStats(
    val totalRuns: Int,
    val todayRuns: Int,
    val hourRuns: Int,
    val hourWindowStart: Double? = null,
    val dayKey: String? = null,
    val lastRunAt: String? = null,
)

@Serializable
data class BotNeed(
    val kind: String,
    val title: String? = null,
) {
    val id get() = "$kind:${title.orEmpty()}"
}

@Serializable
data class BotRoutine(
    val id: String,
    val title: String,
    val scheduleText: String,
    val enabled: Boolean,
)

@Serializable
data class BotSummary(
    val id: String,
    val handle: String,
    val name: String,
    val avatar: String,
    val accent: String,
    val templateId: String? = null,
    val description: String,
    val roleMarkdown: String,
    val enabled: Boolean,
    val agentId: String,
    val modelId: String,
    val effort: String? = null,
    val targetHostId: String,
    val permissionCeiling: String,
    val requireApprovalForWrites: Boolean,
    val allowedPlatforms: List<String>,
    val accountBindings: Map<String, String>? = null,
    val rateLimits: BotRateLimits,
    val circuitBreaker: BotCircuitBreaker,
    val memory: List<BotMemoryItem>,
    val workLedger: List<BotWorkLedgerItem>,
    val stats: BotStats,
    val mainSessionId: String? = null,
    val mainSessionHostId: String? = null,
    val mainRunning: Boolean? = null,
    val lastNotice: BotNotice? = null,
    val queuedCount: Int? = null,
    val runningCount: Int? = null,
    val pendingDraftsCount: Int? = null,
    val needs: List<BotNeed>? = null,
    val routines: List<BotRoutine>? = null,
    var agentAuto: Boolean? = null,
    val createdAt: String,
    val updatedAt: String,
) {
    val baseIsAuto get() = agentAuto != false
    val iconName get() = botIcon(avatar)
    val accentColorHex get() = accent.trim('#').toUIntOrNull(16) ?: 0x2563EBu
}

@Serializable
data class BotTemplate(
    val id: String,
    val handle: String,
    val name: String,
    val avatar: String,
    val accent: String,
    val description: String,
    val permissionCeiling: String,
    val requireApprovalForWrites: Boolean,
    val targetHostId: String,
    val allowedPlatforms: List<String>,
    val rateLimits: BotRateLimits,
    val roleMarkdown: String,
) {
    val iconName get() = botIcon(avatar)
    val accentColorHex get() = accent.trim('#').toUIntOrNull(16) ?: 0x2563EBu
}

@Serializable
data class BotDraftEmail(
    val to: List<String>? = null,
    val cc: List<String>? = null,
    val subject: String? = null,
)

@Serializable
data class BotDraftApproval(
    val id: String,
    val botId: String,
    val botHandle: String,
    val botName: String,
    val title: String,
    val platform: String,
    val actionType: String,
    val content: String,
    val targetUrl: String? = null,
    val sessionId: String? = null,
    val email: BotDraftEmail? = null,
    val status: String,
    val createdAt: String,
    val resolvedAt: String? = null,
    val resolutionNote: String? = null,
) {
    val isEmail get() = actionType == "email"
    val actionLabel get() = when (actionType) {
        "email" -> "发送邮件"
        "publish" -> "公开发布"
        "comment" -> "发表评论"
        "reply_dm" -> "私信回复"
        "outreach" -> "客户触达"
        else -> "报告交付"
    }
}

@Serializable
data class BotsSnapshot(
    val bots: List<BotSummary>,
    val drafts: List<BotDraftApproval>,
    val templates: List<BotTemplate>? = null,
    val pendingDraftCount: Int? = null,
    var signIns: Map<String, Boolean?>? = null,
) {
    fun signedOut(agentId: String) = signIns?.get(agentId) == false
    fun baseNeedsAccount(bot: BotSummary, agents: List<AgentInfo>): Boolean {
        val installed = agents.filter { it.installed }
        if (installed.isEmpty()) return false
        return if (bot.baseIsAuto) installed.all { signedOut(it.id) } else signedOut(bot.agentId)
    }
}

@Serializable
data class BotDispatchResponse(
    val ok: Boolean,
    val mode: String? = null,
    val queued: Boolean? = null,
    val botId: String? = null,
    val botHandle: String? = null,
    val ledger: BotWorkLedgerItem? = null,
    val targetHostId: String? = null,
    val targetHostName: String? = null,
    val sessionId: String? = null,
)

@Serializable
data class BotMainSessionResponse(
    val sessionId: String,
    val created: Boolean? = null,
    val bot: BotSummary? = null,
)

@Serializable
data class BotSaveResponse(
    val bot: BotSummary? = null,
)

data class HostedBotItem(
    val hostId: String,
    val viaHostId: String? = null,
    val viaHostName: String? = null,
    val hostName: String,
    val hostPlatform: String,
    val bot: BotSummary,
) {
    val id get() = "$hostId:${viaHostId ?: "direct"}:${bot.id}"
}

data class HostedDraftItem(
    val hostId: String,
    val viaHostId: String? = null,
    val viaHostName: String? = null,
    val hostName: String,
    val hostPlatform: String,
    val draft: BotDraftApproval,
) {
    val id get() = "$hostId:${viaHostId ?: "direct"}:${draft.id}"
}

@Serializable
data class InboxSummary(
    val total: Int,
    val incoming: Int,
    val latestId: String? = null,
    val latestCreatedAt: String? = null,
)

@Serializable
data class WelcomePayload(
    var screenShare: Boolean? = null,
    val transfers: TransferProtocol? = null,
    @SerialName("protocol") val protocolVersion: Int? = null,
    val host: HostInfo,
    val device: DeviceInfo? = null,
    val addresses: List<String>? = null,
    val relays: List<String>? = null,
    val inbox: InboxSummary? = null,
) {
    @Serializable
    data class HostInfo(
        val name: String,
        val platform: String,
        val version: String,
        val hostId: String,
        val headless: Boolean? = null,
    )

    @Serializable
    data class DeviceInfo(
        val grant: String? = null,
        val deviceId: String,
        val name: String,
        val remoteControl: Boolean? = null,
    )

    @Serializable
    data class TransferProtocol(
        val version: Int,
        val chunkBytes: Int,
        val maxBytes: Int,
        val hash: String,
    )
}

@Serializable
data class DashboardStats(
    val datasetCount: Double? = null,
    val totalCollectedItems: Double? = null,
    val uniqueStructuredItems: Double? = null,
    val hotPlatformCount: Double? = null,
    val totalHotKeywords: Double? = null,
    val operationCount: Double? = null,
)

@Serializable
data class HotKeyword(
    val rank: Double? = null,
    val word: String,
    val hot: JSONValue? = null,
    val tag: JSONValue? = null,
    val url: String? = null,
) {
    val id get() = "${rank ?: 0.0}-$word"
    val tagText get() = tag?.string?.takeIf(String::isNotEmpty)
}

@Serializable
data class HotSnapshot(
    val platformId: String,
    val updatedAt: String,
    val keywords: List<HotKeyword>,
)

@Serializable
data class DatasetTopItem(
    val rank: Double? = null,
    val id: String,
    val platformId: String,
    val title: String,
    val authorName: String? = null,
    val primaryMetric: String? = null,
    val likes: Double? = null,
    val comments: Double? = null,
    val collects: Double? = null,
    val score: Double? = null,
    val scoreReason: String? = null,
    val url: String? = null,
)

@Serializable
data class DatasetSummary(
    val recordKind: String? = null,
    val totalCount: Double? = null,
    val maxScore: Double? = null,
    val topItems: List<DatasetTopItem>? = null,
)

@Serializable
data class DatasetBrief(
    val id: String,
    val title: String,
    val queryHint: String? = null,
    val platformId: String,
    val resource: String? = null,
    val action: String? = null,
    val cliCommand: String? = null,
    val source: String? = null,
    val createdAt: String,
    val count: Double? = null,
    val itemCount: Double? = null,
    val summary: DatasetSummary? = null,
    val reportMarkdown: String? = null,
)

@Serializable
data class OperationRecord(
    val id: String,
    val at: String,
    val cliCommand: String,
    val platformId: String,
    val ok: Boolean,
    val count: Double? = null,
    val durationMs: Double? = null,
    val source: String? = null,
    val summary: String? = null,
)

@Serializable
data class MobileDashboard(
    val stats: DashboardStats? = null,
    val hotSnapshots: Map<String, HotSnapshot>,
    val datasets: List<DatasetBrief>,
    val operations: List<OperationRecord>,
)

@Serializable
data class DatasetDetail(
    val id: String,
    val title: String,
    val platformId: String,
    val createdAt: String,
    val cliCommand: String? = null,
    val count: Double? = null,
    val summary: DatasetSummary? = null,
    val reportMarkdown: String? = null,
    val items: List<JSONValue>? = null,
)

@Serializable
data class DatasetResponse(
    val dataset: DatasetDetail? = null,
)

@Serializable
data class Routine(
    val id: String,
    val name: String,
    var enabled: Boolean,
    val keywords: List<String>,
    val platforms: List<String>,
    val scheduleType: String,
    val intervalMinutes: Double? = null,
    val dailyTime: String? = null,
    val agentId: String? = null,
    val lastRunAt: String? = null,
    val nextRunAt: String? = null,
    val lastStatus: String? = null,
    val lastError: String? = null,
) {
    val scheduleText get() = if (scheduleType == "daily") "每天 ${dailyTime ?: "--:--"}" else "每 ${intervalMinutes?.toInt() ?: 0} 分钟"
}

@Serializable
data class RoutineRun(
    val id: String,
    val routineId: String,
    val routineName: String,
    val trigger: String,
    val status: String,
    val startedAt: String,
    val finishedAt: String? = null,
    val durationMs: Double? = null,
    val rawCollectedCount: Double? = null,
    val rankedCount: Double? = null,
    val datasetId: String? = null,
    val reportMarkdown: String? = null,
    val topItems: List<DatasetTopItem>? = null,
    val errors: List<String>? = null,
)

@Serializable
data class RoutinesSnapshot(
    val routines: List<Routine>,
    val runs: List<RoutineRun>,
    val runningIds: List<String>,
)

@Serializable
data class ScheduleActiveWindow(
    val start: String,
    val end: String,
    val days: List<Int>? = null,
)

@Serializable
data class ScheduleTrigger(
    val kind: String,
    var expr: String? = null,
    var everyMinutes: Int? = null,
    var runAt: String? = null,
    var timezone: String? = null,
    var activeWindow: ScheduleActiveWindow? = null,
)

@Serializable
data class ScheduleEscalate(
    var onNonZeroExit: Boolean? = null,
    var matchRegex: String? = null,
    var agentPrompt: String? = null,
    var agentId: String? = null,
    var modelId: String? = null,
    var effort: String? = null,
    var permissionMode: String? = null,
)

@Serializable
data class ScheduleExecutor(
    val kind: String,
    var prompt: String? = null,
    var projectId: String? = null,
    var agentId: String? = null,
    var agentAuto: Boolean? = null,
    var modelId: String? = null,
    var effort: String? = null,
    var mcpServerIds: List<String>? = null,
    var sessionPolicy: String? = null,
    var dedicatedSessionId: String? = null,
    var botId: String? = null,
    var delivery: String? = null,
    var command: String? = null,
    var escalate: ScheduleEscalate? = null,
)

@Serializable
data class SchedulePolicy(
    var misfire: String? = null,
    var catchUpWindowSec: Int? = null,
    var overlap: String? = null,
    var timeoutSec: Int? = null,
    var maxRetries: Int? = null,
    var retryBackoffSec: Int? = null,
    var circuitBreakerAfter: Int? = null,
    var notifyOn: String? = null,
)

@Serializable
data class ScheduleState(
    var nextRunAt: String? = null,
    var lastRunAt: String? = null,
    var lastStatus: String? = null,
    var lastSummary: String? = null,
    var lastError: String? = null,
    var lastSessionId: String? = null,
    var lastDurationMs: Int? = null,
    var activeRunId: String? = null,
    var activeSessionId: String? = null,
    var queuedTrigger: Boolean? = null,
    var consecutiveFailures: Int? = null,
    var circuitTripped: Boolean? = null,
    var circuitReason: String? = null,
    var totalRuns: Int? = null,
    var succeededRuns: Int? = null,
    var failedRuns: Int? = null,
)

@Serializable
data class ScheduleJob(
    val id: String,
    var name: String,
    var description: String? = null,
    var enabled: Boolean,
    var tags: List<String>? = null,
    var origin: String? = null,
    var trigger: ScheduleTrigger,
    var executor: ScheduleExecutor,
    var permissionMode: String? = null,
    var policy: SchedulePolicy? = null,
    var state: ScheduleState? = null,
    var scheduleText: String? = null,
    var scheduleTextEn: String? = null,
    var running: Boolean? = null,
    var createdAt: String? = null,
    var updatedAt: String? = null,
) {
    val isRunning get() = running == true || state?.lastStatus == "running"
    val isWaitingApproval get() = state?.lastStatus == "waiting_approval"
    val isCircuitTripped get() = state?.circuitTripped == true
    val needsAttention get() = isCircuitTripped || isWaitingApproval || state?.lastStatus == "failed"
    val isAiCreated get() = origin == "mcp" || origin == "bot_tag"
    val isZeroTokenShell get() = executor.kind == "shell_command"
    fun canMutate(target: ControlTarget) = target.canEditSchedule(isZeroTokenShell, permissionMode)
    val executorBadge get() = when (executor.kind) {
        "shell_command" -> if (!executor.escalate?.agentPrompt.isNullOrEmpty()) "零 Token · 异常唤醒 AI" else "零 Token 脚本"
        "bot_task" -> "云端助理"
        else -> executor.agentId?.ifEmpty { "自动选智能体" } ?: "智能体"
    }
}

@Serializable
data class ScheduleSettings(
    var maxConcurrent: Int,
    var pausedAll: Boolean,
)

@Serializable
data class ScheduleCounts(
    var total: Int,
    var enabled: Int,
    var running: Int,
    var attention: Int,
)

@Serializable
data class ScheduleLastChange(
    val action: String,
    val job: ScheduleJob? = null,
    val jobId: String? = null,
    var sourceSessionId: String? = null,
)

@Serializable
data class SchedulesSnapshot(
    var revision: Int? = null,
    var hostName: String? = null,
    var headless: Boolean? = null,
    var timezone: String? = null,
    var settings: ScheduleSettings,
    var counts: ScheduleCounts,
    var jobs: List<ScheduleJob>,
    var lastChange: ScheduleLastChange? = null,
)

@Serializable
data class ScheduleJobReply(
    val job: ScheduleJob,
)

@Serializable
data class ScheduleTriggerReply(
    var launched: Boolean? = null,
    var skipped: Boolean? = null,
    var queued: Boolean? = null,
    var reason: String? = null,
    var error: String? = null,
    var runId: String? = null,
    var sessionId: String? = null,
)

@Serializable
data class ScheduleCancelReply(
    var ok: Boolean? = null,
    var cancelled: Boolean? = null,
)

data class AiScheduleReceipt(
    val hostId: String,
    val sessionId: String,
    var jobId: String,
    var name: String,
    var scheduleText: String,
    var enabled: Boolean,
    var permissionMode: String? = null,
    var isZeroTokenShell: Boolean,
    val createdAt: Instant,
) {
    val id get() = "$hostId:$sessionId:$jobId"
    fun canMutate(target: ControlTarget) = target.canEditSchedule(isZeroTokenShell, permissionMode)
}

@Serializable
data class ScheduleRunRecord(
    val id: String,
    val jobId: String,
    val status: String,
    val source: String? = null,
    val attempt: Int? = null,
    val scheduledFor: String? = null,
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val durationMs: Int? = null,
    val sessionId: String? = null,
    var projectId: String? = null,
    val escalated: Boolean? = null,
    val exitCode: Int? = null,
    val tokens: Int? = null,
    val artifacts: List<String>? = null,
    val summary: String? = null,
    val error: String? = null,
) {
    val statusLabel get() = when (status) {
        "succeeded" -> "成功"
        "failed" -> "失败"
        "timed_out" -> "超时"
        "skipped" -> "已跳过"
        "cancelled" -> "已取消"
        "running" -> "运行中"
        "waiting_approval" -> "待审批"
        else -> status
    }
}

@Serializable
data class ScheduleRunsResponse(
    val jobId: String,
    val total: Int? = null,
    val runs: List<ScheduleRunRecord>,
)

@Serializable
data class SchedulePreviewResponse(
    val trigger: ScheduleTrigger? = null,
    val scheduleText: String? = null,
    val runs: List<SchedulePreviewRun>,
)

private fun botIcon(avatar: String) = when (avatar) {
    "sparkles" -> "sparkles"
    "flame" -> "flame.fill"
    "pen" -> "pencil.and.outline"
    "magnet" -> "person.2.wave.2.fill"
    else -> "cpu.fill"
}

object BotTextSanitizer {
    private val tag = Regex("""<<<BOT_(?:MEMORY|DRAFT|HANDOFF):[\s\S]*?>>>""")
    fun stripActionTags(text: String) = text.replace(tag, "").replace(Regex("\n{3,}"), "\n\n").trim()
    fun stripContextHeader(text: String): String {
        if (!text.startsWith("[个人 Agent 身份]") && !text.startsWith("[数字员工身份]")) return text
        for (marker in listOf("=== 用户消息 ===\n", "=== 本次指令 ===\n")) {
            if (marker in text) return text.substringAfterLast(marker).trim()
        }
        return text
    }
}

object MainAssistantSelector {
    fun pick(bots: List<HostedBotItem>, lastOpenedKey: String?, isOnlineHeadless: (HostedBotItem) -> Boolean): HostedBotItem? {
        if (!lastOpenedKey.isNullOrEmpty()) {
            bots.firstOrNull { "${it.hostId}:${it.bot.id}" == lastOpenedKey }?.let { return it }
            bots.firstOrNull { it.bot.id == lastOpenedKey }?.let { return it }
        }
        return bots.firstOrNull(isOnlineHeadless) ?: bots.firstOrNull()
    }
}

private fun ControlTarget.canEditSchedule(shell: Boolean, mode: String?): Boolean {
    if (!usable || !canConfirmWrites) return false
    if (shell) return hasFullAccess
    return ceiling.rank >= (PermissionMode.from(mode) ?: PermissionMode.confirmWrites).rank
}

@Serializable(with = SchedulePreviewRun.Serializer::class)
data class SchedulePreviewRun(val iso: String, val localText: String, val ts: Double) {
    val id get() = iso
    val local get() = localText
    @Serializable private data class Wire(val iso: String, val ts: Double, val localText: String? = null, val local: String? = null)
    object Serializer : KSerializer<SchedulePreviewRun> {
        override val descriptor = Wire.serializer().descriptor
        override fun deserialize(decoder: Decoder) = decoder.decodeSerializableValue(Wire.serializer()).let {
            SchedulePreviewRun(it.iso, it.localText ?: it.local ?: it.iso, it.ts)
        }
        override fun serialize(encoder: Encoder, value: SchedulePreviewRun) =
            encoder.encodeSerializableValue(Wire.serializer(), Wire(value.iso, value.ts, value.localText))
    }
}

enum class ScheduleVisualFrequency(val rawValue: String) {
    daily("每天"), weekly("每周"), monthly("每月"), interval("间隔"), once("单次"), cron("Cron");
    val id get() = rawValue
}

data class ScheduleVisualDraft(
    var frequency: ScheduleVisualFrequency = ScheduleVisualFrequency.weekly,
    var hour: Int = 9, var minute: Int = 0,
    var weekdays: Set<Int> = (1..5).toSet(), var intervalWeekdays: Set<Int> = (0..6).toSet(),
    var monthDay: Int = 1, var everyMinutes: Int = 30, var useActiveWindow: Boolean = true,
    var windowStartHour: Int = 8, var windowStartMinute: Int = 0,
    var windowEndHour: Int = 22, var windowEndMinute: Int = 0,
    var onceDate: Instant = Instant.now().plusSeconds(3600), var cronExpr: String = "0 9 * * 1-5",
    var timezone: String = ZoneId.systemDefault().id, var parseFailed: Boolean = false,
) {
    private fun minutes(h: Int, m: Int) = h.coerceIn(0, 23) * 60 + m.coerceIn(0, 59)
    val windowStartMinutes get() = minutes(windowStartHour, windowStartMinute)
    val windowEndMinutes get() = minutes(windowEndHour, windowEndMinute)
    val isActiveWindowValid get() = !useActiveWindow || windowEndMinutes > windowStartMinutes
    fun toTriggerJSON(): Map<String, JSONValue> {
        val tz = timezone.ifEmpty { ZoneId.systemDefault().id }
        val time = "${minute.coerceIn(0, 59)} ${hour.coerceIn(0, 23)}"
        fun cron(expr: String) = ScheduleTrigger("cron", expr = expr, timezone = tz)
        fun clock(minutes: Int) = "%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)
        val trigger = when (frequency) {
            ScheduleVisualFrequency.daily -> cron("$time * * *")
            ScheduleVisualFrequency.weekly -> {
                val days = weekdays.filter { it in 0..6 }.sorted().joinToString(",").ifEmpty { "*" }
                cron("$time * * $days")
            }
            ScheduleVisualFrequency.monthly -> cron("$time ${monthDay.coerceIn(1, 31)} * *")
            ScheduleVisualFrequency.interval -> {
                val days = intervalWeekdays.filter { it in 0..6 }.sorted().takeIf { it.size in 1..6 }
                val window = if (useActiveWindow) ScheduleActiveWindow(clock(windowStartMinutes), clock(windowEndMinutes), days) else null
                ScheduleTrigger("interval", everyMinutes = everyMinutes.coerceIn(1, 1440), timezone = tz, activeWindow = window)
            }
            ScheduleVisualFrequency.once -> ScheduleTrigger("once", runAt = onceDate.truncatedTo(ChronoUnit.SECONDS).toString(), timezone = tz)
            ScheduleVisualFrequency.cron -> cron(cronExpr.trim().ifEmpty { "0 9 * * *" })
        }
        return JSONValue.from(trigger).`object`.orEmpty()
    }
    companion object {
        fun from(trigger: ScheduleTrigger) = ScheduleVisualDraft().apply {
            trigger.timezone?.takeIf(String::isNotEmpty)?.let { timezone = it }
            when (trigger.kind) {
                "interval" -> {
                    frequency = ScheduleVisualFrequency.interval
                    everyMinutes = maxOf(1, trigger.everyMinutes ?: 30)
                    useActiveWindow = trigger.activeWindow != null
                    trigger.activeWindow?.let { window ->
                        val start = window.start.split(':').mapNotNull(String::toIntOrNull)
                        val end = window.end.split(':').mapNotNull(String::toIntOrNull)
                        windowStartHour = start.firstOrNull()?.coerceIn(0, 23) ?: 8
                        windowStartMinute = start.getOrNull(1)?.coerceIn(0, 59) ?: 0
                        windowEndHour = end.firstOrNull()?.coerceIn(0, 23) ?: 22
                        windowEndMinute = end.getOrNull(1)?.coerceIn(0, 59) ?: 0
                        intervalWeekdays = window.days.orEmpty().toSet().ifEmpty { (0..6).toSet() }
                    }
                }
                "once" -> {
                    frequency = ScheduleVisualFrequency.once
                    val parsed = ScheduleDateFormat.parse(trigger.runAt)
                    if (parsed == null) parseFailed = true else onceDate = parsed
                }
                else -> {
                    cronExpr = (trigger.expr ?: "0 9 * * *").trim()
                    val parts = cronExpr.split(Regex("\\s+"))
                    frequency = ScheduleVisualFrequency.cron
                    if (parts.size != 5 || parts[3] != "*") return@apply
                    val m = parts[0].toIntOrNull() ?: return@apply
                    val h = parts[1].toIntOrNull() ?: return@apply
                    minute = m.coerceIn(0, 59)
                    hour = h.coerceIn(0, 23)
                    if (parts[2] == "*") {
                        if (parts[4] == "*") frequency = ScheduleVisualFrequency.daily
                        else parseDowList(parts[4])?.let { weekdays = it; frequency = ScheduleVisualFrequency.weekly }
                    } else if (parts[4] == "*") {
                        parts[2].toIntOrNull()?.takeIf { it in 1..31 }?.let { monthDay = it; frequency = ScheduleVisualFrequency.monthly }
                    }
                }
            }
        }
        private fun parseDowList(raw: String): Set<Int>? {
            val days = mutableSetOf<Int>()
            for (segment in raw.split(',').filter(String::isNotEmpty)) {
                val lo = segment.substringBefore('-').toIntOrNull() ?: return null
                val hi = segment.substringAfter('-').toIntOrNull() ?: return null
                if (lo !in 0..7 || hi !in lo..7) return null
                for (v in lo..hi) days.add(v % 7)
            }
            return days.takeIf { it.isNotEmpty() }
        }
    }
}

object ScheduleDateFormat {
    private val shortClock = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA).withZone(ZoneId.systemDefault())
    fun parse(raw: String?): Instant? = raw?.let { runCatching { Instant.parse(it) }.getOrNull() }
    fun nextLabel(raw: String?, now: Instant = Instant.now()): String {
        val date = parse(raw) ?: return "未排程"
        val delta = java.time.Duration.between(now, date).seconds
        return when {
            delta < 0 -> "即将触发"
            delta < 60 -> "1 分钟内"
            delta < 3600 -> "${delta / 60} 分钟后"
            delta < 86400 -> "${delta / 3600} 小时后"
            else -> shortClock.format(date)
        }
    }
    fun timestamp(raw: String?) = parse(raw)?.let(shortClock::format) ?: "-"
    fun duration(ms: Int?) = when {
        ms == null || ms < 0 -> "-"
        ms < 1000 -> "$ms ms"
        ms < 60000 -> "%.1fs".format(Locale.ROOT, ms / 1000.0)
        else -> "${ms / 60000}m ${ms % 60000 / 1000}s"
    }
}

@Serializable
class RemoteError(val code: String, override val message: String) : Exception(message) {
    val errorDescription get() = message
}

@Serializable
data class GitBranchesState(
    val projectId: String, val isGit: Boolean, val shareGit: Boolean? = null, val branch: String? = null,
    val head: String? = null, val local: List<String>, val remote: List<String>, val occupied: List<String>,
) {
    val display get() = branch ?: head?.let { "HEAD · ${it.take(7)}" } ?: "HEAD"
}

@Serializable
data class GitChangesSummary(val projectId: String, val branch: String? = null, val changedFiles: List<File>, val limited: Boolean) {
    @Serializable data class File(
        val path: String, val code: String, val staged: Boolean, val unstaged: Boolean,
        var additions: Int? = null, var deletions: Int? = null,
    ) { val id get() = path }
}

@Serializable
data class GitDiffPayload(val projectId: String, val relPath: String, val diff: String, val staged: Boolean, val truncated: Boolean)

val canonicalEffortOrder = listOf("auto", "low", "medium", "high", "xhigh", "max", "ultra", "persistent")

private val effortLabels = mapOf(
    "auto" to ("自动" to "由模型自动选择思考强度"),
    "none" to ("关闭" to "关闭显式推理，最快响应"),
    "on" to ("开启" to "开启显式推理"),
    "minimal" to ("极低" to "轻量推理，适合简单问答"),
    "low" to ("低" to "轻度推理，响应迅速"),
    "medium" to ("中" to "兼顾速度与推理深度，适合日常任务"),
    "high" to ("高" to "深入分析，适合复杂问题"),
    "xhigh" to ("超高" to "适合高难度重构与排错"),
    "max" to ("极高" to "使用最大单轮推理深度"),
    "ultra" to ("极限" to "极限推理，支持自动拆解并委派子任务"),
    "persistent" to ("持久深思 ∞" to "持续推进长任务，自动测试、自检与等待直至完成"),
)

private fun effortKey(value: String) = when (val key = value.trim().lowercase()) {
    "default", "automatic", "" -> "auto"
    "off", "disabled" -> "none"
    "med", "normal" -> "medium"
    "extra", "extra_high", "extra-high", "extrahigh", "x-high", "x_high" -> "xhigh"
    "maximum" -> "max"
    "persist", "infinite", "infinity", "∞" -> "persistent"
    else -> key
}

fun effortDisplay(effort: String): String = effortLabels[effortKey(effort)]?.first ?: effort
fun effortDescription(effort: String): String = effortLabels[effortKey(effort)]?.second ?: effort
