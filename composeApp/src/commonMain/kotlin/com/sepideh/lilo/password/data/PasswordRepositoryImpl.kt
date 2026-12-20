package com.sepideh.lilo.password.data

import com.sepideh.lilo.password.domain.model.Password
import com.sepideh.lilo.password.domain.repository.PasswordRepository
import com.sepideh.lilo.password.domain.repository.PasswordServiceRepository
import com.sepideh.lilo.password.domain.crypto.PasswordUnlockRequest
import com.sepideh.lilo.password.domain.crypto.SealedPassword
import com.sepideh.lilo.password.domain.crypto.VaultCrypto
import com.sepideh.lilo.password.domain.crypto.VaultKeyUnavailableException
import com.sepideh.lilo.password.domain.crypto.VaultLockedException
import com.sepideh.lilo.password.domain.crypto.VaultSession
import com.sepideh.lilo.password.domain.model.normalizePasswordWebsite
import com.sepideh.lilo.password.domain.validation.PasswordValidationException
import com.sepideh.lilo.password.domain.validation.PasswordValidator

import com.sepideh.lilo.password.data.local.dao.PasswordDao
import com.sepideh.lilo.password.data.local.entity.PasswordEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
class PasswordRepositoryImpl(private val dao: PasswordDao, private val crypto: VaultCrypto, private val services: PasswordServiceRepository) : PasswordRepository {
    // Backgrounding cancels the editor without joining an already-issued Room write.
    // Reopening can migrate a record before that delayed V1 save commits. This singleton's
    // mutex orders the full read/seal/save sequence against migration's conditional update.
    // Await each DAO call inside the lock: caller cancellation need not stop Room's operation,
    // but the suspending call still waits for it to finish before this mutex can be released.
    private val writes = Mutex()

    override fun observePasswordCount() = dao.observePasswordCount().distinctUntilChanged()

    // Browsing returns only the explicitly public metadata, never decrypted fields.
    override fun observePasswords() = combine(dao.observe(), services.observe()) { rows, services ->
        val servicesById = services.associateBy { it.id }
        rows.map { row ->
        Password(id = row.id, title = row.title, username = row.username, website = row.website,
            createdAt = row.createdAt, updatedAt = row.updatedAt, serviceId = row.serviceId, serviceName = servicesById[row.serviceId]?.name.orEmpty(),
            serviceNameFa = servicesById[row.serviceId]?.nameFa.orEmpty())
    } }

    override suspend fun unlockRequest(id: String): PasswordUnlockRequest {
        val row = requireNotNull(dao.get(id))
        return PasswordUnlockRequest(id, row.sealed())
    }

    override suspend fun get(id: String): Password? {
        val session = crypto.session.value
        if (!session.unlocked || (session.recordId != null && session.recordId != id)) throw VaultLockedException()
        requireCurrentSession(session)
        val row = dao.get(id) ?: return null
        requireCurrentSession(session)
        val sealed = row.sealed()
        val secret = decodeAndWipe(crypto.open(sealed, id))
        requireCurrentSession(session)
        // RSA unwrap alone does not authenticate the password envelope. Only a successful
        // authenticated decryption may trigger migration, regardless of the user's action.
        tryMigrateWrappingKey(row, session)
        requireCurrentSession(session)
        val service = services.observe().first().find { it.id == row.serviceId }
        requireCurrentSession(session)
        return Password(id = row.id, title = row.title, username = row.username, website = row.website,
            secret = secret, notes = row.notes, createdAt = row.createdAt, updatedAt = row.updatedAt,
            serviceId = row.serviceId, serviceName = service?.name.orEmpty(), serviceNameFa = service?.nameFa.orEmpty())
    }

