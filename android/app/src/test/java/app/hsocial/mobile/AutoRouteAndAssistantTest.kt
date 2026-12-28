package app.hsocial.mobile

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.relay.*
import app.hsocial.mobile.core.store.*
import java.util.Base64
import kotlin.test.*
import org.junit.Test

internal fun testHost(id: String = "hub", platform: String = "darwin") =
    KnownHost(id, ByteArray(32) { 1 }, name = id, platform = platform)

internal fun testTarget(id: String = "hub", via: String? = null, grant: String = "full") =
    ControlTarget(
        id,
        via,
        name = id,
        platform = "linux",
        headless = true,
        online = true,
        usable = true,
        transportLabel = "局域网",
        grant = grant,
        sessionCount = 0,
        runningCount = 0,
        pendingCount = 0,
    )

class AutoRouteAndAssistantTest {
    private val origins =
        listOf("https://a.example", "https://b.example", "https://c.example", "https://d.example")

    @Test
    fun tiesUnreachableAndDroppedOrigins() {
        val times = mapOf(origins[0] to null, origins[1] to 45, origins[2] to 12, origins[3] to 12)
        val ranked = RelaySelector.rank(origins + listOf("https://A.example/", "invalid"), times)
        assertEquals(listOf(2, 3, 1, 0).map(origins::get), ranked)
        val round = RelayRound(origins, times, origins[2])
        assertEquals(
            listOf(3, 1, 0, 2).map(origins::get),
            generateSequence { round.next() }.toList(),
        )
    }

    @Test
    fun switchRequiresBothGainsAndNewOrigin() {
        assertTrue(RelaySelector.shouldSwitchToFasterRelay("a", 100, "b", 70))
        assertFalse(RelaySelector.shouldSwitchToFasterRelay("a", 200, "b", 150))
        assertFalse(RelaySelector.shouldSwitchToFasterRelay("a", 50, "b", 21))
        assertFalse(RelaySelector.shouldSwitchToFasterRelay("a", 100, "a", 20))
        assertEquals("香港中继", RelaySelector.displayName("https://hk-2.example"))
        assertEquals("r.example", RelaySelector.displayName("https://r.example:8844"))
    }

    @Test
    fun usablePeerWinsUntilDirectIsUsable() {
        val direct = testTarget()
        val peer = direct.copy(viaHostId = "p")
        assertEquals(
            peer,
            ControlTarget.preferredRoutes(listOf(direct.copy(usable = false), peer)).single(),
        )
        assertEquals(direct, ControlTarget.preferredRoutes(listOf(peer, direct)).single())
    }

    @Test
    fun introducedPeersCannotIntroduceAnotherHop() {
        val key = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 1 })
        val p =
            MeshPeerInfo(
                "p",
                "peer",
                online = true,
                direct =
                    MeshPeerInfo.DirectRoute(key, addresses = listOf("localhost:9000", "invalid")),
            )
        val introduced =
            KnownHost.introduced(testHost(), listOf(p, p.copy(revoked = true)), emptySet()).single()
        assertEquals(listOf("localhost:9000"), introduced.addresses)
        assertEquals("hub", introduced.introducedBy)
        assertTrue(KnownHost.introduced(introduced, listOf(p), emptySet()).isEmpty())
    }

    @Test
    fun assistantsStayOnServersAndFlowTracksSelection() {
        val model = AppModel(listOf(testHost(), testHost("server", "linux")))
        val bot =
            wireJson.decodeFromString<BotSummary>(
                """{"id":"a","handle":"a","name":"A","avatar":"bot","accent":"#000000","description":"","roleMarkdown":"","enabled":true,"agentId":"a","modelId":"m","targetHostId":"auto","permissionCeiling":"readonly","requireApprovalForWrites":true,"allowedPlatforms":[],"rateLimits":{"maxActionsPerHour":1,"maxActionsPerDay":5,"cooldownSec":1},"circuitBreaker":{"tripped":false},"memory":[],"workLedger":[],"stats":{"totalRuns":0,"todayRuns":0,"hourRuns":0},"createdAt":"0","updatedAt":"1"}"""
            )
        val snap = BotsSnapshot(listOf(bot, bot.copy(id = "b", runningCount = 1)), emptyList())
        model.runtimes.forEach { it.botsSnapshot = snap }
        assertEquals(listOf("b", "a"), model.allBotsFlow.value.map { it.bot.id })
        assertTrue(model.allBots.all { it.hostId == "server" })
        model.rememberOpenedBot("server", "a")
        assertEquals("a", model.mainAssistant?.bot?.id)
        model.scopeHostId = "hub"
        assertTrue(model.scopedBots.isEmpty())
        assertEquals("hub", model.scopeHostIdFlow.value)
    }

    @Test
    fun nullContextNetworkLifecycle() {
        val d = LanDiscovery()
        val calls = mutableListOf<Boolean>()
        d.onNetworkPathChanged = { _, _, _, first -> calls += first }
        d.start()
        d.start()
        d.updatePath(true, true, "wifi")
        d.updatePath(true, true, "wifi")
        d.updatePath(false, false, "none")
        assertEquals(2, d.networkGeneration)
        assertFalse(d.satisfied)
        assertEquals(listOf(true, false), calls)
        d.stop()
        d.updatePath(true, true, "late")
        assertFalse(d.isPathKnown)
    }
}
