package app.hsocial.mobile.app.services

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.files.FileRequest
import java.util.UUID
import kotlinx.coroutines.*

fun RemoteFileMeta.Companion.attachmentId(target: String): String? {
    if (!target.startsWith("attachment/ft_")) return null
    val raw = target.removePrefix("attachment/ft_")
    return if (runCatching { UUID.fromString(raw).toString() }.getOrNull() == raw) "ft_$raw"
    else null
}

interface FileService {
    val model: AppModel

    suspend fun refreshAllFiles() = coroutineScope {
        for (rt in model.runtimes.filter { it.isUsable }) {
            launch { rt.refreshFiles(true) }
            if (rt.allowPeerMesh)
                for (peer in rt.meshPeers.filter { it.online && it.revoked != true }) launch {
                    rt.refreshPeerFiles(peer.hostId, true)
                }
        }
    }

    suspend fun readRemoteFile(
        hostId: String,
        viaHostId: String? = null,
        target: String,
        forceRefresh: Boolean = false,
        original: Boolean = false,
        revision: Double? = null,
    ): RemoteFilePayload {
        val route = model.targetInfo(hostId, viaHostId)
        val via = if (route == null) viaHostId else route.viaHostId
        val args = mutableMapOf("expectedHostId" to hostId.json)
        val method =
            if (target.startsWith("attachment/")) {
                val id =
                    RemoteFileMeta.attachmentId(target)
                        ?: throw RemoteError("invalid_target", "附件名称无效")
                args["id"] = id.json
                "transfers.preview"
            } else {
                args["target"] = target.json
                args["forceRefresh"] = JSONValue.Bool(forceRefresh)
                args["original"] = JSONValue.Bool(original)
                when {
                    RemoteFileMeta.isAgentFile(target) -> "files.readAgent"
                    via == null -> "mobile.files.read"
                    else -> "files.read"
                }
            }
        return model.fileRepository.read(
            FileRequest(hostId, via, target, original),
            forceRefresh,
            revision,
        ) {
            model.callTarget(hostId, via, method, args, 60.0)
        }
    }
}
