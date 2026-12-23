package com.sepideh.lilo.password.data.crypto

import com.sepideh.lilo.password.data.crypto.model.WrappingKey
import com.sepideh.lilo.password.data.crypto.model.WrappingKeyInspection
import com.sepideh.lilo.password.data.crypto.model.WrappingKeyPolicy

internal interface PlatformWrappingKeys {
    val historicalKey: WrappingKey.Historical
    val creationPolicy: WrappingKeyPolicy

    /** Includes supported policies of previously generated keys after the creation default changes. */
    fun supportsPolicy(policy: WrappingKeyPolicy): Boolean

    /**
     * Inspect without prompting. Verify native policy and private-key health before returning
     * the public fingerprint. Distinguish permanent loss from a missing public item with a surviving private key.
     * An expired auth window alone is compatible with public-key use. Propagate ambiguous
     * lookups, policy mismatches, cancellation and unavailable protected storage. For the
     * legacy Android reinspection, require the verified candidate to appear in the listing
     * before accepting loss of the previous writer.
     */
    suspend fun inspectForWriting(key: WrappingKey.Generated, verifiedCandidateId: String? = null): WrappingKeyInspection

    /**
     * Require device security and an unused native identity (both tags on iOS). Never replace
     * an item. Return SHA-256 only after verifying the persisted pair, its policy and public
     * read-back. On partial persistence, fail and leave the items under this identity.
     */
    suspend fun createVerified(id: String, policy: WrappingKeyPolicy): ByteArray
}
