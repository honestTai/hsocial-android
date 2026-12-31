package app.hsocial.mobile.app

import app.hsocial.mobile.core.ManagePage

/**
 * 全局导航目标（1:1 复刻 iOS AppRoute.swift，压入二级页面后自动隐藏底部导航栏）。
 */
sealed interface AppRoute {
    data class Session(val hostId: String, val viaHostId: String?, val sessionId: String) : AppRoute
    data class Bot(val hostId: String, val viaHostId: String?, val botId: String) : AppRoute
    data class File(
        val hostId: String,
        val viaHostId: String?,
        val target: String,
        val name: String,
        val sessionId: String? = null,
        val worktreePath: String? = null,
        val projectId: String? = null,
    ) : AppRoute
    data object LiveTopology : AppRoute
    data class NewSession(
        val hostId: String,
        val projectId: String?,
        val projectName: String?,
        val prompt: String = "",
    ) : AppRoute
    data object Inbox : AppRoute
    data object Computers : AppRoute
    data class Manage(
        val hostId: String,
        val page: ManagePage,
        val folder: ManagePage.Folder? = null,
    ) : AppRoute
    data class PluginApp(
        val hostId: String,
        val pluginId: String,
        val title: String,
    ) : AppRoute
    data class Schedules(val hostId: String) : AppRoute
    data class Files(val hostId: String?) : AppRoute
    data class RemoteScreen(val hostId: String) : AppRoute
    data class RemoteTerminal(val hostId: String, val terminalId: String?) : AppRoute
    data class RemoteBrowser(val hostId: String, val browserId: String?) : AppRoute
}

enum class RootTab {
    Chats,
    Remote,
    Bots,
    Me,
}
