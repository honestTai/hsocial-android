package app.hsocial.mobile.features.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.BotTextSanitizer
import app.hsocial.mobile.core.EntryKind
import app.hsocial.mobile.core.SessionArtifact
import app.hsocial.mobile.core.SessionEntry
import app.hsocial.mobile.designsystem.Theme
import java.util.Locale

/**
 * 聊天时间线展示缓存与块分组（1:1 复刻 iOS ConversationPresentationCache.swift + SessionTurn / ThreadBlock）。
 */
object BotPresentationCache {
    private val lock = Any()
    private val cache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 256
    }

    fun clear() {
        synchronized(lock) { cache.clear() }
    }

    fun assistantDisplayText(raw: String): String {
        if ("<<<BOT_" !in raw) return raw
        synchronized(lock) { cache[raw]?.let { return it } }
        val cleaned = BotTextSanitizer.stripActionTags(raw)
        synchronized(lock) { cache[raw] = cleaned }
        return cleaned
    }

    fun userDisplayText(raw: String): String = BotTextSanitizer.stripContextHeader(raw)
}

sealed interface ThreadBlock {
    val id: String
    val showsActivity: Boolean get() = false

    data class User(val entry: SessionEntry) : ThreadBlock {
        override val id get() = "u:${entry.id}"
    }

    data class Assistant(val entry: SessionEntry) : ThreadBlock {
        override val id get() = "a:${entry.id}"
    }

    data class Error(val entry: SessionEntry) : ThreadBlock {
        override val id get() = "e:${entry.id}"
    }

    data class Work(override val id: String, val entries: List<SessionEntry>) : ThreadBlock {
        override val showsActivity: Boolean
            get() = entries.any { it.kind == EntryKind.tool && it.status == "running" }
    }

    data class Collab(val entry: SessionEntry) : ThreadBlock {
        override val id get() = "c:${entry.id}"
        override val showsActivity: Boolean
            get() = entry.collab?.isRunning == true || entry.status == "running"
    }

    data class AnsweredPermission(val entry: SessionEntry) : ThreadBlock {
        override val id get() = "p:${entry.id}"
    }

    data class AnsweredQuestion(val entry: SessionEntry) : ThreadBlock {
        override val id get() = "q:${entry.id}"
    }

    companion object {
        /**
         * 将连续的 thought / tool 以及后续仍有工具调用的中间态 assistant 折叠为 Work 组。
         */
        fun group(entries: List<SessionEntry>): List<ThreadBlock> {
            val out = ArrayList<ThreadBlock>()
            val work = ArrayList<SessionEntry>()

            fun flushWork() {
                if (work.isNotEmpty()) {
                    out.add(Work(id = "w:${work.first().id}", entries = work.toList()))
                    work.clear()
                }
            }

            entries.forEachIndexed { idx, entry ->
                when (entry.kind) {
                    EntryKind.user -> {
                        flushWork()
                        out.add(User(entry))
                    }
                    EntryKind.thought -> {
                        work.add(entry)
                    }
                    EntryKind.tool -> {
                        if (entry.collab != null) {
                            flushWork()
                            out.add(Collab(entry))
                        } else {
                            work.add(entry)
                        }
                    }
                    EntryKind.assistant -> {
                        val hasLaterWork = entries.subList(idx + 1, entries.size)
                            .takeWhile { it.kind != EntryKind.user }
                            .any { it.kind == EntryKind.tool || it.kind == EntryKind.thought }
                        if (hasLaterWork && work.isNotEmpty()) {
                            work.add(entry)
                        } else {
                            flushWork()
                            out.add(Assistant(entry))
                        }
                    }
                    EntryKind.error -> {
                        flushWork()
                        out.add(Error(entry))
                    }
                    EntryKind.permission -> {
                        if (entry.status != "pending") {
                            flushWork()
                            out.add(AnsweredPermission(entry))
                        }
                    }
                    EntryKind.question -> {
                        if (entry.status != "pending") {
                            flushWork()
                            out.add(AnsweredQuestion(entry))
                        }
                    }
                    EntryKind.unknown -> Unit
                }
            }
            flushWork()
            return out
        }
    }
}

data class SessionTurn(
    val id: String,
    val blocks: List<ThreadBlock>,
    val hasPending: Boolean,
    val artifacts: List<ArtifactLink>,
) {
    companion object {
        fun build(
            entries: List<SessionEntry>,
            structuredArtifacts: List<SessionArtifact> = emptyList(),
            projectId: String? = null,
            sessionId: String? = null,
            fullAccess: Boolean = false,
            search: String = "",
        ): List<SessionTurn> {
            val query = search.trim().lowercase(Locale.ROOT)
            val rawTurns = ArrayList<MutableList<SessionEntry>>()
            var current = mutableListOf<SessionEntry>()
            for (e in entries) {
                if (e.kind == EntryKind.user && current.isNotEmpty()) {
                    rawTurns.add(current)
                    current = mutableListOf()
                }
                current.add(e)
            }
            if (current.isNotEmpty()) rawTurns.add(current)

            return rawTurns.mapIndexedNotNull { idx, turnEntries ->
                val matchesSearch = query.isEmpty() || turnEntries.any { e ->
                    listOfNotNull(e.text, e.title, e.command, e.output, e.message)
                        .any { it.lowercase(Locale.ROOT).contains(query) }
                }
                if (!matchesSearch) return@mapIndexedNotNull null

                val hasPending = turnEntries.any {
                    (it.kind == EntryKind.permission && it.status == "pending" && it.localOnly != true) ||
                        (it.kind == EntryKind.question && it.status == "pending" && !it.questions.isNullOrEmpty())
                }
                val blocks = ThreadBlock.group(turnEntries)
                val isLast = idx == rawTurns.lastIndex
                val assistantText = turnEntries
                    .filter { it.kind == EntryKind.assistant && it.streaming != true }
                    .mapNotNull { it.text }
                    .joinToString("\n")
                val turnArtifacts = ArtifactLinkExtractor.extract(
                    text = assistantText,
                    structured = if (isLast) structuredArtifacts else emptyList(),
                    projectId = projectId,
                    sessionId = sessionId,
                    fullAccess = fullAccess,
                )
                SessionTurn(
                    id = turnEntries.firstOrNull()?.id ?: "turn_$idx",
                    blocks = blocks,
                    hasPending = hasPending,
                    artifacts = turnArtifacts,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectableTextSheet(
    text: String,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("选择文本", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) {
                    Text("复制全部", color = c.link)
                }
                TextButton(onClick = onDismiss) {
                    Text("完成", color = c.ink2)
                }
            }
            SelectionContainer {
                Text(
                    text = text,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = c.prose,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
