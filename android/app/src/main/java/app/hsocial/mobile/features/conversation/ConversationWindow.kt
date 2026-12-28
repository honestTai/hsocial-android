package app.hsocial.mobile.features.conversation

/**
 * 具有稳定起始锚点的分页窗口（1:1 复刻 iOS ConversationWindow.swift）：
 * - 首次进入仅展示最近 pageSize 条；
 * - 后续新消息追加到尾部时不从顶部淘汰已展示的历史，避免视口跳动；
 * - 向前展开时返回展开前首条可见 ID 供滚动协调器恢复视觉锚点。
 */
data class ConversationWindowSlice<T>(
    val displayed: List<T>,
    val hiddenCount: Int,
    val suggestedAnchorId: String?,
)

class ConversationWindowState(
    pageSize: Int = 60,
) {
    var pageSize: Int = maxOf(1, pageSize)
    var anchorItemId: String? = null
        private set

    fun <T> slice(
        items: List<T>,
        idSelector: (T) -> String,
        keepingVisible: String? = null,
    ): ConversationWindowSlice<T> {
        if (items.isEmpty()) return ConversationWindowSlice(emptyList(), 0, null)
        var start = anchorItemId?.let { id -> items.indexOfFirst { idSelector(it) == id }.takeIf { it >= 0 } }
            ?: maxOf(0, items.size - pageSize)
        if (keepingVisible != null) {
            val reqIndex = items.indexOfFirst { idSelector(it) == keepingVisible }
            if (reqIndex >= 0) start = minOf(start, reqIndex)
        }
        val displayed = if (start == 0) items else items.subList(start, items.size)
        return ConversationWindowSlice(
            displayed = displayed,
            hiddenCount = start,
            suggestedAnchorId = displayed.firstOrNull()?.let(idSelector),
        )
    }

    fun pin(id: String) {
        anchorItemId = id
    }

    fun <T> lockInitialAnchorIfNeeded(items: List<T>, idSelector: (T) -> String) {
        if (items.isEmpty()) return
        val existing = anchorItemId
        if (existing != null && items.any { idSelector(it) == existing }) return
        val start = maxOf(0, items.size - pageSize)
        anchorItemId = idSelector(items[start])
    }

    fun <T> expandEarlier(items: List<T>, idSelector: (T) -> String, step: Int? = null): String? {
        if (items.isEmpty()) return null
        val currentStart = anchorItemId?.let { id -> items.indexOfFirst { idSelector(it) == id }.takeIf { it >= 0 } }
            ?: maxOf(0, items.size - pageSize)
        val preservedTopId = idSelector(items[currentStart])
        val nextStart = maxOf(0, currentStart - (step ?: pageSize))
        anchorItemId = idSelector(items[nextStart])
        return preservedTopId
    }

    fun reset() {
        anchorItemId = null
    }
}

enum class ConversationScrollMode {
    InitialLoad,
    Following,
    UserDragging,
    UserDecelerating,
    ReadingHistory,
    RestoringAnchor,
}

sealed interface ConversationScrollCommand {
    data object None : ConversationScrollCommand
    data object JumpBottomImmediate : ConversationScrollCommand
    data object FollowBottomCoalesced : ConversationScrollCommand
    data object ScrollBottomAnimated : ConversationScrollCommand
    data class RestoreTopAnchor(val itemId: String) : ConversationScrollCommand
}

class ConversationScrollState {
    companion object {
        const val DETACH_THRESHOLD: Double = 96.0
        const val REATTACH_THRESHOLD: Double = 32.0
        const val STREAMING_FOLLOW_INTERVAL_SEC: Double = 0.085
    }

    var mode: ConversationScrollMode = ConversationScrollMode.InitialLoad
        private set
    var distanceFromBottom: Double = 0.0
        private set
    var lastContentSignature: String = ""
        private set
    private var lastProgrammaticFollowAt: Double = -10.0

    val showsJumpToBottomButton: Boolean
        get() = mode == ConversationScrollMode.ReadingHistory && distanceFromBottom > DETACH_THRESHOLD

    val isFollowing: Boolean
        get() = mode == ConversationScrollMode.Following || mode == ConversationScrollMode.InitialLoad

    fun resetForNewConversation() {
        mode = ConversationScrollMode.InitialLoad
        distanceFromBottom = 0.0
        lastContentSignature = ""
        lastProgrammaticFollowAt = -10.0
    }

    fun userBeganDragging() {
        mode = ConversationScrollMode.UserDragging
    }

    fun userBeganDecelerating() {
        mode = ConversationScrollMode.UserDecelerating
    }

    fun scrollBecameIdle(distanceFromBottom: Double) {
        if (mode != ConversationScrollMode.UserDragging && mode != ConversationScrollMode.UserDecelerating) return
        this.distanceFromBottom = maxOf(0.0, distanceFromBottom)
        mode = if (this.distanceFromBottom <= REATTACH_THRESHOLD) {
            ConversationScrollMode.Following
        } else {
            ConversationScrollMode.ReadingHistory
        }
    }

    fun updateDistanceFromBottom(distance: Double, isInteracting: Boolean) {
        distanceFromBottom = maxOf(0.0, distance)
        if (isInteracting && mode != ConversationScrollMode.UserDragging) {
            userBeganDragging()
        }
    }

    fun onContentUpdated(signature: String, hasContent: Boolean, nowSec: Double): ConversationScrollCommand {
        if (!hasContent) return ConversationScrollCommand.None
        val changed = signature != lastContentSignature
        lastContentSignature = signature

        return when (mode) {
            ConversationScrollMode.InitialLoad -> {
                mode = ConversationScrollMode.Following
                lastProgrammaticFollowAt = nowSec
                ConversationScrollCommand.JumpBottomImmediate
            }
            ConversationScrollMode.Following -> {
                if (!changed) return ConversationScrollCommand.None
                if (nowSec - lastProgrammaticFollowAt >= STREAMING_FOLLOW_INTERVAL_SEC) {
                    lastProgrammaticFollowAt = nowSec
                    ConversationScrollCommand.FollowBottomCoalesced
                } else {
                    ConversationScrollCommand.None
                }
            }
            ConversationScrollMode.UserDragging,
            ConversationScrollMode.UserDecelerating,
            ConversationScrollMode.ReadingHistory,
            ConversationScrollMode.RestoringAnchor,
            -> ConversationScrollCommand.None
        }
    }

    fun requestExplicitJumpToBottom(nowSec: Double): ConversationScrollCommand {
        mode = ConversationScrollMode.Following
        lastProgrammaticFollowAt = nowSec
        return ConversationScrollCommand.ScrollBottomAnimated
    }

    fun onViewportShrank(nowSec: Double): ConversationScrollCommand {
        if (mode != ConversationScrollMode.Following) return ConversationScrollCommand.None
        lastProgrammaticFollowAt = nowSec
        return ConversationScrollCommand.FollowBottomCoalesced
    }

    fun beginRestoringAnchor(anchorId: String): ConversationScrollCommand {
        if (mode == ConversationScrollMode.UserDragging || mode == ConversationScrollMode.UserDecelerating) {
            return ConversationScrollCommand.None
        }
        mode = ConversationScrollMode.RestoringAnchor
        return ConversationScrollCommand.RestoreTopAnchor(anchorId)
    }

    fun finishRestoringAnchor() {
        if (mode == ConversationScrollMode.RestoringAnchor) {
            mode = ConversationScrollMode.ReadingHistory
        }
    }
}
