package app.hsocial.mobile.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class ManagePage(val title: String, val subtitle: String, val icon: String, val needs: PermissionMode) {
    providers("模型与供应商", "官方登录与中转", "slider.horizontal.below.square.and.square.filled", PermissionMode.confirmWrites),
    agents("智能体", "安装与更新", "cpu", PermissionMode.readonly),
    memory("共享记忆", "跨智能体约定", "brain.head.profile", PermissionMode.confirmWrites),
    wiki("知识库 Wiki", "多库词条与关系图谱", "book.closed", PermissionMode.readonly),
    usage("额度与用量", "额度、趋势与账单", "chart.bar", PermissionMode.readonly),
    tools("MCP 与技能", "发现、共享与工具权限", "wrench.and.screwdriver", PermissionMode.readonly),
    market("市场", "自营应用与平台插件", "square.grid.2x2", PermissionMode.readonly),
    accounts("平台账号", "X、YouTube 等登录", "person.crop.circle", PermissionMode.confirmWrites),
    google("Google 服务", "Gmail 与日历授权", "envelope.badge.shield.half.filled", PermissionMode.confirmWrites),
    projects("项目与源码", "浏览文件与共享", "folder", PermissionMode.full),
    settings("电脑设置", "指令、代理与检查", "gearshape", PermissionMode.confirmWrites),
    folder("项目文件", "浏览文件与共享", "folder", PermissionMode.full);

    val summary get() = subtitle

    /** Swift's folder case has per-navigation arguments. Keep them off the enum singleton. */
    data class Folder(val projectId: String, val name: String, val dir: String) {
        val page get() = folder
        val title get() = if (dir.isEmpty()) name else dir.trimEnd('/').substringAfterLast('/')
        val subtitle get() = page.subtitle
        val summary get() = subtitle
        val icon get() = page.icon
        val needs get() = page.needs
    }
    companion object {
        val hub = entries.filterNot { it == folder }
        fun folder(projectId: String, name: String, dir: String) = Folder(projectId, name, dir)
    }
}

@Serializable
data class McpCheck(
    val status: String? = null,
    val error: String? = null,
    val tools: List<Tool>? = null,
) {
    @Serializable
    data class Tool(
        val name: String,
        val description: String? = null,
    )

    val ok get() = status == "connected"
}

@Serializable
data class ManagedPlugin(
    val id: String,
    val name: String,
    val description: String? = null,
    val enabled: Boolean? = null,
    val agents: List<String>? = null,
    val envKeys: List<String>? = null,
    val missingEnvKeys: List<String>? = null,
    val lastCheck: McpCheck? = null,
    val broken: Boolean? = null,
) {
    val isOn get() = enabled == true
    val missingKeys get() = missingEnvKeys.orEmpty()
    val needsAttention get() = isOn && (missingKeys.isNotEmpty() || lastCheck?.ok == false)
}

@Serializable
data class ManagedTools(
    val plugins: List<ManagedPlugin>,
    val customPlugins: List<ManagedPlugin>,
    val discoveredMcps: List<Discovered>,
    val mcpCatalog: List<Catalog>,
    val skills: List<Skill>,
) {
    @Serializable
    data class Discovered(
        val id: String,
        val name: String,
        val imported: Boolean? = null,
        val isBuiltinHsocial: Boolean? = null,
        val agents: List<String>? = null,
    )

    @Serializable
    data class Catalog(
        val id: String,
        val name: String,
        val author: String? = null,
        val description: String? = null,
        val requiredEnvKeys: List<String>? = null,
        val installed: Boolean? = null,
    )

    @Serializable
    data class Skill(
        val id: String,
        val name: String,
        val description: String? = null,
        val sourceLabel: String? = null,
        val enabled: Boolean? = null,
    )

    val importable get() = discoveredMcps.filter { it.imported != true && it.isBuiltinHsocial != true }
}

// MARK: - MCP v2 Control Plane Models (aligned with desktop/bridge/mcp/contracts.d.mts)

