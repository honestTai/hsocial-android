package app.hsocial.mobile

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.base64URL
import app.hsocial.mobile.core.store.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.util.Base64

class WorkspaceTest {
    @get:Rule val temp = TemporaryFolder()
    private fun route(host: String, usable: Boolean, via: String? = null, grant: String? = null) = ControlTarget(
        host, via, via, host, "linux", false, usable, usable, "LAN", grant = grant, sessionCount = 0, runningCount = 0, pendingCount = 0)
    private fun json(raw: String) = JSONValue.decodeFromByteArray(raw.encodeToByteArray())

    @Test fun dynamicValuesAndWelcomeWireKeys() {
        val original = json("""{"protocol":1,"host":{"name":"Studio","platform":"darwin","version":"1","hostId":"abc"},"screenShare":true,"data":[1,null,false,"2.5"]}""")
        val welcome = original.decode<WelcomePayload>()
        assertEquals(1, welcome.protocolVersion)
        assertEquals("Studio", welcome.host.name)
        assertEquals(1, JSONValue.from(welcome)["protocol"]?.int)
        assertEquals(original, JSONValue.decodeFromByteArray(original.encodeToByteArray()))
        val values = original["data"]!!.array!!
        assertEquals("1", values[0].string)
        assertEquals(JSONValue.Null, values[1])
        assertEquals(false, values[2].bool)
        assertEquals(2.5, values[3].double!!, 0.0)
        assertNull(original["missing"])
        assertEquals("x", JSONValue.from(mapOf("k" to JSONValue.Str("x")))["k"]?.string)
        assertEquals(listOf(JSONValue.Null), JSONValue.from(listOf(JSONValue.Null)).array)
        assertEquals("42", json("""{"word":"热","tag":42}""").decode<HotKeyword>().tagText)
        assertEquals("unknown", json("""{"id":"e","at":"0","kind":"future"}""").decode<SessionEntry>().kind.name)
        val action = json("""{"ok":true,"action":"steer","queuedPrompts":[{"id":"q","at":"1","text":"run","deliveryUncertain":true}]}""").decode<QueueActionResponse>()
        assertEquals(true, action.queuedPrompts?.first()?.deliveryUncertain)
    }
    @Test fun routePriorityAndCeilings() {
        val offline = route("x", false)
        val another = route("y", true)
        val first = route("x", false, "hub")
        val live = route("x", true, "hub")
        val direct = route("x", true, grant = "confirm_writes")
        assertEquals(listOf(live, another), ControlTarget.preferredRoutes(listOf(offline, another, first, live)))
        assertEquals(listOf(direct), ControlTarget.preferredRoutes(listOf(first, live, direct, offline)))
        assertEquals(listOf(offline), ControlTarget.preferredRoutes(listOf(first, offline)))
        assertEquals(PermissionMode.confirmWrites, direct.mobilePermission(PermissionMode.full))
        assertEquals(PermissionMode.readonly, direct.mobilePermission(null))
        assertEquals(PermissionMode.readonly, PermissionMode.tighter("full", "future"))
        assertEquals(PermissionMode.confirmWrites, PermissionMode.tighter("full", "confirm_writes"))
        assertEquals("\"confirm_writes\"", wireJson.encodeToString(PermissionMode.confirmWrites))
        assertEquals(listOf(PermissionMode.readonly, PermissionMode.confirmWrites), direct.allowedPermissions)
        assertTrue(direct.hostsAssistants)
        assertFalse(direct.copy(platform = "darwin").hostsAssistants)
    }
    @Test fun scopedPathsAndGitPayloads() {
        fun target(path: String, project: String? = "p", full: Boolean = true) = RemoteFileMeta.target(path, project, "s", full)
        assertEquals("project-exports/p/a.pdf", target("./exports/a.pdf", full = false))
        assertEquals("exports/a.pdf", target("exports/a.pdf", null))
        assertEquals("project-files/p/src/a.md", target("./src/a.md"))
        assertEquals("session-files/s//tmp/a.md", target("/tmp/a.md"))
        assertEquals("session-files/s/C:/notes.md", target("C:/notes.md"))
        assertEquals("session-files/s/notes.md", target("notes.md", null))
        assertEquals("workspace/a.md", target("workspace/a.md"))
        assertEquals("src/a.md", target("src/a.md", full = false))
        val branches = json("""{"projectId":"p","isGit":true,"head":"123456789","local":[],"remote":[],"occupied":["main"]}""").decode<GitBranchesState>()
        assertEquals("HEAD · 1234567", branches.display)
        assertNull(branches.shareGit)
        assertTrue("main" in branches.occupied)
        val changes = json("""{"projectId":"p","changedFiles":[{"path":"src/页面 [v2].kt","code":"MM","staged":true,"unstaged":true}],"limited":false}""").decode<GitChangesSummary>()
        assertTrue(changes.changedFiles.single().unstaged)
        assertEquals("src/页面 [v2].kt", changes.changedFiles.single().id)
        val diff = GitDiffPayload("p", "x", "+change", false, true)
        assertEquals(diff, JSONValue.from(diff).decode<GitDiffPayload>())
    }
    @Test fun projectOrderOrphansAndStablePriorities() {
        val projects = listOf(ExecutionWorkspace.Project("b", "B", true, "main"), ExecutionWorkspace.Project("a", "A", exists = false))
        val sessions = listOf(digestRow("new", "3").copy(projectId = "b"), digestRow("run").copy(projectId = "b", running = true),
            digestRow("wait").copy(projectId = "b", questionCount = 1), digestRow("gone").copy(projectId = "x", projectName = "X"), digestRow("loose"))
        val folders = ConversationFolder.group(projects, sessions)
        assertEquals(listOf("b", "a", "x", null), folders.map { it.projectId })
        assertEquals(listOf("wait", "run", "new"), folders[0].sessions.map { it.id })
        assertEquals(listOf(true, false, false, true), folders.map { it.available })
        assertEquals("main", folders.first().branch)
        assertEquals(1, folders.first().waitingCount)
        assertEquals(1, folders.first().runningCount)
        assertTrue(ConversationFolder.group(null, sessions).all { it.available })
        assertEquals("", ConversationFolder.group(emptyList(), emptyList()).single().id)
    }
    @Test fun scheduledSubagentsDepthCyclesAndLegacyTitles() {
        val root = digestRow("root").copy(title = "[Mac] [定时：日报] 内容", scheduleId = "abc")
        val child = digestRow("child").copy(parentSessionId = "root", running = true)
        val grand = digestRow("nested").copy(parentSessionId = "child", questionCount = 2)
        val normal = digestRow("user")
        val split = SessionDigest.partitionBySchedule(listOf(grand, normal, root, child))
        assertEquals(listOf(normal), split.normal)
        assertEquals(listOf(grand, root, child), split.scheduled)
        val group = ScheduledSessionGroup.group(split.scheduled).single()
        assertEquals("id:abc", group.id)
        assertEquals("日报", group.title)
        val tree = group.sessionTree.single()
        assertEquals(2, tree.descendantCount)
        assertTrue(tree.anyDescendantRunning && tree.anyDescendantNeedsYou)
        assertTrue(SessionDigest.hasScheduledTitlePrefix("[bot] [定时诊断] test"))
        assertEquals("每周", SessionDigest.strippedScheduleTitle("[定时:每周] 忽略"))
        val cycle = listOf(digestRow("a").copy(parentSessionId = "b"), digestRow("b").copy(parentSessionId = "a"))
        assertEquals(1, ConversationFolder.buildSessionTree(cycle).single().descendantCount)
        val chain = (0..6).map { digestRow("$it").copy(parentSessionId = "${it - 1}") }
        assertEquals(listOf(4, 1), SessionDigest.buildSessionTree(chain).map { it.descendantCount })
    }
    @Test fun draftsAnswersAndLocalPermissions() {
        val q = AgentQuestion("q", kind = "multi", options = listOf(AgentQuestion.Option("a", "甲"), AgentQuestion.Option("b", "乙", recommended = true)))
        val draft = QuestionDraft(q)
        assertEquals(listOf("b"), draft.picked)
        draft.toggle("a", q)
        draft.custom = "  备注 "
        val entry = SessionEntry("ask", kind = EntryKind.question, at = "1", status = "pending", questions = listOf(q), answers = mapOf(q.id to draft.answer(q)!!))
        assertEquals("甲、乙、备注", entry.answerText(q))
        assertEquals("b (备注)", QuestionDraft(q.copy(kind = "single")).apply { custom = "备注" }.answer(q.copy(kind = "single"))?.string)
        val number = AgentQuestion("n", kind = "number", required = false)
        assertTrue(QuestionDraft().isReady(number))
        assertFalse(QuestionDraft(custom = "NaN").isReady(number))
        val edit = SessionEntry("edit", kind = EntryKind.permission, at = "1", status = "pending")
        val detail = sessionBody("").copy(entries = listOf(entry, edit, edit.copy(id = "local", localOnly = true)),
            plan = json("""{"entries":[{"status":"completed","content":"one"},{"status":"in_progress","content":"two"}]}"""),
            usage = json("""{"contextUsed":102,"contextSize":100}"""))
        assertEquals(listOf(entry), detail.pendingQuestions)
        assertEquals(listOf(edit), detail.pendingPermissions)
        assertEquals(PlanProgress(1, 2, "two"), detail.planProgress)
        assertEquals("1-two", detail.planSteps.last().id)
        assertEquals(1.0, detail.contextFraction!!, 0.0)
        val permission = PendingPermission("p", "ls", "1", onceOnly = true)
        assertFalse(permission.accepts("allow_always"))
        val items = NeedsYouItem.all(digestRow("s").copy(pending = listOf(permission), questionCount = 1), "h", hostName = "Mac", hostPlatform = "darwin")
        assertTrue(items.first().fitsQuickApproval)
        assertTrue(items.last().isQuestion)
        assertFalse(items.last().fitsQuickApproval)
    }
    @Test fun agentsWorkspaceAndIdenticalRetryOnly() {
        val agents = json("""{"agents":[{"id":"a","name":"A","installed":true,"models":[{"id":"m","name":"M"}],"defaultModel":"m"},{"id":"b","name":"B","installed":false,"models":[],"defaultModel":""}],"defaultAgent":"b"}""").decode<AgentsResponse>()
        assertEquals("a", agents.preferred?.id)
        assertEquals("m", agents.preferred?.model("absent")?.id)
        val workspace = json("""{"projects":[{"id":"p","name":"Demo"}],"projectId":"p","agentId":"a","mcpServers":[{"id":"media","name":"Media"}],"skills":[]}""").decode<ExecutionWorkspace>()
        assertEquals(workspace.projectId, workspace.projects.single().id)
        val attempt = PromptAttempt()
        val task = mapOf("prompt" to JSONValue.Str("go"))
        val first = attempt.prepare(task)
        assertEquals(first, attempt.prepare(task))
        val next = attempt.prepare(task + ("mcpServerIds" to JSONValue.Array(emptyList())))
        assertNotEquals(first["clientRequestId"], next["clientRequestId"])
        assertNotEquals(first, attempt.prepare(task))
        assertTrue(AgentRetry(3, 503).label.contains("HTTP 503"))
    }
    @Test fun meshIntroductionAndLegacyRelayMigration() {
        val key = ByteArray(32) { 5 }
        val route = MeshPeerInfo.DirectRoute(key.base64URL, listOf("PC.local:42", "bad"), listOf("https://Relay.example/", "https://example.org#x"))
        val peer = MeshPeerInfo("peer", "Server", "linux", online = true, direct = route)
        val hub = KnownHost("hub", key, name = "Mac", headless = true)
        assertEquals("macOS", hub.platformDisplayName)
        assertFalse(hub.isLinuxNode)
        val candidates = listOf(peer, peer.copy(hostId = "known"), peer.copy(revoked = true), peer.copy(direct = null), peer.copy(direct = route.copy(hostStatic = "bad")))
        val host = KnownHost.introduced(hub, candidates, setOf("known")).single()
        assertEquals("hub", host.introducedBy)
        assertEquals(listOf("pc.local:42"), host.addresses)
        assertTrue(host.headless)
        assertEquals(listOf("https://relay.example"), host.effectiveRelays)
        assertTrue(KnownHost.introduced(host, candidates, emptySet()).isEmpty())
        assertTrue(KnownHost.introduced(hub.copy(wasRemoved = true), candidates, emptySet()).isEmpty())
        val dir = temp.newFolder()
        val store = KnownHostStore(dir)
        val file = dir.resolve("hsocial/known-hosts.json")
        checkNotNull(file.parentFile).mkdirs()
        file.writeText("""{"version":1,"hosts":[{"hostId":"a","name":"Old","hostStatic":"${Base64.getEncoder().encodeToString(key)}","pairedAt":0,"relays":["https://Host/","https://Host/#bad"],"relayPolicy":"custom","customRelayOrigin":"https://other"}]}""")
        val legacy = store.load().single()
        assertEquals(KnownHost.RelayPolicy.followHost, legacy.relayPolicy)
        assertEquals(listOf("https://host", "https://other"), legacy.effectiveRelays)
        assertEquals(Instant.parse("2001-01-01T00:00:00Z"), legacy.pairedAt)
        assertFalse(file.readText().contains("#bad"))
        store.save(listOf(host))
        val loaded = store.load().single()
        assertEquals(host, loaded)
        assertEquals(host.introducedBy, loaded.introducedBy)
        assertArrayEquals(key, loaded.hostStatic)
    }
    @Test fun scheduleRoundTripsWindowsLegacyPreviewAndMutationRules() {
        val weekly = ScheduleVisualDraft.from(ScheduleTrigger("cron", "15 8 * * 1-5,7", timezone = "UTC"))
        assertEquals(ScheduleVisualFrequency.weekly, weekly.frequency)
        assertEquals("15 8 * * 0,1,2,3,4,5", weekly.toTriggerJSON()["expr"]?.string)
        assertEquals(ScheduleVisualFrequency.monthly, ScheduleVisualDraft.from(ScheduleTrigger("cron", "1 2 3 * *")).frequency)
        assertEquals(ScheduleVisualFrequency.cron, ScheduleVisualDraft.from(ScheduleTrigger("cron", "*/15 * * * *")).frequency)
        val interval = ScheduleVisualDraft.from(ScheduleTrigger("interval", everyMinutes = 2000,
            activeWindow = ScheduleActiveWindow("22:10", "07:15", listOf(5, 2))))
        assertFalse(interval.isActiveWindowValid)
        val result = JSONValue.Object(interval.toTriggerJSON()).decode<ScheduleTrigger>()
        assertEquals(1440, result.everyMinutes)
        assertEquals(listOf(2, 5), result.activeWindow?.days)
        val once = ScheduleVisualDraft.from(ScheduleTrigger("once", runAt = "2026-01-01T00:00:00.123Z"))
        assertEquals("2026-01-01T00:00:00Z", once.toTriggerJSON()["runAt"]?.string)
        assertTrue(ScheduleVisualDraft.from(ScheduleTrigger("once", runAt = "?" )).parseFailed)
        val preview = json("""{"runs":[{"iso":"x","local":"y","ts":10},{"iso":"z","ts":12},{"iso":"a","local":"b","localText":"c","ts":14}]}""").decode<SchedulePreviewResponse>()
        assertEquals(listOf("y", "z", "c"), preview.runs.map { it.local })
        assertNull(JSONValue.from(preview.runs.first())["local"])
        assertEquals("1m 2s", ScheduleDateFormat.duration(62000))
        assertEquals("2 分钟后", ScheduleDateFormat.nextLabel("1970-01-01T00:02:00Z", Instant.EPOCH))
        val job = ScheduleJob("j", "daily", enabled = true, trigger = result, executor = ScheduleExecutor("shell_command"))
        val target = route("x", true, grant = "confirm_writes")
        assertFalse(job.canMutate(target))
        assertTrue(job.canMutate(target.copy(grant = "full")))
        assertTrue(job.copy(executor = ScheduleExecutor("agent_session")).canMutate(target))
        assertFalse(job.canMutate(target.copy(grant = "full", usable = false)))
    }
    @Test fun botAndManagementWireCompatibility() {
        assertEquals("a\n\nb", BotTextSanitizer.stripActionTags("a\n\n<<<BOT_MEMORY:line\nvalue>>>\nb"))
        assertEquals("hello", BotTextSanitizer.stripContextHeader("[数字员工身份]\n=== 本次指令 ===\n hello"))
        val draft = json("""{"id":"d","botId":"b","botHandle":"h","botName":"bot","title":"title","platform":"google","actionType":"email","content":"hello","email":{"to":["test@example.org"]},"status":"pending","createdAt":"1"}""").decode<BotDraftApproval>()
        assertTrue(draft.isEmail)
        assertEquals("发送邮件", draft.actionLabel)
        val snapshot = json("""{"bots":[],"drafts":[],"signIns":{"a":false,"b":null}}""").decode<BotsSnapshot>()
        assertTrue(snapshot.signedOut("a"))
        assertFalse(snapshot.signedOut("b"))
        assertFalse(snapshot.signedOut("unknown"))
        assertEquals(11, ManagePage.hub.size)
        assertEquals(PermissionMode.full, ManagePage.projects.needs)
        assertEquals(PermissionMode.readonly, ManagePage.tools.needs)
        assertEquals("src", ManagePage.folder("p", "repo", "folder/src").title)
        val provider = json("""{"id":"x","name":"Vendor","protocol":"v1","models":{"sonnet":"","opus":"m"}}""").decode<ManagedProviders.Item>()
        assertEquals("v1", provider.protocolName)
        assertEquals("m", provider.modelSummary)
        assertTrue(ManagedPlugin("x", "X", enabled = true, missingEnvKeys = listOf("missing")).needsAttention)
        assertEquals("登录正常", ManagedAccounts.Account("x", account = "id", status = "healthy").statusText)
        assertEquals("name", ManagedAccounts.Account("x", account = "id", user = ManagedAccounts.Account.User(name = "name")).display)
    }
    @Test fun legacyBotDefaultsAssistantSelectionAndAccountHints() {
        val bot = json("""{
            "id":"b1","handle":"a","name":"助理","avatar":"sparkles","accent":"#2563EB",
            "description":"","roleMarkdown":"","enabled":true,"agentId":"codex","modelId":"m",
            "targetHostId":"local","permissionCeiling":"confirm_writes","requireApprovalForWrites":true,
            "allowedPlatforms":[],"rateLimits":{"maxActionsPerHour":10,"maxActionsPerDay":50,"cooldownSec":0},
            "circuitBreaker":{"tripped":false},"memory":[],"workLedger":[],
            "stats":{"totalRuns":0,"todayRuns":0,"hourRuns":0},"createdAt":"0","updatedAt":"0"
        }""").decode<BotSummary>()
        assertNull(bot.needs)
        assertNull(bot.routines)
        assertTrue(bot.baseIsAuto)
        assertEquals(0x2563ebu, bot.accentColorHex)
        val items = listOf(HostedBotItem("mac", hostName = "Mac", hostPlatform = "darwin", bot = bot),
            HostedBotItem("vps", hostName = "Linux", hostPlatform = "linux", bot = bot.copy(id = "b2")))
        assertEquals(items[0], MainAssistantSelector.pick(items, "mac:b1") { it.hostId == "vps" })
        assertEquals(items[1], MainAssistantSelector.pick(items, null) { it.hostId == "vps" })
        assertEquals(items[0], MainAssistantSelector.pick(items, null) { false })
        val agent = AgentInfo(id = "codex", name = "Codex", installed = true, models = emptyList(), defaultModel = "")
        val snapshot = BotsSnapshot(listOf(bot), emptyList(), signIns = mapOf("codex" to false))
        assertFalse(snapshot.baseNeedsAccount(bot, emptyList()))
        assertTrue(snapshot.baseNeedsAccount(bot, listOf(agent)))
        assertFalse(snapshot.baseNeedsAccount(bot, listOf(agent, agent.copy(id = "other"))))
        assertTrue(snapshot.baseNeedsAccount(bot.copy(agentAuto = false), listOf(agent, agent.copy(id = "other"))))
    }

