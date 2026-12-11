package com.sepideh.lilo.password.data

import com.sepideh.lilo.password.domain.model.Password
import com.sepideh.lilo.password.domain.repository.PasswordRepository
import com.sepideh.lilo.password.domain.repository.PasswordServiceRepository
import com.sepideh.lilo.password.domain.crypto.PasswordUnlockRequest
import com.sepideh.lilo.password.domain.crypto.SealedPassword
import com.sepideh.lilo.password.domain.crypto.VaultCrypto
import com.sepideh.lilo.password.domain.crypto.VaultLockedException
import com.sepideh.lilo.password.domain.model.normalizePasswordWebsite
import com.sepideh.lilo.password.domain.validation.PasswordValidationException
import com.sepideh.lilo.password.domain.validation.PasswordValidator

import com.sepideh.lilo.password.data.local.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
class PasswordRepositoryImpl(private val dao: PasswordDao, private val crypto: VaultCrypto, private val services: PasswordServiceRepository) : PasswordRepository {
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
        val row = dao.get(id) ?: return null
        val sealed = row.sealed()
        val secret = decodeAndWipe(crypto.open(sealed, id))
        if (crypto.session.value != session) throw VaultLockedException()
        val service = services.observe().first().find { it.id == row.serviceId }
        if (crypto.session.value != session) throw VaultLockedException()
        return Password(id = row.id, title = row.title, username = row.username, website = row.website,
            secret = secret, notes = row.notes, createdAt = row.createdAt, updatedAt = row.updatedAt,
            serviceId = row.serviceId, serviceName = service?.name.orEmpty(), serviceNameFa = service?.nameFa.orEmpty())
    }

    override suspend fun save(password: Password): Password {
        val errors = PasswordValidator.validate(password)
        if (errors.isNotEmpty()) throw PasswordValidationException(errors)
        val website = requireNotNull(normalizePasswordWebsite(password.website))
        val session = crypto.session.value
        val previous = password.id.takeIf { it.isNotEmpty() }?.let { id ->
            if (!session.unlocked || (session.recordId != null && session.recordId != id)) throw VaultLockedException()
            requireNotNull(dao.get(id))
        }
        val now = Clock.System.now().toEpochMilliseconds()
        val saved = password.copy(id = previous?.id ?: Uuid.random().toString(), title = password.title.trim(),
            username = password.username.trim(), website = website, serviceName = "", serviceNameFa = "",
            createdAt = previous?.createdAt?.takeIf { it != 0L } ?: password.createdAt.takeIf { it != 0L } ?: now, updatedAt = now)
        val bytes = saved.secret.encodeToByteArray(throwOnInvalidSequence = true)
        val sealed = try {
            // Editing preserves the referenced key. Opportunistic migration belongs to
            // a separate, action-independent unlock flow, not this save operation.
            if (previous == null) crypto.seal(bytes, saved.id)
            else crypto.seal(bytes, saved.id, previous.wrappingKeyId)
        } finally { bytes.fill(0) }
        /*
         * The user may press Save and move the app to the background while encryption is still in progress.
         * This locks the vault and changes the session.
         * When editing an existing password, the user is no longer authorized to access it after the vault is locked.
         * Therefore, we compare the current session with the session captured at the beginning of the save operation to prevent
         * saving after the original authorization has been lost.
        */
        if (crypto.session.value != session)
            throw VaultLockedException()
        if (crypto.session.value != session)
            throw VaultLockedException()
        if (crypto.session.value != session) throw VaultLockedException()
        dao.saveWithService(PasswordEntity(saved.id, sealed.format, sealed.nonce, sealed.ciphertext, sealed.wrappedKey,
            saved.title, saved.username, saved.website, saved.createdAt, saved.updatedAt, saved.serviceId,
            saved.notes, wrappingKeyId = sealed.wrappingKeyId))
        return saved
    }

    override suspend fun delete(id: String) { dao.delete(id) }
    private fun decodeAndWipe(bytes: ByteArray): String =
        try { bytes.decodeToString(throwOnInvalidSequence = true) } finally { bytes.fill(0) }

    private fun PasswordEntity.sealed() = SealedPassword(format, nonce, ciphertext, wrappedKey, wrappingKeyId)
}