    override suspend fun save(password: Password): Password {
        val errors = PasswordValidator.validate(password)
        if (errors.isNotEmpty()) throw PasswordValidationException(errors)
        val website = requireNotNull(normalizePasswordWebsite(password.website))
        val session = crypto.session.value
        return writes.withLock {
            requireCurrentSession(session)
            val previous = password.id.takeIf { it.isNotEmpty() }?.let { id ->
                if (!session.unlocked || (session.recordId != null && session.recordId != id)) throw VaultLockedException()
                requireNotNull(dao.get(id))
            }
            val now = Clock.System.now().toEpochMilliseconds()
            val saved = password.copy(id = previous?.id ?: Uuid.random().toString(), title = password.title.trim(),
                username = password.username.trim(), website = website, serviceName = "", serviceNameFa = "",
                createdAt = previous?.createdAt?.takeIf { it != 0L } ?: password.createdAt.takeIf { it != 0L } ?: now, updatedAt = now)
            repeat(2) { attempt ->
                requireCurrentSession(session)
                // After a stale commit, reseal under the published winner by exact ID. A single
                // user save must never provision a second candidate, even if the winner is lost.
                val keyId = if (attempt == 0) previous?.wrappingKeyId else {
                    dao.activeWrappingKeyId()?.takeIf(PasswordWrappingKeyId::isGenerated)
                        ?: throw VaultKeyUnavailableException()
                }
                val row = sealForSave(saved, keyId)
                requireCurrentSession(session)
                if (previous != null) dao.saveWithService(row)
                else if (!dao.saveNewIfCurrent(row)) return@repeat
                requireCurrentSession(session)
                return@withLock saved
            }
            throw VaultKeyUnavailableException()
        }
    }

    private suspend fun sealForSave(saved: Password, keyId: String?): PasswordEntity {
        val bytes = saved.secret.encodeToByteArray(throwOnInvalidSequence = true)
        val sealed = try {
            // Edits stay pinned to the current record's key, including retired generations.
            if (keyId == null) crypto.seal(bytes, saved.id)
            else crypto.seal(bytes, saved.id, keyId)
        } finally { bytes.fill(0) }
        return PasswordEntity(saved.id, sealed.format, sealed.nonce, sealed.ciphertext, sealed.wrappedKey,
            saved.title, saved.username, saved.website, saved.createdAt, saved.updatedAt, saved.serviceId,
            saved.notes, wrappingKeyId = sealed.wrappingKeyId)
    }

    private suspend fun tryMigrateWrappingKey(row: PasswordEntity, session: VaultSession) {
        try {
            // Cryptographic verification finishes (and releases its locks) before persistence.
            val replacement = crypto.tryRewrapForMigration(row.sealed(), row.id, session) ?: return
            writes.withLock {
                requireCurrentSession(session)
                // Zero updated rows means another write won. Never restore the old snapshot.
                dao.updateWrappingKey(
                    id = row.id,
                    expectedWrappingKeyId = row.wrappingKeyId,
                    expectedWrappedKey = row.wrappedKey,
                    expectedNonce = row.nonce,
                    expectedCiphertext = row.ciphertext,
                    expectedFormat = row.format,
                    expectedUpdatedAt = row.updatedAt,
                    wrappedKey = replacement.wrappedKey,
                    wrappingKeyId = replacement.wrappingKeyId,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Migration is optional maintenance: unavailable target-key authorization, key loss or
            // a failed update must not block a valid reveal/copy/edit. Never roll back a
            // possibly committed update using the old snapshot.
            // The caller still rejects cancellation or a changed session before returning data.
        }
    }

    private suspend fun requireCurrentSession(expected: VaultSession) {
        currentCoroutineContext().ensureActive()
        if (crypto.session.value != expected) throw VaultLockedException()
    }

    override suspend fun delete(id: String) { dao.delete(id) }
    private fun decodeAndWipe(bytes: ByteArray): String =
        try { bytes.decodeToString(throwOnInvalidSequence = true) } finally { bytes.fill(0) }

    private fun PasswordEntity.sealed() = SealedPassword(format, nonce, ciphertext, wrappedKey, wrappingKeyId)
}
