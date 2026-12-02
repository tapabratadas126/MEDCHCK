package com.mediwell.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PrivateVaultDocument(
    val profile: PatientProfile? = null,
    val allergies: List<AllergyRecord> = emptyList(),
    val medications: List<MedicationItem> = emptyList(),
    val reports: List<ReportEntity> = emptyList(),
    val findings: List<FindingEntity> = emptyList()
)

@Serializable
data class PrivateVaultRow(
    @SerialName("user_id") val userId: String,
    @SerialName("kdf_salt") val kdfSalt: String,
    @SerialName("wrapped_data_key") val wrappedDataKey: String,
    @SerialName("wrapped_data_key_nonce") val wrappedDataKeyNonce: String,
    @SerialName("payload_ciphertext") val payloadCiphertext: String,
    @SerialName("payload_nonce") val payloadNonce: String,
    @SerialName("revision") val revision: Long = 1,
    @SerialName("legacy_migration_complete") val legacyMigrationComplete: Boolean = false
)

@Serializable
data class PrivateVaultWriteArgs(
    @SerialName("p_payload_ciphertext") val payloadCiphertext: String,
    @SerialName("p_payload_nonce") val payloadNonce: String,
    @SerialName("p_expected_revision") val expectedRevision: Long
)
