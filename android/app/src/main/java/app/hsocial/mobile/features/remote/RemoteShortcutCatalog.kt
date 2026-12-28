package app.hsocial.mobile.features.remote

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.BreakIterator
import java.util.Locale

/**
 * 4K 远程桌面悬浮快捷指令项（1:1 复刻 iOS RemoteShortcutCatalog.swift）。
 * Windows 被控端将 MetaLeft 映射为 Ctrl、ControlLeft 映射为 Win、AltLeft 映射为 Alt。
 */
@Serializable
data class RemoteShortcutAction(
    val id: String,
    var title: String,
    var macBadge: String,
    var winBadge: String,
    var icon: String? = null,
    var macCodes: List<String>,
    var winCodes: List<String>,
    var isCustom: Boolean = false,
) {
    fun badge(platform: String): String = if (isWindows(platform)) winBadge else macBadge

    fun keyCodes(platform: String): List<String> = if (isWindows(platform)) winCodes else macCodes

    companion object {
        fun isWindows(platform: String): Boolean {
            val lower = platform.lowercase(Locale.ROOT)
            return lower == "win32" || lower == "windows"
        }
    }
}

object RemoteShortcutCatalog {
    val defaultPinnedIds: List<String> = listOf(
        "interrupt",
        "escape",
        "tab",
        "commandK",
        "switchApp",
        "enter",
        "backspace",
    )

    val builtins: List<RemoteShortcutAction> = listOf(
        RemoteShortcutAction(
            id = "interrupt",
            title = "中断终端 (Ctrl+C)",
            macBadge = "^C",
            winBadge = "^C",
            icon = null,
            macCodes = listOf("ControlLeft", "KeyC"),
            winCodes = listOf("MetaLeft", "KeyC"),
        ),
        RemoteShortcutAction(
            id = "escape",
            title = "Esc 退出 / 取消",
            macBadge = "Esc",
            winBadge = "Esc",
            icon = null,
            macCodes = listOf("Escape"),
            winCodes = listOf("Escape"),
        ),
        RemoteShortcutAction(
            id = "tab",
            title = "Tab 补全 / 缩进",
            macBadge = "Tab",
            winBadge = "Tab",
            icon = null,
            macCodes = listOf("Tab"),
            winCodes = listOf("Tab"),
        ),
        RemoteShortcutAction(
            id = "shiftTab",
            title = "Shift+Tab 反向切换",
            macBadge = "⇧Tab",
            winBadge = "⇧Tab",
            icon = null,
            macCodes = listOf("ShiftLeft", "Tab"),
            winCodes = listOf("ShiftLeft", "Tab"),
        ),
        RemoteShortcutAction(
            id = "commandK",
            title = "命令面板 / AI 改写 (⌘K / ^K)",
            macBadge = "⌘K",
            winBadge = "^K",
            icon = null,
            macCodes = listOf("MetaLeft", "KeyK"),
            winCodes = listOf("MetaLeft", "KeyK"),
        ),
        RemoteShortcutAction(
            id = "switchApp",
            title = "切换应用 (⌘Tab / Alt+Tab)",
            macBadge = "⇄",
            winBadge = "⇄",
            icon = "switch_app",
            macCodes = listOf("MetaLeft", "Tab"),
            winCodes = listOf("AltLeft", "Tab"),
        ),
        RemoteShortcutAction(
            id = "switchWindow",
            title = "切窗 (macOS ⌘` / Win Alt+Esc)",
            macBadge = "⌘`",
            winBadge = "Alt⎋",
            icon = null,
            macCodes = listOf("MetaLeft", "Backquote"),
            winCodes = listOf("AltLeft", "Escape"),
        ),
        RemoteShortcutAction(
            id = "quickOpen",
            title = "快速跳转文件 (⌘P / ^P)",
            macBadge = "⌘P",
            winBadge = "^P",
            icon = null,
            macCodes = listOf("MetaLeft", "KeyP"),
            winCodes = listOf("MetaLeft", "KeyP"),
        ),
        RemoteShortcutAction(
            id = "save",
            title = "保存 (⌘S / ^S)",
            macBadge = "⌘S",
            winBadge = "^S",
            icon = null,
            macCodes = listOf("MetaLeft", "KeyS"),
            winCodes = listOf("MetaLeft", "KeyS"),
        ),
        RemoteShortcutAction(
            id = "undo",
            title = "撤销 (⌘Z / ^Z)",
            macBadge = "⌘Z",
            winBadge = "^Z",
            icon = null,
            macCodes = listOf("MetaLeft", "KeyZ"),
            winCodes = listOf("MetaLeft", "KeyZ"),
        ),
        RemoteShortcutAction(
            id = "clearTerminal",
            title = "清屏 (Ctrl+L)",
            macBadge = "^L",
            winBadge = "^L",
            icon = null,
            macCodes = listOf("ControlLeft", "KeyL"),
            winCodes = listOf("MetaLeft", "KeyL"),
        ),
        RemoteShortcutAction(
            id = "enter",
            title = "回车确认",
            macBadge = "↵",
            winBadge = "↵",
            icon = "return",
            macCodes = listOf("Enter"),
            winCodes = listOf("Enter"),
        ),
        RemoteShortcutAction(
            id = "backspace",
            title = "退格删除",
            macBadge = "⌫",
            winBadge = "⌫",
            icon = "backspace",
            macCodes = listOf("Backspace"),
            winCodes = listOf("Backspace"),
        ),
    )