@Serializable
data class McpV2Scope(
    val mode: String, // "all" | "none" | "include" | "exclude"
    val ids: List<String>? = null,
) {
    companion object {
        val all = McpV2Scope(mode = "all")
        val none = McpV2Scope(mode = "none")
    }

    fun includes(id: String): Boolean = when (mode) {
        "all" -> true
        "none" -> false
        "include" -> ids.orEmpty().contains(id)
        "exclude" -> !ids.orEmpty().contains(id)
        else -> false
    }

    /** Pure scope toggle that NEVER collapses an empty selection into `all`. */
    fun toggling(targetId: String, allIds: List<String>): McpV2Scope {
        val uniqueAll = allIds.distinct()
        val nextIncluded = when (mode) {
            "all" -> uniqueAll.filterNot { it == targetId }
            "none" -> listOf(targetId)
            "include" -> {
                val cur = ids.orEmpty()
                if (targetId in cur) cur.filterNot { it == targetId } else cur + targetId
            }
            "exclude" -> {
                val excluded = ids.orEmpty().toMutableSet()
                if (!excluded.remove(targetId)) excluded.add(targetId)
                uniqueAll.filterNot { it in excluded }
            }
            else -> listOf(targetId)
        }.distinct()
        if (nextIncluded.isEmpty()) return none
        if (uniqueAll.isNotEmpty() && uniqueAll.all { it in nextIncluded }) return all
        return McpV2Scope(mode = "include", ids = nextIncluded)
    }

    fun toJsonValue(): JSONValue = when (mode) {
        "all", "none" -> JSONValue.Object(mapOf("mode" to mode.json))
        else -> JSONValue.Object(
            mapOf(
                "mode" to mode.json,
                "ids" to JSONValue.Array(ids.orEmpty().map { it.json }),
            )
        )
    }

    fun summary(kind: String): String = when (mode) {
        "all" -> if (kind == "project") "全部项目" else "全部智能体"
        "none" -> if (kind == "project") "禁止全部项目" else "禁止全部智能体"
        "include" -> {
            val n = ids.orEmpty().size
            if (kind == "project") "仅 $n 个项目" else "仅 $n 个智能体"
        }
        "exclude" -> {
            val n = ids.orEmpty().size
            if (kind == "project") "排除 $n 个项目" else "排除 $n 个智能体"
        }
        else -> "未配置"
    }
}

@Serializable
data class McpV2Policy(
    val mode: String, // "follow_native" | "managed" | "disabled"
    val agents: McpV2Scope = McpV2Scope.all,
    val projects: McpV2Scope = McpV2Scope.all,
    val disabledTools: List<String> = emptyList(),
    val shareWithOtherAgents: Boolean = false,
    val isolation: String = "session", // "session" | "project" | "shared"
    val hidden: Boolean = false,
    val preferredSourceId: String? = null,
    val revision: Int = 0,
)

@Serializable
data class McpV2AgentCapability(
    val agentId: String,
    @SerialName("protocol") val protocolName: String = "",
    val supportsSessionMcp: Boolean = false,
    val strictMcpConfig: Boolean = false,
    val supportsNativeSuppression: Boolean = false,
) {
    val id get() = agentId
}

@Serializable
data class McpV2Source(
    val id: String,
    val label: String,
    val kind: String,
    val agentId: String? = null,
    val agentName: String? = null,
    val projectId: String? = null,
    val pluginId: String? = null,
    val nativeName: String = "",
    val status: String = "ok",
    val disabled: Boolean? = null,
)

@Serializable
data class McpV2SourceError(
    val id: String,
    val label: String,
    val agentId: String? = null,
    val kind: String = "",
    val status: String = "error",
)

