package com.papercache.mobile.sync

internal enum class ExchangeDecision { ADD, FAST_FORWARD, SAME, OLDER, CONFLICT }

internal data class LocalNote(val path: String, val text: String, val inTrash: Boolean)

internal fun exchangeDecision(
    incoming: BundleTrace,
    local: LocalNote?,
    checkpoint: BundleTrace?,
    pathInUse: Boolean,
): ExchangeDecision {
    if (local == null && checkpoint == null && !pathInUse) return ExchangeDecision.ADD
    // A stale copy or a filename match must not revive/adopt an existing local identity.
    if (local == null || checkpoint == null || local.inTrash || pathInUse) return ExchangeDecision.CONFLICT
    if (incoming.vaultId != checkpoint.vaultId || incoming.head.noteId != checkpoint.head.noteId ||
        incoming.head.path != checkpoint.head.path || local.path != checkpoint.head.path ||
        runCatching { BundleCodec.hashOf(local.text) }.getOrNull() != checkpoint.head.hash
    ) return ExchangeDecision.CONFLICT
    if (incoming.head.revId == checkpoint.head.revId) return ExchangeDecision.SAME
    if (incoming.head.revId in checkpoint.revisions) return ExchangeDecision.OLDER
    return if (checkpoint.head.revId in incoming.revisions) ExchangeDecision.FAST_FORWARD else ExchangeDecision.CONFLICT
}
