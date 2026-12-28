package app.hsocial.mobile

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import kotlin.test.*
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SchedulerAndDeviceManageTest {
    private val job =
        ScheduleJob(
            "j",
            "night",
            enabled = true,
            origin = "mcp",
            trigger = ScheduleTrigger("cron", "0 1 * * *"),
            executor = ScheduleExecutor("shell_command"),
            running = true,
        )

    private fun snapshot(revision: Int) =
        SchedulesSnapshot(
            revision = revision,
            settings = ScheduleSettings(2, false),
            counts = ScheduleCounts(1, 1, 1, 2),
            jobs = listOf(job),
            lastChange = ScheduleLastChange("created", job, sourceSessionId = "s"),
        )

    @Test
    fun staleRevisionAndReceiptCleanup() {
        val model = AppModel(listOf(testHost()))
        val rt = model.runtimes.single()
        rt.applySchedulesSnapshot(snapshot(3))
        rt.applySchedulesSnapshot(snapshot(2))
        assertEquals(3, rt.schedulesSnapshot?.revision)
        assertEquals(2, model.totalScheduleAttentionCountFlow.value)
        assertEquals("j", model.aiScheduleReceipt("hub", "s")?.jobId)
        rt.applySchedulesSnapshot(
            snapshot(4).copy(lastChange = ScheduleLastChange("deleted", jobId = "j"))
        )
        assertNull(model.aiScheduleReceipt("hub", "s"))
        model.removeHost("hub")
        assertEquals(0, model.totalScheduleAttentionCount)
    }

    @Test
    fun shellRequiresFullGrantAndAgentRespectsCeiling() {
        assertTrue(job.canMutate(testTarget()))
        assertFalse(job.canMutate(testTarget(grant = "confirm_writes")))
        val agent =
            job.copy(executor = ScheduleExecutor("agent"), permissionMode = "confirm_writes")
        assertTrue(agent.canMutate(testTarget(grant = "confirm_writes")))
        assertFalse(agent.canMutate(testTarget(grant = "readonly")))
        assertFalse(
            agent.copy(permissionMode = "full").canMutate(testTarget(grant = "confirm_writes"))
        )
    }

    @Test
    fun presentationPrioritizesPendingAndCountsShell() {
        val target = testTarget("peer", "hub")
        val item =
            NeedsYouItem(
                "peer",
                "hub",
                "hub",
                "server",
                "linux",
                "s",
                "task",
                "a",
                PendingPermission("p", "git status", "1"),
            )
        fun presentation(items: List<NeedsYouItem>) =
            AppModel.resolveLiveActivityPresentation(
                listOf(target),
                items,
                1,
                { emptyList() },
                { _, _ -> null },
                { snapshot(1) },
            )!!
        val shell = presentation(emptyList())
        assertTrue(shell.isSchedule)
        assertEquals("schedules", shell.routeKind)
        val p = presentation(listOf(item))
        assertTrue(p.canAllow)
        assertEquals(2, p.pendingCount)
        assertEquals(1, p.runningCount)
        assertFalse(
            presentation(listOf(item.copy(permission = item.permission.copy(destructive = true))))
                .canAllow
        )
        assertNull(presentation(listOf(item.copy(questionCount = 1))).permissionId)
    }

    @Test
    fun visualCronAndLegacyPreview() {
        val trigger = ScheduleVisualDraft(hour = 8, minute = 30).toTriggerJSON()
        val draft = ScheduleVisualDraft.from(JSONValue.Object(trigger).decode())
        assertEquals(8, draft.hour)
        assertEquals(30, draft.minute)
        assertEquals(
            "night",
            wireJson
                .decodeFromString<SchedulePreviewRun>("""{"ts":10,"iso":"0","local":"night"}""")
                .localText,
        )
    }

    @Test
    fun manageBusyAndOfflineErrors() = runTest {
        for (code in listOf("unsupported", "METHOD_NOT_FOUND")) assertEquals(
            "电脑端版本不支持此操作，请更新后重试",
            ManageClient.explain(RemoteError(code, "old")),
        )
        val model = AppModel(listOf(testHost()))
        val client = ManageClient(model, "hub")
        assertFalse(client.canEdit)
        assertTrue(client.run("a") { assertFalse(client.run("b") { fail() }) })
        assertFalse(client.run("offline") { client.send("doctor") })
        assertNull(client.busy)
        assertTrue(model.toastFlow.value!!.isError)
    }

    @Test
    fun mcpV2ScopeToggleNeverCollapsesEmptyToAllAndSnapshotDecodes() {
        val all = listOf("claude-code", "codex")
        val afterDropFirst = McpV2Scope.all.toggling("claude-code", all)
        assertEquals("include", afterDropFirst.mode)
        assertEquals(listOf("codex"), afterDropFirst.ids)

        val afterDropLast = afterDropFirst.toggling("codex", all)
        assertEquals("none", afterDropLast.mode)
        assertFalse(afterDropLast.includes("claude-code"))
        assertFalse(afterDropLast.includes("codex"))

        val afterReAdd = afterDropLast.toggling("claude-code", all)
        assertEquals("include", afterReAdd.mode)
        assertEquals(listOf("claude-code"), afterReAdd.ids)

        val afterFull = afterReAdd.toggling("codex", all)
        assertEquals("all", afterFull.mode)

        val snapshotJson = """
            {
              "schemaVersion": 2,
              "hostId": "local",
              "revision": 7,
              "summary": {"total": 1, "hidden": 0, "enabled": 1, "pending": 0},
              "items": [{
                "id": "inst-gh",
                "definitionId": "github",
                "name": "GitHub",
                "label": "GitHub",
                "description": "GitHub MCP",
                "owner": "agent",
                "catalogId": "github",
                "distribution": "discovered",
                "publisher": "third_party",
                "transport": "stdio",
                "missingTarget": false,
                "credentials": {"envKeys": ["GITHUB_TOKEN"], "headerKeys": [], "missingKeys": []},
                "sources": [{"id": "s1", "label": "Claude Code", "kind": "agent", "agentId": "claude-code", "agentName": "Claude Code", "nativeName": "github", "status": "ok"}],
                "policy": {"mode": "follow_native", "agents": {"mode": "all"}, "projects": {"mode": "all"}, "disabledTools": [], "shareWithOtherAgents": false, "isolation": "session", "hidden": false, "revision": 3},
                "bindings": [{"agentId": "claude-code", "mode": "native", "enforcement": "external", "reasonCode": "follow_native"}],
                "health": {"status": "unchecked", "tools": []},
                "actions": {"canShare": true, "canManage": true, "canToggle": true, "canEditPolicy": true, "canCheck": true, "canRemove": false, "canForget": true, "canEditCredentials": false, "canManageApp": false}
              }],
              "catalog": [{
                "id": "github",
                "name": "GitHub",
                "transport": "stdio",
                "requiredEnvKeys": ["GITHUB_TOKEN"],
                "trusted": true,
                "requiresInstall": true
              }],
              "agentCapabilities": [{"agentId": "claude-code", "protocol": "acp", "supportsSessionMcp": true, "strictMcpConfig": true, "supportsNativeSuppression": true}],
              "sourceErrors": [],
              "migration": {"version": 2, "pending": []}
            }
        """.trimIndent()
        val decoded = wireJson.decodeFromString<McpV2Snapshot>(snapshotJson)
        assertEquals(7, decoded.revision)
        assertEquals(1, decoded.items.size)
        assertEquals("未检测", decoded.items.single().healthBadge().first)
        assertEquals(1, decoded.catalog.single().matchingInstances(decoded.items).size)

        val runtimeJson = """{"schemaVersion":2,"hostId":"local","revision":7,"hub":{"upstreams":2,"connected":1,"activeProcesses":1},"watcherActive":true,"watchedDirs":3,"agentStats":[{"agentId":"claude-code","protocol":"claude-cli","supportsSessionMcp":true,"nativeCount":1,"managedCount":1,"disabledCount":0}]}"""
        val rt = wireJson.decodeFromString<McpV2RuntimeSnapshot>(runtimeJson)
        assertEquals(1, rt.hub.connected)
        assertTrue(rt.watcherActive)
        assertEquals(3, rt.watchedDirs)
        assertEquals(1, rt.agentStats.single().nativeCount)
        assertTrue(ManageClient.newClientRequestId().startsWith("android-"))
    }
}