    @Test fun scheduleSnapshotAndManagementEnvelopes() {
        val snapshot = json("""{
          "revision":7,"settings":{"maxConcurrent":3,"pausedAll":false},
          "counts":{"total":1,"enabled":1,"running":0,"attention":1},
          "lastChange":{"action":"created","sourceSessionId":"s"},
          "jobs":[{"id":"j","name":"check","enabled":true,"origin":"mcp",
            "trigger":{"kind":"interval","everyMinutes":15,"timezone":"UTC"},
            "executor":{"kind":"shell_command","escalate":{"onNonZeroExit":true,"agentPrompt":"diagnose"}},
            "state":{"circuitTripped":true}}]
        }""").decode<SchedulesSnapshot>()
        assertEquals("s", snapshot.lastChange?.sourceSessionId)
        assertTrue(snapshot.jobs.single().isAiCreated && snapshot.jobs.single().needsAttention)
        assertEquals("零 Token · 异常唤醒 AI", snapshot.jobs.single().executorBadge)
        assertEquals(snapshot, JSONValue.from(snapshot).decode<SchedulesSnapshot>())
        val usage = json("""{"items":[{"sessionKey":"s1","agentId":"a","cacheHitRate":82.5}],"total":1,"page":1,"pageSize":15,"totalPages":1}""").decode<UsageSessionsResponse>()
        assertEquals("s1", usage.items.single().id)
        assertEquals(82.5, usage.items.single().cacheHitRate!!, 0.0)
        val google = json("""{"google":{"available":true,"connected":true,"services":[{"id":"gmail","name":"Gmail","granted":true}]}}""").decode<ManagedGoogleEnvelope>()
        assertTrue(google.google.services.single().granted)
        val market = json("""{"platforms":[{"id":"x","name":"X","installed":true,"updateAvailable":true}]}""").decode<ManagedMarket>()
        assertEquals(true, market.platforms.single().updateAvailable)
        val memory = json("""{"enabled":true,"items":[{"id":"m","text":"example","projectId":null}]}""").decode<ManagedMemory>()
        assertNull(memory.items.single().projectId)
    }
}