@Serializable
data class McpV2Binding(
    val agentId: String,
    val mode: String, // "native" | "managed" | "disabled" | "unshared" | "unsupported"
    val enforcement: String = "none", // "full" | "partial" | "external" | "none"
    val reasonCode: String = "",
) {
    val id get() = agentId

    val reasonLabel: String get() = when (reasonCode) {
        "no_session_mcp" -> "该智能体不支持会话级 MCP 注入"
        "disabled" -> "已在 hsocial 策略中停用"
        "not_selected" -> "当前会话未选择"
        "out_of_scope" -> "不在允许的智能体或项目范围内"
        "source_unavailable" -> "原始配置来源不可用或已禁用"
        "unavailable" -> "当前主机未就绪"
        "not_shared" -> "仅原智能体自用，开启共享后可供其他智能体使用"
        "follow_native" -> "由该智能体原生配置直接运行"
        "needs_config" -> "缺少必填密钥或环境变量"
        "cannot_suppress" -> "已停止 hsocial 注入，但该智能体仍会读取自身原生配置"
        "missing_dependency" -> "本地可执行程序或脚本路径不存在"
        "strict_config" -> "严格会话模式下经由 McpHub 托管挂载"
        "managed" -> "经由 hsocial McpHub 统一托管与过滤"
        "chrome_duplicate" -> "已由受控 Chrome 通道或显式端点替代"
        else -> reasonCode
    }

    fun cellBadge(owner: String): Pair<String, String> = when (mode) {
        "native" -> "原生" to "neutral"
        "managed" -> {
            val shared = owner == "agent" && reasonCode != "strict_config"
            (if (shared) "已共享" else "已托管") to "good"
        }
        "unshared" -> "未共享" to "neutral"
        "unsupported" -> "不支持" to "neutral"
        else -> {
            if (enforcement == "external" || reasonCode == "cannot_suppress") "原生残留" to "attention"
            else "已关闭" to "neutral"
        }
    }
}

@Serializable
data class McpV2Health(
    val status: String = "unchecked",
    val tools: List<McpCheck.Tool> = emptyList(),
    val checkedAt: String? = null,
    val error: String? = null,
)

@Serializable
data class McpV2Credentials(
    val envKeys: List<String> = emptyList(),
    val headerKeys: List<String> = emptyList(),
    val missingKeys: List<String> = emptyList(),
)

@Serializable
data class McpV2OAuthStatus(
    val supported: Boolean = false,
    val state: String = "none",
    val expiresAt: String? = null,
    val hasCustomClient: Boolean = false,
    val hasRefreshToken: Boolean = false,
    val flowId: String? = null,
)

@Serializable
data class McpV2CatalogCategory(
    val id: String,
    val name: String,
    val enName: String? = null,
    val order: Int = 0,
)

@Serializable
data class McpV2OAuthStartResult(
    val status: String,
    val url: String? = null,
    val flowId: String? = null,
    val oauth: McpV2OAuthStatus? = null,
) {
    override fun toString() = "McpV2OAuthStartResult(status=$status)"
}

@Serializable
data class McpV2SyncPeerResult(
    val hostId: String,
    val hostName: String,
    val ok: Boolean,
    val status: String,
    val targetInstanceId: String? = null,
    val missingKeys: List<String> = emptyList(),
    val canRemoteOAuth: Boolean = false,
    val error: String? = null,
)

@Serializable
data class McpV2Actions(
    val canShare: Boolean = false,
    val canManage: Boolean = false,
    val canToggle: Boolean = false,
    val canEditPolicy: Boolean = false,
    val canCheck: Boolean = false,
    val canRemove: Boolean = false,
    val canForget: Boolean = false,
    val canEditCredentials: Boolean = false,
    val canManageApp: Boolean = false,
    val canOAuth: Boolean = false,
)

@Serializable
data class McpV2Display(
    val name: String,
    val description: String = "",
    val transport: String = "stdio",
    val displayTarget: String? = null,
    val missingTarget: Boolean = false,
    val credentials: McpV2Credentials = McpV2Credentials(),
)

