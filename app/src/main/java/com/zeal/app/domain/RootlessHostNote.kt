package com.zeal.app.domain

// Plain explanation of the host probe for the rootless engine.
// tawcroot emulates user and mount namespaces and runs binderd in userspace,
// so unshare EPERM and missing binderfs are normal for an app and do not block a boot.
object RootlessHostNote {
    const val NOTE_BOTH =
        "This phone blocks unprivileged namespaces (unshare EPERM) and has no binderfs; " +
            "this is normal for an app, Zeal emulates both without root, " +
            "so no setting or root is needed."
    const val NOTE_UNSHARE =
        "This phone blocks unprivileged namespaces (unshare EPERM); " +
            "this is normal for an app, Zeal emulates them without root, " +
            "so no setting or root is needed."
    const val NOTE_BINDERFS =
        "This phone has no binderfs; this is normal for an app, " +
            "Zeal emulates binder in userspace without root, " +
            "so no setting or root is needed."

    data class Probe(val unshareOk: Boolean, val unshareErrno: Int, val binderfs: Boolean)

    fun parse(raw: String): Probe {
        val fields = HashMap<String, String>()
        for (line in raw.lineSequence()) {
            val eq = line.indexOf('=')
            if (eq > 0) fields[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
        }
        return Probe(
            unshareOk = fields["unshare"] == "1",
            unshareErrno = fields["unshare_errno"]?.toIntOrNull() ?: 0,
            binderfs = fields["binderfs"] == "1",
        )
    }

    fun forProbe(probe: Probe): String? {
        val unshareBlocked = !probe.unshareOk && probe.unshareErrno == 1 // EPERM
        val noBinderfs = !probe.binderfs
        return when {
            unshareBlocked && noBinderfs -> NOTE_BOTH
            unshareBlocked -> NOTE_UNSHARE
            noBinderfs -> NOTE_BINDERFS
            else -> null
        }
    }

    fun fromReport(raw: String): String? = forProbe(parse(raw))

    // The host sentence is only about init setup; never put it on a GPU or boot failure.
    fun appliesToFailure(reason: String?): Boolean =
        reason != null && (reason.contains("Stage failed (init)") || reason.contains("init exited"))

    fun withHostNote(reason: String, hostNote: String?): String {
        if (!appliesToFailure(reason) || hostNote.isNullOrBlank()) return reason
        return "$reason\n\n$hostNote"
    }
}
