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

    suspend fun selectForWriting(forNewPassword: Boolean): WrappingKey.Generated = selection.withLock {
        val previous = catalog.active()?.generation()
        val inspection = previous?.let { inspect(it) }
        if (previous != null && inspection is WrappingKeyInspection.Usable) return@withLock previous
        if (inspection == WrappingKeyInspection.RequiresLegacyReinspection && !forNewPassword) {
            throw VaultKeyUnavailableException()
        }

        val requireUnreferenced = inspection == WrappingKeyInspection.MissingPublicItem
        if (requireUnreferenced && (!forNewPassword || previous == null || passwords.hasWrappingKeyReferences(previous.id))) {
            throw VaultKeyUnavailableException()
        }

        val id = PasswordWrappingKeyId.newGeneration()
        if (catalog.find(id) != null || passwords.hasWrappingKeyReferences(id)) throw VaultKeyUnavailableException()
        currentCoroutineContext().ensureActive()
        val policy = platform.creationPolicy
        if (!platform.supportsPolicy(policy)) throw VaultKeyUnavailableException()
        val fingerprint = platform.createVerified(id, policy)
        val candidate = PasswordWrappingKeyEntity(id, policy.code, fingerprint, activeSlot = 1)
        currentCoroutineContext().ensureActive()
        if (previous != null && inspection == WrappingKeyInspection.RequiresLegacyReinspection) {
            when (inspect(previous, verifiedCandidateId = id)) {
                is WrappingKeyInspection.Usable -> return@withLock previous
                WrappingKeyInspection.MissingPublicItem, WrappingKeyInspection.RequiresLegacyReinspection -> throw VaultKeyUnavailableException()
                WrappingKeyInspection.PermanentlyUnusable -> Unit
            }
            currentCoroutineContext().ensureActive()
        }
        if (catalog.publishIfCurrent(previous?.id, candidate, requireUnreferenced)) return@withLock candidate.generation()

        // Publication lost to a new reference or another writer. Reuse only a healthy published pair.
        val winner = catalog.active()?.generation() ?: throw VaultKeyUnavailableException()
        if (inspect(winner) !is WrappingKeyInspection.Usable) throw VaultKeyUnavailableException()
        winner
    }

    private suspend fun inspect(key: WrappingKey.Generated, verifiedCandidateId: String? = null): WrappingKeyInspection {
        val result = platform.inspectForWriting(key, verifiedCandidateId)
        if (result is WrappingKeyInspection.Usable) key.verifyFingerprint(result.publicKeySha256)
        return result
    }

    private fun PasswordWrappingKeyEntity.generation(): WrappingKey.Generated {
        val policy = WrappingKeyPolicy.entries.firstOrNull { it.code == policyId } ?: throw VaultKeyUnavailableException()
        if (!platform.supportsPolicy(policy) || !PasswordWrappingKeyId.isGenerated(wrappingKeyId)) {
            throw VaultKeyUnavailableException()
        }
        return WrappingKey.Generated(wrappingKeyId, policy, publicKeySha256)
    }
}