@Serializable
data class McpV2InstanceView(
    val id: String,
    val legacyIds: List<String>? = null,
    val definitionId: String = "",
    val name: String,
    val label: String = "",
    val description: String = "",
    val owner: String = "hsocial", // "agent" | "hsocial" | "workspace_app" | "builtin"
    val pluginId: String? = null,
    val catalogId: String? = null,
    val distribution: String = "manual",
    val publisher: String = "third_party",
    val transport: String = "stdio",
    val displayTarget: String? = null,
    val missingTarget: Boolean = false,
    val credentials: McpV2Credentials = McpV2Credentials(),
    val sources: List<McpV2Source> = emptyList(),
    val policy: McpV2Policy = McpV2Policy(mode = "managed"),
    val bindings: List<McpV2Binding> = emptyList(),
    val health: McpV2Health = McpV2Health(),
    val actions: McpV2Actions = McpV2Actions(),
    val authMode: String? = null,
    val docsUrl: String? = null,
    val keyUrl: String? = null,
    val oauth: McpV2OAuthStatus? = null,
) {
    val isEnabled get() = policy.mode != "disabled"
    val isSigningIn get() = oauth?.state == "signing_in"
    val needsAuth get() = oauth?.state in setOf("expired", "needs_auth") || health.status == "needs_auth"

    val needsAttention: Boolean get() {
        if (!isEnabled) return false
        if (missingTarget || credentials.missingKeys.isNotEmpty()) return true
        if (needsAuth) return true
        return health.status in setOf("needs_auth", "needs_config", "missing_dependency", "source_missing", "error")
    }

    val ownerLabel: String get() = when (owner) {
        "agent" -> "Agent 原生"
        "hsocial" -> "hsocial 自建"
        "workspace_app" -> "工作台应用"
        "builtin" -> "工作台内置"
        else -> owner
    }

    val sourceAgentsSummary: String? get() {
        val names = sources.mapNotNull { s ->
            s.agentName?.takeIf { it.isNotBlank() } ?: s.agentId?.takeIf { it.isNotBlank() }
        }.distinct()
        if (names.isEmpty()) return null
        return names.take(3).joinToString(" · ") + if (names.size > 3) " +${names.size - 3}" else ""
    }

    val usageSummary: String get() {
        if (!isEnabled) return "已停用"
        val active = bindings.filter { it.mode == "native" || it.mode == "managed" }
        val nativeCount = active.count { it.mode == "native" }
        val managedCount = active.count { it.mode == "managed" }
        if (active.isEmpty()) return if (policy.agents.mode == "none") "未分配智能体" else "未生效"
        if (owner == "agent" && !policy.shareWithOtherAgents && managedCount == 0) {
            return sourceAgentsSummary?.let { "仅 $it 原生" } ?: "$nativeCount 个原生"
        }
        if (managedCount > 0 && nativeCount > 0) return "$nativeCount 原生 · $managedCount 共享"
        if (managedCount > 0) return "$managedCount 个智能体托管"
        return "$nativeCount 个智能体原生"
    }

    /** Returns (text, toneName) where toneName is "good" | "attention" | "neutral". */
    fun healthBadge(): Pair<String, String> {
        if (!isEnabled) return "已停用" to "neutral"
        when (oauth?.state) {
            "signing_in" -> return "授权中" to "neutral"
            "refreshing" -> return "刷新授权中" to "neutral"
        }
        if (credentials.missingKeys.isNotEmpty() || health.status == "needs_config") {
            val n = credentials.missingKeys.size
            return (if (n > 0) "待填 $n 项密钥" else "待配置") to "attention"
        }
        if (oauth?.state == "expired") return "授权已过期" to "attention"
        if (needsAuth) return "需授权登录" to "attention"
        return when (health.status) {
            "connected" -> {
                val total = health.tools.size
                val active = (total - policy.disabledTools.size).coerceAtLeast(0)
                (if (total > 0) "已连接 · $active/$total 工具" else "已连接") to "good"
            }
            "missing_dependency" -> "路径缺失" to "attention"
            "source_missing" -> "来源失效" to "attention"
            "error" -> "检测失败" to "attention"
            else -> if (missingTarget) "路径缺失" to "attention" else "未检测" to "neutral"
        }
    }
}