    val customKeyChoices: List<Pair<String, String>> = listOf(
        "A" to "KeyA",
        "C" to "KeyC",
        "D" to "KeyD",
        "F" to "KeyF",
        "K" to "KeyK",
        "L" to "KeyL",
        "P" to "KeyP",
        "R" to "KeyR",
        "S" to "KeyS",
        "T" to "KeyT",
        "V" to "KeyV",
        "W" to "KeyW",
        "Z" to "KeyZ",
        "Tab" to "Tab",
        "Esc" to "Escape",
        "Space" to "Space",
        "Enter" to "Enter",
        "`" to "Backquote",
    )

    fun byId(id: String, custom: List<RemoteShortcutAction> = emptyList()): RemoteShortcutAction? =
        builtins.firstOrNull { it.id == id } ?: custom.firstOrNull { it.id == id }
}

@Serializable
data class RemoteShortcutProfile(
    val pinnedIds: List<String>,
    val customActions: List<RemoteShortcutAction>,
    val collapsed: Boolean,
) {
    val allActions: List<RemoteShortcutAction>
        get() = RemoteShortcutCatalog.builtins + customActions

    val resolvedPinned: List<RemoteShortcutAction>
        get() {
            val seen = HashSet<String>()
            val out = ArrayList<RemoteShortcutAction>()
            for (id in pinnedIds) {
                if (!seen.add(id)) continue
                RemoteShortcutCatalog.byId(id, customActions)?.let { out.add(it) }
            }
            return out
        }

    companion object {
        val Default = RemoteShortcutProfile(
            pinnedIds = RemoteShortcutCatalog.defaultPinnedIds,
            customActions = emptyList(),
            collapsed = false,
        )
    }
}

object RemoteShortcutStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fallbackMap = mutableMapOf<String, String>()

    private fun storageKey(hostId: String): String {
        val safe = if (hostId.isEmpty()) "default" else hostId
        return "remote.shortcut.profile.v1.$safe"
    }

    private fun prefs(context: Context?): SharedPreferences? =
        context?.getSharedPreferences("hsocial_remote_shortcuts", Context.MODE_PRIVATE)

    fun load(hostId: String, context: Context? = null): RemoteShortcutProfile {
        val key = storageKey(hostId)
        val raw = prefs(context)?.getString(key, null) ?: fallbackMap[key] ?: return RemoteShortcutProfile.Default
        val decoded = runCatching { json.decodeFromString<RemoteShortcutProfile>(raw) }.getOrNull()
        return if (decoded != null && decoded.pinnedIds.isNotEmpty()) decoded else RemoteShortcutProfile.Default
    }

    fun save(profile: RemoteShortcutProfile, hostId: String, context: Context? = null) {
        val key = storageKey(hostId)
        val encoded = json.encodeToString(profile)
        fallbackMap[key] = encoded
        prefs(context)?.edit()?.putString(key, encoded)?.apply()
    }
}

