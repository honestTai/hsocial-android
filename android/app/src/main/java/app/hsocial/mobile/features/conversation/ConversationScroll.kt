package app.hsocial.mobile.features.conversation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.glassCapsule
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 统一的防跳动聊天滚动容器（SessionDetailScreen 与 BotDetailScreen 共享，1:1 复刻 iOS ConversationScrollView.swift）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScrollContainer(
    conversationKey: String,
    hasContent: Boolean,
    contentSignature: String,
    scrollToBottomToken: Int,
    restoreTopAnchorRequest: Pair<Int, String>? = null,
    horizontalPadding: Dp = 16.dp,
    bottomPadding: Dp = 12.dp,
    onTapBackground: () -> Unit = {},
    onRefresh: (suspend () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    val c = Theme.colors
    val listState = rememberLazyListState()
    val scrollState = remember { ConversationScrollState() }
    val scope = rememberCoroutineScope()
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showsJumpButton by remember { mutableStateOf(false) }

    val distanceFromBottomPx by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val total = layout.totalItemsCount
            if (total == 0) return@derivedStateOf 0.0
            val lastVisible = layout.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf 0.0
            if (lastVisible.index < total - 1) {
                val remaining = (total - 1 - lastVisible.index) * 160.0
                val overflow = maxOf(0, (lastVisible.offset + lastVisible.size) - layout.viewportEndOffset)
                remaining + overflow
            } else {
                maxOf(0, (lastVisible.offset + lastVisible.size) - layout.viewportEndOffset).toDouble()
            }
        }
    }

    fun nowSec(): Double = System.nanoTime() / 1_000_000_000.0

    suspend fun scrollToBottom(animated: Boolean) {
        val total = listState.layoutInfo.totalItemsCount
        if (total <= 0) return
        if (animated) {
            listState.animateScrollToItem(total - 1)
        } else {
            listState.scrollToItem(total - 1)
        }
    }

    fun executeCommand(cmd: ConversationScrollCommand) {
        showsJumpButton = scrollState.showsJumpToBottomButton
        when (cmd) {
            ConversationScrollCommand.None -> Unit
            ConversationScrollCommand.JumpBottomImmediate -> {
                scope.launch {
                    scrollToBottom(animated = false)
                    showsJumpButton = scrollState.showsJumpToBottomButton
                }
            }
            ConversationScrollCommand.FollowBottomCoalesced -> {
                scope.launch {
                    delay((ConversationScrollState.STREAMING_FOLLOW_INTERVAL_SEC * 1000).toLong())
                    if (scrollState.mode == ConversationScrollMode.Following && distanceFromBottomPx > 2.0) {
                        scrollToBottom(animated = false)
                    }
                    showsJumpButton = scrollState.showsJumpToBottomButton
                }
            }
            ConversationScrollCommand.ScrollBottomAnimated -> {
                scope.launch {
                    scrollToBottom(animated = true)
                    showsJumpButton = scrollState.showsJumpToBottomButton
                }
            }
            is ConversationScrollCommand.RestoreTopAnchor -> {
                scope.launch {
                    val idx = listState.layoutInfo.visibleItemsInfo.indexOfFirst { it.key == cmd.itemId }
                    if (idx >= 0) {
                        listState.scrollToItem(listState.layoutInfo.visibleItemsInfo[idx].index)
                    }
                    scrollState.finishRestoringAnchor()
                    showsJumpButton = scrollState.showsJumpToBottomButton
                }
            }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to distanceFromBottomPx }
            .distinctUntilChanged()
            .collect { (inProgress, dist) ->
                if (inProgress) {
                    scrollState.updateDistanceFromBottom(dist, isInteracting = true)
                } else {
                    scrollState.updateDistanceFromBottom(dist, isInteracting = false)
                    scrollState.scrollBecameIdle(dist)
                }
                showsJumpButton = scrollState.showsJumpToBottomButton
            }
    }

    LaunchedEffect(conversationKey) {
        scrollState.resetForNewConversation()
        showsJumpButton = false
        val cmd = scrollState.onContentUpdated(contentSignature, hasContent, nowSec())
        executeCommand(cmd)
    }

    LaunchedEffect(contentSignature, hasContent) {
        val cmd = scrollState.onContentUpdated(contentSignature, hasContent, nowSec())
        executeCommand(cmd)
    }

    LaunchedEffect(scrollToBottomToken) {
        if (scrollToBottomToken > 0) {
            val cmd = scrollState.requestExplicitJumpToBottom(nowSec())
            executeCommand(cmd)
        }
    }

    LaunchedEffect(restoreTopAnchorRequest?.first) {
        val req = restoreTopAnchorRequest ?: return@LaunchedEffect
        val cmd = scrollState.beginRestoringAnchor(req.second)
        executeCommand(cmd)
    }

    val listContent: @Composable () -> Unit = {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 8.dp,
                bottom = bottomPadding + 10.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    val shrank = viewportHeightPx > 0 && size.height < viewportHeightPx - 4
                    viewportHeightPx = size.height
                    if (shrank) {
                        executeCommand(scrollState.onViewportShrank(nowSec()))
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTapBackground,
                ),
        ) {
            content()
            item(key = "hsocial-conversation-bottom") {
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (onRefresh != null) {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    if (!isRefreshing) {
                        isRefreshing = true
                        scope.launch {
                            try {
                                onRefresh()
                            } finally {
                                isRefreshing = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                listContent()
            }
        } else {
            listContent()
        }

        if (showsJumpButton) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 12.dp)
                    .height(34.dp)
                    .glassCapsule()
                    .clickable {
                        executeCommand(scrollState.requestExplicitJumpToBottom(nowSec()))
                    }
                    .padding(horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = "回到底部",
                    tint = c.ink,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "回到底部",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.ink,
                )
            }
        }
    }
}