@Serializable
data class McpV2Template(
    val id: String,
    val name: String,
    val enName: String? = null,
    val category: String? = null,
    val origin: String? = null,
    val author: String? = null,
    val featured: Boolean? = null,
    val description: String? = null,
    val enDescription: String? = null,
    val transport: String = "stdio",
    val requiredEnvKeys: List<String> = emptyList(),
    val trusted: Boolean = false,
    val requiresInstall: Boolean = false,
    val authMode: String? = null,
    val docsUrl: String? = null,
    val keyUrl: String? = null,
    val maintenanceStatus: String? = null,
    val requiresCustomClient: Boolean? = null,
    val accessMode: String? = null,
) {
    val authGroup get() = when {
        authMode == "oauth" -> "oauth"
        authMode == "api_key" || requiredEnvKeys.isNotEmpty() -> "api_key"
        else -> "instant"
    }

    fun matchingInstances(items: List<McpV2InstanceView>): List<McpV2InstanceView> =
        items.filter { it.catalogId == id || it.definitionId == id }
}

@Serializable
data class McpV2Migration(
    val version: Int = 2,
    val legacyIds: Map<String, String>? = null,
    val pending: List<PendingRow> = emptyList(),
) {
    @Serializable
    data class PendingRow(
        val legacyId: String,
        val instanceId: String? = null,
        val migrationState: String, // "matched" | "drifted" | "orphaned"
        val needsShareReview: Boolean = false,
    ) {
        val id get() = legacyId
    }
}

@Serializable
data class McpV2Snapshot(
    val schemaVersion: Int = 2,
    val hostId: String = "local",
    val revision: Int = 0,
    val summary: Summary = Summary(),
    val items: List<McpV2InstanceView> = emptyList(),
    val catalog: List<McpV2Template> = emptyList(),
    val agentCapabilities: List<McpV2AgentCapability> = emptyList(),
    val sourceErrors: List<McpV2SourceError> = emptyList(),
    val migration: McpV2Migration = McpV2Migration(),
    val categories: List<McpV2CatalogCategory>? = null,
) {
    @Serializable
    data class Summary(
        val total: Int = 0,
        val hidden: Int = 0,
        val enabled: Int = 0,
        val pending: Int = 0,
    )
}

@Serializable
data class McpV2Preview(
    val parsed: McpV2Display,
    val matchKind: String = "none", // "exact" | "family" | "none"
    val existingInstances: List<McpV2InstanceView> = emptyList(),
    val warnings: List<String> = emptyList(),
    val requiresInstall: Boolean = false,
)

@Serializable
data class McpV2RuntimeSnapshot(
    val schemaVersion: Int = 2,
    val hostId: String = "local",
    val revision: Int = 0,
    val hub: HubStats = HubStats(),
    val watcherActive: Boolean = false,
    val watchedDirs: Int = 0,
    val agentStats: List<AgentStat> = emptyList(),
) {
    @Serializable
    data class HubStats(
        val upstreams: Int = 0,
        val connected: Int = 0,
        val activeProcesses: Int = 0,
    )

    @Serializable
    data class AgentStat(
        val agentId: String,
        @SerialName("protocol") val protocolName: String = "",
        val supportsSessionMcp: Boolean = false,
        val nativeCount: Int = 0,
        val managedCount: Int = 0,
        val disabledCount: Int = 0,
    ) {
        val id get() = agentId
    }
}

// Validate the authority before a renderer makes any network request.
internal fun isPublicHttpsUrl(value: String): Boolean {
    val uri = runCatching { java.net.URI(value) }.getOrNull() ?: return false
    val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
    if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null || uri.port == 0 || uri.port > 65535) return false
    val sensitiveQuery = Regex("(?i)token|secret|passw|cookie|api.?key|credential|authorization|signature|^sig$")
    if (uri.query.orEmpty().split('&', ';').any { sensitiveQuery.containsMatchIn(it.substringBefore('=')) }) return false
    if (!host.contains('.') || !host.substringAfterLast('.').matches(Regex("[a-z]{2,63}|xn--[a-z0-9-]+"))) return false
    return listOf("localhost", "local", "localdomain", "lan", "internal", "intranet", "home", "corp",
        "private", "test", "invalid", "example", "onion", "arpa", "svc", "cluster", "intra",
        "nip.io", "sslip.io", "xip.io", "localtest.me", "lvh.me", "localhost.direct")
        .none { host == it || host.endsWith(".$it") }
}