object RemoteModifierPresentation {
    fun label(code: String, platform: String): String {
        val win = RemoteShortcutAction.isWindows(platform)
        return when (code) {
            "MetaLeft" -> if (win) "Ctrl" else "⌘"
            "AltLeft" -> if (win) "Alt" else "⌥"
            "ControlLeft" -> if (win) "Win" else "⌃"
            "ShiftLeft" -> "⇧"
            else -> code
        }
    }

    fun spoken(code: String, platform: String): String {
        val win = RemoteShortcutAction.isWindows(platform)
        return when (code) {
            "MetaLeft" -> if (win) "Control" else "Command"
            "AltLeft" -> if (win) "Alt" else "Option"
            "ControlLeft" -> if (win) "Windows 键" else "Control"
            "ShiftLeft" -> "Shift"
            else -> code
        }
    }
}

/**
 * 语音转文字安全切片器：
 * 遵守 Unicode scalar 上限与 UTF-8 字节上限，在字素簇边界切片不截断组合 Emoji，并默认去除换行防止误触发终端回车。
 */
object RemoteTextChunker {
    fun prepareForRemoteInput(
        raw: String,
        maxChunkLength: Int,
        stripNewlines: Boolean = true,
    ): List<String> = prepareForRemoteInput(
        raw = raw,
        maxScalars = maxChunkLength,
        maxUTF8Bytes = maxOf(128, maxChunkLength * 4),
        stripNewlines = stripNewlines,
    )

    fun prepareForRemoteInput(
        raw: String,
        maxScalars: Int = 3600,
        maxUTF8Bytes: Int = 10_800,
        stripNewlines: Boolean = true,
    ): List<String> {
        var text = raw.trim()
        if (stripNewlines) {
            text = text
                .replace("\r\n", " ")
                .replace("\n", " ")
                .replace("\r", " ")
                .trim()
        }
        if (text.isEmpty()) return emptyList()

        val scalarLimit = maxOf(32, maxScalars)
        val byteLimit = maxOf(128, maxUTF8Bytes)
        val totalScalars = text.codePointCount(0, text.length)
        val totalBytes = text.toByteArray(Charsets.UTF_8).size
        if (totalScalars <= scalarLimit && totalBytes <= byteLimit) {
            return listOf(text)
        }

        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        var currentScalars = 0
        var currentBytes = 0

        fun flush() {
            if (current.isNotEmpty()) {
                chunks.add(current.toString())
                current.setLength(0)
                currentScalars = 0
                currentBytes = 0
            }
        }

        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val grapheme = text.substring(start, end)
            val sCount = grapheme.codePointCount(0, grapheme.length)
            val bCount = grapheme.toByteArray(Charsets.UTF_8).size

            if (sCount > scalarLimit || bCount > byteLimit) {
                flush()
                val sub = StringBuilder()
                var subScalars = 0
                var subBytes = 0
                var idx = 0
                while (idx < grapheme.length) {
                    val cp = grapheme.codePointAt(idx)
                    val charCount = Character.charCount(cp)
                    val cpStr = grapheme.substring(idx, idx + charCount)
                    val sb = cpStr.toByteArray(Charsets.UTF_8).size
                    if (subScalars + 1 > scalarLimit || subBytes + sb > byteLimit) {
                        if (sub.isNotEmpty()) chunks.add(sub.toString())
                        sub.setLength(0)
                        sub.append(cpStr)
                        subScalars = 1
                        subBytes = sb
                    } else {
                        sub.append(cpStr)
                        subScalars += 1
                        subBytes += sb
                    }
                    idx += charCount
                }
                if (sub.isNotEmpty()) chunks.add(sub.toString())
            } else {
                if (currentScalars + sCount > scalarLimit || currentBytes + bCount > byteLimit) {
                    flush()
                }
                current.append(grapheme)
                currentScalars += sCount
                currentBytes += bCount
            }

            start = end
            end = iterator.next()
        }
        flush()
        return chunks
    }
}
