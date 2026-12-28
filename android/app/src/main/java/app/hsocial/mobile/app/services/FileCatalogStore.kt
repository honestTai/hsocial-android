package app.hsocial.mobile.app.services

import androidx.compose.runtime.mutableStateMapOf
import app.hsocial.mobile.core.*

class FileCatalogStore {
    private val slices = mutableStateMapOf<String, List<AggregatedFileItem>>()
    var all = emptyList<AggregatedFileItem>()
        private set

    fun files(host: String) = slices[host].orEmpty()

    fun update(
        routes: List<ControlTarget>,
        runtimes: List<HostRuntime>,
        changedHub: String? = null,
    ) {
        if (changedHub == null) slices.clear()
        for (t in routes) {
            val hub = t.viaHostId ?: t.hostId
            if (changedHub != null && hub != changedHub) continue
            val rt = runtimes.find { it.id == hub } ?: continue
            val rows = if (t.isProxied) rt.peerFiles[t.hostId].orEmpty() else rt.files
            slices[t.hostId] =
                rows
                    .map {
                        AggregatedFileItem(
                            t.hostId,
                            t.viaHostId,
                            t.viaHostName,
                            t.name,
                            t.platform,
                            it,
                        )
                    }
                    .sortedByDescending { it.file.updatedAt }
        }
        all = routes.flatMap { files(it.hostId) }.sortedByDescending { it.file.updatedAt }
    }
}