@Serializable
data class ManagedMarket(
    val registryStatus: String? = null,
    val registryError: String? = null,
    val registryName: String? = null,
    val customRegistryUrl: String? = null,
    val autoUpdatePlugins: Boolean? = null,
    val updatablePluginCount: Int? = null,
    val platforms: List<Item>,
    val workspaceApps: List<Item> = emptyList(),
) {
    @Serializable
    data class Item(
        val id: String,
        val kind: String? = null,
        val name: String,
        val author: String? = null,
        val description: String? = null,
        val origin: String? = null,
        val builtin: Boolean? = null,
        val installed: Boolean? = null,
        val enabled: Boolean? = null,
        val hasRemotePackage: Boolean? = null,
        val version: String? = null,
        val installedVersion: String? = null,
        val availableVersion: String? = null,
        val updateAvailable: Boolean? = null,
        val ui: WorkspaceAppDescriptor.UI? = null,
        val icon: String? = null,
    ) {
        val safeIconUrl: String? get() = icon?.takeIf(::isPublicHttpsUrl)
        val isWorkspaceApp: Boolean get() = kind == "workspace-app"
        val hasUI: Boolean get() = !ui?.entry.isNullOrBlank()
    }
}

@Serializable
data class ManagedAccounts(
    val platforms: List<Platform>,
) {
    @Serializable
    data class Account(
        val platform: String,
        val endpoint: String? = null,
        val account: String,
        val current: Boolean? = null,
        val label: String? = null,
        val status: String? = null,
        val recommendations: List<String>? = null,
        val user: User? = null,
    ) {
        @Serializable
        data class User(
            val id: String? = null,
            val name: String? = null,
        )

        val id get() = "$platform/${endpoint.orEmpty()}/$account"
        val display get() = listOfNotNull(label, user?.name, account).firstOrNull { it.isNotEmpty() } ?: account
        val statusText get() = when (status) {
            "healthy" -> "登录正常"
            "warning" -> "即将过期"
            "expired" -> "已失效"
            "cooldown" -> "冷却中"
            else -> "未知"
        }
    }

    @Serializable
    data class Platform(
        val platformId: String,
        val name: String,
        val supportsChromeCapture: Boolean? = null,
        val accounts: List<Account>,
    ) {
        val id get() = platformId
    }
}

@Serializable
data class ManagedProjects(
    val projects: List<Project>,
) {
    @Serializable
    data class Project(
        val id: String,
        val name: String,
        val path: String? = null,
        val isGit: Boolean? = null,
        val branch: String? = null,
        val exists: Boolean? = null,
        val shareGit: Boolean? = null,
        val shareExports: Boolean? = null,
    )
}

@Serializable
data class ProjectFolder(
    val entries: List<Entry>,
) {
    @Serializable
    data class Entry(
        val name: String,
        val relPath: String,
        val isDir: Boolean,
        val size: Double? = null,
    ) {
        val id get() = relPath
    }
}

@Serializable
data class ManagedUsage(
    val ranges: Map<String, Range>,
) {
    @Serializable
    data class Bucket(
        val totalTokens: Double? = null,
        val inputTokens: Double? = null,
        val outputTokens: Double? = null,
        val cacheReadTokens: Double? = null,
        val cacheWriteTokens: Double? = null,
        val requests: Double? = null,
    )

    @Serializable
    data class Agent(
        val agentId: String,
        val totalTokens: Double? = null,
    ) {
        val id get() = agentId
    }

    @Serializable
    data class Model(
        val agentId: String,
        val model: String,
        val totalTokens: Double? = null,
    ) {
        val id get() = agentId + model
    }

    @Serializable
    data class Point(
        val key: String,
        val label: String? = null,
        val totalTokens: Double? = null,
        val byAgent: Map<String, Double>? = null,
    ) {
        val id get() = key
    }

    @Serializable
    data class Range(
        val bucket: Bucket,
        val previousBucket: Bucket? = null,
        val byAgent: List<Agent>? = null,
        val byModel: List<Model>? = null,
        val series: List<Point>? = null,
    )
}

@Serializable
data class UsageSessionItem(
    val sessionKey: String,
    val agentId: String,
    val model: String? = null,
    val project: String? = null,
    val day: String? = null,
    val lastAt: String? = null,
    val totalTokens: Double? = null,
    val requests: Double? = null,
    val cacheHitRate: Double? = null,
) {
    val id get() = sessionKey
}

