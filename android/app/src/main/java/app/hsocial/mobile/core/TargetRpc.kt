package app.hsocial.mobile.core

import app.hsocial.mobile.app.AppModel

/** Keep the destination pinned even when several routes reach the same host. */
internal class TargetRpc(
    val hostId: String,
    val viaHostId: String?,
    private val send: suspend (String, String?, String, Map<String, JSONValue>, Double) -> JSONValue,
) {
    constructor(model: AppModel, hostId: String, viaHostId: String?) :
        this(hostId, viaHostId, model::callTargetRaw)

    suspend fun call(method: String, params: Map<String, JSONValue> = emptyMap(), timeout: Double = 45.0) =
        send(hostId, viaHostId, method, params + ("expectedHostId" to hostId.json), timeout)
}

internal fun MutableMap<String, JSONValue>.putString(key: String, value: String?) {
    if (value != null) put(key, value.json)
}
