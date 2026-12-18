package com.sepideh.lilo.password.data.crypto

import com.sepideh.lilo.password.data.PasswordWrappingKeyId
import com.sepideh.lilo.password.data.crypto.model.WrappingKey
import com.sepideh.lilo.password.data.crypto.model.WrappingKeyInspection
import com.sepideh.lilo.password.data.crypto.model.WrappingKeyPolicy
import com.sepideh.lilo.password.data.local.PasswordWrappingKeyDao
import com.sepideh.lilo.password.data.local.PasswordWrappingKeyEntity
import com.sepideh.lilo.password.data.local.dao.PasswordDao
import com.sepideh.lilo.password.domain.crypto.VaultKeyUnavailableException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One instance per password database. Native verification always runs outside a Room transaction. */
internal class WrappingKeyLifecycle(
    private val catalog: PasswordWrappingKeyDao,
    private val passwords: PasswordDao,
    private val platform: PlatformWrappingKeys,
) {
    private val selection = Mutex()

    /** Exact lookup for reads and edits. The native operation must check policy and pairing at use. */
    suspend fun resolve(id: String): WrappingKey {
        if (id == platform.historicalKey.id) return platform.historicalKey
        if (!PasswordWrappingKeyId.isGenerated(id)) throw VaultKeyUnavailableException()
        return catalog.find(id)?.generation() ?: throw VaultKeyUnavailableException()
    }

    suspend fun selectForWriting(): WrappingKey.Generated = selection.withLock {
        val previous = catalog.active()?.generation()
        if (previous != null && isUsable(previous)) return@withLock previous

        val id = PasswordWrappingKeyId.newGeneration()
        if (catalog.find(id) != null || passwords.hasWrappingKeyReferences(id)) throw VaultKeyUnavailableException()
        currentCoroutineContext().ensureActive()
        val policy = platform.creationPolicy
        if (!platform.supportsPolicy(policy)) throw VaultKeyUnavailableException()
        val fingerprint = platform.createVerified(id, policy)
        val candidate = PasswordWrappingKeyEntity(id, policy.code, fingerprint, activeSlot = 1)
        currentCoroutineContext().ensureActive()
        if (catalog.publishIfCurrent(previous?.id, candidate)) return@withLock candidate.generation()

        // Another publisher won. An unpublished native pair never becomes a password's writer.
        val winner = catalog.active()?.generation() ?: throw VaultKeyUnavailableException()
        if (!isUsable(winner)) throw VaultKeyUnavailableException()
        winner
    }

    private suspend fun isUsable(key: WrappingKey.Generated): Boolean =
        when (val inspection = platform.inspectForWriting(key.id, key.policy)) {
            is WrappingKeyInspection.Usable -> {
                key.verifyFingerprint(inspection.publicKeySha256)
                true
            }
            WrappingKeyInspection.PermanentlyUnusable -> false
        }

    private fun PasswordWrappingKeyEntity.generation(): WrappingKey.Generated {
        val policy = WrappingKeyPolicy.entries.firstOrNull { it.code == policyId } ?: throw VaultKeyUnavailableException()
        if (!platform.supportsPolicy(policy) || !PasswordWrappingKeyId.isGenerated(wrappingKeyId)) {
            throw VaultKeyUnavailableException()
        }
        return WrappingKey.Generated(wrappingKeyId, policy, publicKeySha256)
    }
}