@Serializable
data class UsageSessionsResponse(
    val items: List<UsageSessionItem>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    val totalPages: Int,
)

@Serializable
data class ManagedProviders(
    val agents: Map<String, AgentSlot>,
    val ccSwitch: Boolean? = null,
    val savedId: String? = null,
    val syncedAgents: List<String>? = null,
) {
    @Serializable
    data class Item(
        val id: String,
        val name: String,
        val note: String? = null,
        val web: String? = null,
        val base: String? = null,
        val keyTail: String? = null,
        val protocol: String? = null,
        val models: JSONValue? = null,
        val custom: Boolean? = null,
        val modelList: List<String>? = null,
        val source: String? = null,
        val keyField: String? = null,
        val icon: String? = null,
    ) {
        val protocolName get() = protocol
        val modelSummary: String? get() {
            val names = (modelList.orEmpty() + listOfNotNull(models?.string) +
                models?.array.orEmpty().mapNotNull { it.string } +
                listOf("sonnet", "opus", "haiku", "default").mapNotNull { models?.get(it)?.string })
                .map(String::trim).filter(String::isNotEmpty).distinct()
            if (names.isEmpty()) return null
            return names.take(3).joinToString(" · ") + if (names.size > 3) " +${names.size - 3}" else ""
        }
    }

    @Serializable
    data class AgentSlot(
        val file: String? = null,
        val current: String? = null,
        val unsaved: String? = null,
        val unsavedTail: String? = null,
        val unsavedBase: String? = null,
        val items: List<Item>,
        val error: String? = null,
    )
}

@Serializable
data class AgentLoginStatus(
    val state: String? = null,
    val supported: Boolean? = null,
    val signedIn: Boolean? = null,
    val account: String? = null,
    val url: String? = null,
    val code: String? = null,
    val paste: Boolean? = null,
    val error: String? = null,
)

@Serializable
data class ProviderTestResult(
    val status: String,
    val ms: Int? = null,
    val code: Int? = null,
    val base: String? = null,
    val models: List<String>? = null,
)

@Serializable
data class CcSwitchPreviewResponse(
    val items: List<Item>,
) {
    @Serializable
    data class Item(
        val id: String,
        val agentId: String,
        val name: String,
        val base: String? = null,
        val keyTail: String? = null,
        val note: String? = null,
        val compatible: Boolean,
        val imported: Boolean,
    )
}

@Serializable
data class ManagedMemory(
    val enabled: Boolean,
    val items: List<Item>,
) {
    @Serializable
    data class Item(
        val id: String,
        val text: String,
        val projectId: String? = null,
        val agentId: String? = null,
        val at: String? = null,
    )
}

@Serializable
data class ManagedGoogleEnvelope(val google: ManagedGoogle) {
    // Kept for callers declaring the old status type.
    interface Status {
        val available: Boolean
        val connected: Boolean
        val expired: Boolean?
        val signingIn: Boolean?
        val email: String?
        val services: List<ManagedGoogle.Service>
        val enabledServiceIds: List<String>?
    }
}

@Serializable
data class ManagedGoogle(
    override val available: Boolean,
    override val connected: Boolean,
    override val expired: Boolean? = null,
    override val signingIn: Boolean? = null,
    override val email: String? = null,
    override val services: List<Service> = emptyList(),
    override val enabledServiceIds: List<String>? = null,
) : ManagedGoogleEnvelope.Status {
    @Serializable
    data class Service(
        val id: String,
        val name: String,
        val description: String? = null,
        val granted: Boolean = false,
        val enName: String? = null,
        val enDescription: String? = null,
        val kind: String? = null,
        val group: String? = null,
        val enabled: Boolean? = null,
    )
}

@Serializable
data class DoctorReport(
    val checks: List<Check>,
) {
    @Serializable
    data class Check(
        val name: String,
        val ok: Boolean,
        val message: String,
    ) {
        val id get() = name
    }
}

@Serializable
data class LoginWindow(
    val sessionId: String,
    val platform: String,
)
