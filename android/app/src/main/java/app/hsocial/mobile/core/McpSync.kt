package app.hsocial.mobile.core

import java.net.URI

private val keyPattern = Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,95}")
private val uuid = Regex("(?i)[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}")
private val suspicious = Regex("""(?i)(?:Bearer|Basic)\s|(?:sk|gh[pousr]|github_pat|xox[baprs])[-_]|[A-Za-z0-9_-]{36,}|(?:token|cookie|password|api.?key|secret|credential|auth)\s*[:=]""")
private val reserved = setOf("__proto__", "constructor", "toString", "valueOf", "hasOwnProperty", "isPrototypeOf",
    "propertyIsEnumerable", "toLocaleString", "__defineGetter__", "__defineSetter__", "__lookupGetter__", "__lookupSetter__")

private fun JSONValue?.strings(): List<String> = requireNotNull(this?.array).map { (it as JSONValue.Str).value }

private fun JSONValue?.keys(pattern: Regex = keyPattern): List<String> = strings().onEach {
    require(keyPattern.matches(it) && pattern.matches(it) && it !in reserved)
    require(!suspicious.containsMatchIn(it) || uuid.matches(it))
}.distinct().sorted()

private val credentialLabel = Regex("""(?i)(?:token|api.?key|secret|password|auth|authorization|cookie|credential|--?header|-H)\s+\S""")

private fun JSONValue?.label(): String = (this as? JSONValue.Str)?.value?.takeUnless {
    suspicious.containsMatchIn(it) || credentialLabel.containsMatchIn(it) || it.any { ch -> ch in "\\/:=\${}\r\n" || ch.isISOControl() }
}?.take(160).orEmpty()

// Older exporters may also echo a credential in an otherwise allowed field such as the label.
private fun rejectEchoedCredentials(source: JSONValue, projected: JSONValue) {
    fun JSONValue.stringsInTree(): Sequence<String> = when (this) {
        is JSONValue.Str -> sequenceOf(value)
        is JSONValue.Array -> values.asSequence().flatMap { it.stringsInTree() }
        is JSONValue.Object -> values.values.asSequence().flatMap { it.stringsInTree() }
        else -> emptySequence()
    }
    val credentials = source.`object`.orEmpty().filterKeys {
        it.lowercase().replace("_", "").replace("-", "") in setOf(
            "env", "headers", "credentials", "secrets", "tokens", "key", "apikey", "authorization",
            "cookie", "password", "secret", "clientsecret", "token", "accesstoken", "refreshtoken",
        )
    }.values + listOfNotNull(source["oauth"]?.get("tokens"), source["oauth"]?.get("clientSecret"),
        source["oauth"]?.get("accessToken"), source["oauth"]?.get("refreshToken"))
    val secrets = credentials.flatMap { it.stringsInTree() }.filter(String::isNotBlank)
    require(secrets.isEmpty() || projected.stringsInTree().none { field -> secrets.any { field.contains(it) } })
}

// Rebuild every level. No unknown object or credential value travels to a different host.
internal fun projectMcpSync(
    source: JSONValue, includePolicy: Boolean = true, includeDisabledTools: Boolean = true,
): JSONValue.Object {
    val policy = source["policy"]
    val clean = buildMap<String, JSONValue> {
        if (includePolicy) {
            policy?.get("mode")?.let { require(it.string in setOf("managed", "disabled")); put("mode", it) }
            policy?.get("isolation")?.let { require(it.string in setOf("session", "project", "shared")); put("isolation", it) }
            for (field in listOf("agents", "projects")) {
                val scope = policy?.get(field) ?: continue
                val mode = scope["mode"]?.string
                require(mode in setOf("all", "none", "include", "exclude"))
                put(field, JSONValue.Object(buildMap {
                    put("mode", mode.json)
                    if (mode == "include" || mode == "exclude") put("ids", JSONValue.from(scope["ids"].keys()))
                }))
            }
        }
        if (includeDisabledTools) policy?.get("disabledTools")?.let { put("disabledTools", JSONValue.from(it.keys())) }
    }
    return JSONValue.Object(buildMap {
        put("policy", JSONValue.Object(clean))
        val catalog = source["catalogId"]?.string
        if (!catalog.isNullOrBlank()) {
            require(catalog.matches(Regex("""[\w.-]+(?:/[\w.-]+)?""")) && !suspicious.containsMatchIn(catalog))
            put("catalogId", catalog.json)
            return@buildMap
        }
        put("name", source["name"].label().ifBlank { "MCP" }.json)
        put("description", source["description"].label().json)
        put("authMode", (source["authMode"]?.string?.takeIf { it in setOf("oauth", "api_key") } ?: "none").json)
        put("envKeys", JSONValue.from(source["envKeys"].keys(Regex("[A-Za-z_][A-Za-z0-9_]*"))))
        put("headerKeys", JSONValue.from(source["headerKeys"].keys(Regex("[A-Za-z0-9_-]+"))))
        val url = source["url"]?.string
        if (url != null) {
            require(url.none { it in "\\$%" })
            val uri = runCatching { URI(url) }.getOrNull() ?: error("无效的 MCP 地址")
            require(uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null && uri.port <= 65535)
            require(uri.host !in setOf("127.0.0.1", "[::1]"))
            require(uri.rawQuery == null && uri.rawFragment == null && !suspicious.containsMatchIn(uri.host))
            require(uri.path.ifEmpty { "/" }.matches(Regex("(?i)/(?:[a-z][a-z0-9_-]{0,23}/)*[a-z0-9_-]{0,24}")))
            require(!Regex("(?i)token|secret|key|auth|password|cookie|localhost").containsMatchIn(uri.host + uri.path))
            put("url", url.json)
        } else {
            val command = requireNotNull(source["command"]?.string).replace(Regex("(?i)\\.cmd$"), "")
            require(keyPattern.matches(command) && !suspicious.containsMatchIn(command))
            require(!command.matches(Regex("""(?i)(bash|sh|zsh|cmd|pwsh|powershell|env|curl|wget)(\.exe)?""")))
            val args = source["args"].strings()
            var allowPackage = command.lowercase() in setOf("npx", "uvx", "bunx", "pnpx")
            for (arg in args) {
                require(!suspicious.containsMatchIn(arg) &&
                    !Regex("(?i)secret|auth|passw|cookie|token|key|header|credential|bearer|^-[Hecp]$|--eval").containsMatchIn(arg))
                when {
                    arg.matches(Regex("""(?i)--?[a-z][\w-]*(?:=(?:true|false|\d{1,6}))?""")) -> continue
                    allowPackage && arg.matches(Regex("""(?:@[\w.-]+/)?[\w-][\w.-]*(?:@(?:latest|[\d.]+))?""")) -> allowPackage = false
                    else -> require(arg.matches(Regex("""stdio|run|serve|start|true|false|\d{1,6}""")))
                }
            }
            put("command", command.json)
            put("args", JSONValue.from(args))
        }
    }).also { rejectEchoedCredentials(source, it) }
}

internal fun decodeMcpSyncResult(id: String, name: String, result: JSONValue): McpV2SyncPeerResult {
    val status = requireNotNull(result["status"]?.string)
    require(result["ok"]?.bool == true && status in setOf("synced", "updated", "already_exists", "needs_auth", "needs_config"))
    val target = requireNotNull(result["targetInstanceId"]?.string)
    require(keyPattern.matches(target))
    return McpV2SyncPeerResult(id, name, true, status, target, result["missingKeys"]?.keys().orEmpty(),
        result["canRemoteOAuth"]?.bool == true)
}
