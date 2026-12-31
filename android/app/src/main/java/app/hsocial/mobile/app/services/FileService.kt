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

    suspend fun listRemoteFiles(
        hostId: String, viaHostId: String? = null, sessionId: String? = null, worktreePath: String? = null,
        projectId: String? = null, forceRefresh: Boolean = false,
    ): RemoteFilesResponse {
        val via = viaHostId ?: model.targetInfo(hostId)?.viaHostId
        // Scoped results must not replace the host's unfiltered file catalog.
        val request = fileListCall(hostId, via, sessionId, worktreePath, projectId, forceRefresh)
        return model.callTarget(hostId, via, request.method, request.params, 45.0)
    }

    suspend fun readRemoteFile(
        hostId: String, viaHostId: String? = null, target: String, forceRefresh: Boolean = false,
        original: Boolean = false, revision: Double? = null, sessionId: String? = null,
        worktreePath: String? = null, projectId: String? = null,
    ): RemoteFilePayload {
        val via = viaHostId ?: model.targetInfo(hostId)?.viaHostId
        val key = FileRequest(hostId, via, target, original, sessionId, worktreePath, projectId)
        val request = key.readCall(forceRefresh)
        return model.fileRepository.read(key, forceRefresh, revision) {
            model.callTarget(hostId, via, request.method, request.params, 60.0)
        }
    }

    suspend fun openExportTransfer(
        hostId: String, viaHostId: String? = null, target: String, sessionId: String? = null,
        worktreePath: String? = null, projectId: String? = null, progress: (Double) -> Unit = {},
    ): java.io.File {
        val route = model.targetInfo(hostId, viaHostId)?.takeIf { viaHostId == null || it.viaHostId == viaHostId }
            ?: throw RemoteError("offline", "所选设备已离线，请重连后再试")
        return model.transfers(route).openExportTransfer(target, sessionId, worktreePath, projectId, progress)
    }
}

internal data class FileCall(val method: String, val params: Map<String, JSONValue>)

internal fun fileListCall(
    hostId: String, viaHostId: String?, sessionId: String?, worktreePath: String?, projectId: String?, forceRefresh: Boolean,
) = FileCall(if (viaHostId == null) "mobile.files.list" else "files.list",
    fileScopeParams(sessionId, worktreePath, projectId) + mapOf(
        "expectedHostId" to hostId.json, "forceRefresh" to JSONValue.Bool(forceRefresh),
    ))

internal fun FileRequest.readCall(forceRefresh: Boolean): FileCall {
    val args = mutableMapOf("expectedHostId" to hostId.json)
    if (target.startsWith("attachment/")) {
        val id = RemoteFileMeta.attachmentId(target) ?: throw RemoteError("invalid_target", "附件名称无效")
        args["id"] = id.json
        args.putString("sessionId", sessionId)
        return FileCall("transfers.preview", args)
    }
    args.putAll(fileScopeParams(sessionId, worktreePath, projectId))
    args["target"] = target.json
    args["forceRefresh"] = JSONValue.Bool(forceRefresh)
    args["original"] = JSONValue.Bool(original)
    val method = when {
        RemoteFileMeta.isAgentFile(target) -> "files.readAgent"
        viaHostId == null -> "mobile.files.read"
        else -> "files.read"
    }
    return FileCall(method, args)
}
