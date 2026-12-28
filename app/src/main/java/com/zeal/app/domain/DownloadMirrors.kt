package com.zeal.app.domain

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Candidate download URLs for one image: the OTA URL first, then the other SourceForge download hosts for the same path. */
object DownloadMirrors {
    private val SOURCEFORGE_HOSTS = listOf(
        "downloads.sourceforge.net",
        "master.dl.sourceforge.net",
        "netcologne.dl.sourceforge.net",
        "cfhcable.dl.sourceforge.net",
        "phoenixnap.dl.sourceforge.net",
        "astuteinternet.dl.sourceforge.net",
    )

    fun candidates(url: String): List<String> {
        val parsed = url.toHttpUrlOrNull() ?: return listOf(url)
        val host = parsed.host
        if (!host.endsWith("sourceforge.net")) return listOf(url)
        var base = parsed
        if (host == "sourceforge.net" || host == "www.sourceforge.net") {
            // https://sourceforge.net/projects/<project>/files/<path>/download -> /project/<project>/<path>
            val parts = parsed.pathSegments.filter { it.isNotEmpty() }
            if (parts.size < 4 || parts[0] != "projects" || parts[2] != "files") return listOf(url)
            val rest = parts.drop(3).toMutableList()
            if (rest.lastOrNull() == "download") rest.removeAt(rest.size - 1)
            if (rest.isEmpty()) return listOf(url)
            base = parsed.newBuilder()
                .scheme("https")
                .host(SOURCEFORGE_HOSTS[0])
                .encodedPath("/project/${parts[1]}/" + rest.joinToString("/"))
                .build()
        }
        val out = ArrayList<String>()
        out.add(if (host in SOURCEFORGE_HOSTS) url else base.toString())
        out.add(base.toString())
        for (mirror in SOURCEFORGE_HOSTS) {
            if (mirror == host || mirror == base.host) continue
            out.add(base.newBuilder().host(mirror).build().toString())
        }
        return out.distinct()
    }
}
