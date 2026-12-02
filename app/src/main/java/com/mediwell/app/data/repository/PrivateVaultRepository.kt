package com.mediwell.app.data.repository

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.mediwell.app.data.client.SupabaseClientProvider
import com.mediwell.app.data.model.AllergyRecord
import com.mediwell.app.data.model.FindingEntity
import com.mediwell.app.data.model.MedicationEntity
import com.mediwell.app.data.model.MedicationItem
import com.mediwell.app.data.model.PatientProfile
import com.mediwell.app.data.model.PrivateVaultDocument
import com.mediwell.app.data.model.PrivateVaultRow
import com.mediwell.app.data.model.PrivateVaultWriteArgs
import com.mediwell.app.data.model.ReportEntity
import com.mediwell.app.util.Config
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Client-side encrypted storage for patient-owned data. Supabase receives only the
 * encrypted document and a passphrase-wrapped random data key.
 */
class PrivateVaultRepository(context: Context) {
    private val appContext = context.applicationContext
    private val cache = appContext.getSharedPreferences("private_vault_key_cache", Context.MODE_PRIVATE)
    private val cryptoMutex = Mutex()
    private val keys = mutableMapOf<String, ByteArray>()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun hasRemoteVault(userId: String): Boolean = fetchRow(userId) != null

    suspend fun tryAutoUnlock(userId: String): Boolean = cryptoMutex.withLock {
        if (!Config.isSupabaseConfigured) return@withLock false
        val wrappedLocal = cache.getString(cacheKey(userId), null) ?: return@withLock false
        val row = fetchRow(userId) ?: return@withLock false
        val dataKey = runCatching { decryptLocalKey(userId, wrappedLocal) }.getOrNull() ?: return@withLock false
        runCatching { decryptPayload(row, dataKey) }.getOrElse { dataKey.fill(0); return@withLock false }
        keys[userId]?.fill(0)
        keys[userId] = dataKey
        finishLegacyMigrationIfNeeded(userId, row, dataKey)
        true
    }

    suspend fun unlockOrCreate(userId: String, passphrase: String) = cryptoMutex.withLock {
        require(passphrase.length >= MIN_PASSPHRASE_LENGTH) { "Use a vault passphrase with at least 12 characters." }
        check(Config.isSupabaseConfigured) { "Secure cloud storage is unavailable until Supabase is configured." }

        val existing = fetchRow(userId)
        val dataKey: ByteArray
        val row: PrivateVaultRow
        if (existing == null) {
            val salt = randomBytes(SALT_BYTES)
            dataKey = randomBytes(DATA_KEY_BYTES)
            val legacy = readLegacyData(userId)
            val kek = passphraseKey(passphrase, salt)
            val wrappedKey = try { encrypt(kek, dataKey, aad(userId, "wrapped-key")) }
            finally { kek.fill(0) }
            val payload = encrypt(dataKey, json.encodeToString(legacy).encodeToByteArray(), aad(userId, "vault-payload"))
            row = PrivateVaultRow(
                userId = userId,
                kdfSalt = encode(salt),
                wrappedDataKey = encode(wrappedKey.ciphertext),
                wrappedDataKeyNonce = encode(wrappedKey.nonce),
                payloadCiphertext = encode(payload.ciphertext),
                payloadNonce = encode(payload.nonce),
                revision = 1,
                legacyMigrationComplete = false
            )
            SupabaseClientProvider.client.from("user_private_vault").insert(row)
        } else {
            val kek = passphraseKey(passphrase, decode(existing.kdfSalt))
            dataKey = try {
                decrypt(kek, decode(existing.wrappedDataKeyNonce), decode(existing.wrappedDataKey), aad(userId, "wrapped-key"))
            } catch (_: Exception) {
                throw IllegalArgumentException("Incorrect vault passphrase or damaged vault data.")
            } finally {
                kek.fill(0)
            }
            decryptPayload(existing, dataKey) // Verify the passphrase before caching the key.
            row = existing
        }

        keys[userId]?.fill(0)
        keys[userId] = dataKey
        cache.edit().putString(cacheKey(userId), encryptLocalKey(userId, dataKey)).apply()
        finishLegacyMigrationIfNeeded(userId, row, dataKey)
    }

    suspend fun read(userId: String): PrivateVaultDocument = cryptoMutex.withLock {
        val key = keys[userId] ?: error("Unlock your private data vault to continue.")
        val row = fetchRow(userId) ?: error("The private data vault is missing.")
        decryptPayload(row, key)
    }

    suspend fun update(userId: String, transform: (PrivateVaultDocument) -> PrivateVaultDocument): PrivateVaultDocument = cryptoMutex.withLock {
        val key = keys[userId] ?: error("Unlock your private data vault to continue.")
        repeat(3) {
            val row = fetchRow(userId) ?: error("The private data vault is missing.")
            val current = decryptPayload(row, key)
            val updated = transform(current)
            val encrypted = encrypt(key, json.encodeToString(updated).encodeToByteArray(), aad(userId, "vault-payload"))
            val revision = runCatching {
                SupabaseClientProvider.client.postgrest.rpc(
                    "save_private_vault_payload",
                    PrivateVaultWriteArgs(encode(encrypted.ciphertext), encode(encrypted.nonce), row.revision)
                ).decodeAs<Long>()
            }.getOrNull()
            if (revision == row.revision + 1) return@withLock updated
        }
        error("This vault changed on another device. Reopen it and try again.")
    }

    fun lock(userId: String? = null) {
        if (userId == null) {
            keys.values.forEach { it.fill(0) }
            keys.clear()
        } else {
            keys.remove(userId)?.fill(0)
        }
    }

    private suspend fun fetchRow(userId: String): PrivateVaultRow? =
        SupabaseClientProvider.client.from("user_private_vault").select {
            filter { eq("user_id", userId) }
        }.decodeSingleOrNull<PrivateVaultRow>()

    private fun decryptPayload(row: PrivateVaultRow, key: ByteArray): PrivateVaultDocument = json.decodeFromString(
        decode(key, decode(row.payloadNonce), decode(row.payloadCiphertext), aad(row.userId, "vault-payload")).decodeToString()
    )

    private suspend fun finishLegacyMigrationIfNeeded(userId: String, row: PrivateVaultRow, key: ByteArray) {
        if (row.legacyMigrationComplete) return
        val current = decryptPayload(row, key)
        val legacy = readLegacyData(userId)
        val merged = mergeLegacy(current, legacy)
        val encrypted = encrypt(key, json.encodeToString(merged).encodeToByteArray(), aad(userId, "vault-payload"))
        SupabaseClientProvider.client.postgrest.rpc(
            "save_private_vault_payload",
            PrivateVaultWriteArgs(encode(encrypted.ciphertext), encode(encrypted.nonce), row.revision)
        ).decodeAs<Long>()
        clearLegacyData(userId)
        SupabaseClientProvider.client.from("user_private_vault").update({
            set("legacy_migration_complete", true)
        }) { filter { eq("user_id", userId) } }
    }

    private fun mergeLegacy(current: PrivateVaultDocument, legacy: PrivateVaultDocument) = current.copy(
        profile = current.profile ?: legacy.profile,
        allergies = (current.allergies + legacy.allergies).distinctBy { it.id.ifBlank { it.allergenName } },
        medications = (current.medications + legacy.medications).distinctBy { it.id },
        reports = (current.reports + legacy.reports).distinctBy { it.id },
        findings = (current.findings + legacy.findings).distinctBy { it.id }
    )

    private suspend fun readLegacyData(userId: String): PrivateVaultDocument {
        val client = SupabaseClientProvider.client
        val profile = client.from("patient_profiles").select { filter { eq("user_id", userId) } }
            .decodeList<LegacyProfile>().firstOrNull()
        val conditions = client.from("patient_conditions").select { filter { eq("user_id", userId) } }
            .decodeList<LegacyCondition>()
        val otherMeds = client.from("patient_other_medicines").select { filter { eq("user_id", userId) } }
            .decodeList<LegacyOtherMedicine>()
        val allergies = client.from("patient_allergies").select { filter { eq("user_id", userId) } }
            .decodeList<LegacyAllergy>()
        val medications = client.from("medications").select { filter { eq("user_id", userId) } }
            .decodeList<MedicationEntity>()
        val compositions = client.from("medication_compositions").select { filter { eq("user_id", userId) } }
            .decodeList<LegacyComposition>()
        val reports = client.from("reports").select { filter { eq("user_id", userId) } }
            .decodeList<ReportEntity>()
        val findings = client.from("findings").select { filter { eq("user_id", userId) } }
            .decodeList<LegacyFinding>().map {
                FindingEntity(
                    id = it.id.toString(), userId = userId,
                    medicationId1 = it.medicationId1.toString(), medicationId2 = it.medicationId2?.toString(),
                    type = it.type, severity = it.severity.orEmpty(), source = it.source.orEmpty(),
                    confidence = it.confidence, createdAt = it.createdAt
                )
            }
        val compositionsByMedication = compositions.groupBy { it.medicationId }

        return PrivateVaultDocument(
            profile = profile?.let { row ->
                PatientProfile(
                    id = row.id.toString(), userId = userId, fullName = row.fullName, phone = row.phone,
                    dateOfBirth = row.dateOfBirth, city = row.city,
                    medicalConditions = conditions.filter { it.category == "medical" }.map { it.conditionName },
                    kidneyConditions = conditions.filter { it.category == "kidney" }.map { it.conditionName },
                    liverConditions = conditions.filter { it.category == "liver" }.map { it.conditionName },
                    otherMedicines = otherMeds.map { it.medicineName }, consentDataUse = row.allowDataUse,
                    consentShareProfessional = row.allowSharing, hasSeenOnboarding = row.hasSeenOnboarding
                )
            },
            allergies = allergies.map { AllergyRecord(it.id.toString(), userId, it.allergenName, it.reaction, it.severity, it.createdAt, it.updatedAt) },
            medications = medications.map { med ->
                val ingredients = compositionsByMedication[med.id].orEmpty().sortedBy { it.id }.map { it.ingredientText }
                MedicationItem(
                    id = med.id.toString(), userId = userId, rawName = med.rawName, matchedRxcui = med.matchedRxcui,
                    matchedBrandId = med.matchedBrandId, dose = med.dose.orEmpty(), frequency = med.frequency.orEmpty(),
                    route = med.route.orEmpty(), source = med.source, normalizedIngredient = med.rawName,
                    isVerified = med.matchedRxcui != null, compositions = ingredients
                )
            },
            reports = reports,
            findings = findings
        )
    }

    private suspend fun clearLegacyData(userId: String) {
        val client = SupabaseClientProvider.client
        client.from("reports").delete { filter { eq("user_id", userId) } }
        client.from("findings").delete { filter { eq("user_id", userId) } }
        client.from("medication_compositions").delete { filter { eq("user_id", userId) } }
        client.from("medications").delete { filter { eq("user_id", userId) } }
        client.from("patient_allergies").delete { filter { eq("user_id", userId) } }
        client.from("patient_conditions").delete { filter { eq("user_id", userId) } }
        client.from("patient_other_medicines").delete { filter { eq("user_id", userId) } }
        client.from("patient_profiles").delete { filter { eq("user_id", userId) } }
    }

    private fun passphraseKey(passphrase: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, DATA_KEY_BYTES * 8)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }

    private fun encryptLocalKey(userId: String, dataKey: ByteArray): String {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateLocalWrappingKey(userId))
        cipher.updateAAD(aad(userId, "local-key"))
        return encode(cipher.iv + cipher.doFinal(dataKey))
    }

    private fun decryptLocalKey(userId: String, encoded: String): ByteArray {
        val data = decode(encoded)
        val nonce = data.copyOfRange(0, GCM_NONCE_BYTES)
        val ciphertext = data.copyOfRange(GCM_NONCE_BYTES, data.size)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateLocalWrappingKey(userId), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad(userId, "local-key"))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateLocalWrappingKey(userId: String): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "mediwell-vault-${encode(java.security.MessageDigest.getInstance("SHA-256").digest(userId.encodeToByteArray())).take(24)}"
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = javax.crypto.KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    private fun encrypt(key: ByteArray, plaintext: ByteArray, associatedData: ByteArray): CipherText {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        cipher.updateAAD(associatedData)
        return CipherText(cipher.iv, cipher.doFinal(plaintext))
    }

    private fun decrypt(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, associatedData: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(associatedData)
        return cipher.doFinal(ciphertext)
    }

    private fun aad(userId: String, purpose: String) = "mediwell-vault-v1:$userId:$purpose".encodeToByteArray()
    private fun randomBytes(size: Int) = ByteArray(size).also(SecureRandom()::nextBytes)
    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(value: String) = Base64.decode(value, Base64.NO_WRAP)
    private fun cacheKey(userId: String) = "key_${UUID.nameUUIDFromBytes(userId.encodeToByteArray())}"

    private data class CipherText(val nonce: ByteArray, val ciphertext: ByteArray)

    @Serializable private data class LegacyProfile(
        val id: Long = 0,
        @SerialName("full_name") val fullName: String? = null,
        val phone: String? = null,
        @SerialName("date_of_birth") val dateOfBirth: String? = null,
        val city: String? = null,
        @SerialName("allow_data_use") val allowDataUse: Boolean = false,
        @SerialName("allow_sharing") val allowSharing: Boolean = false,
        @SerialName("has_seen_onboarding") val hasSeenOnboarding: Boolean = false
    )
    @Serializable private data class LegacyCondition(@SerialName("category") val category: String, @SerialName("condition_name") val conditionName: String)
    @Serializable private data class LegacyOtherMedicine(@SerialName("medicine_name") val medicineName: String)
    @Serializable private data class LegacyAllergy(
        val id: Long, @SerialName("allergen_name") val allergenName: String, val reaction: String? = null,
        val severity: String = "Not specified", @SerialName("created_at") val createdAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null
    )
    @Serializable private data class LegacyComposition(
        val id: Long, @SerialName("medication_id") val medicationId: Long,
        @SerialName("ingredient_text") val ingredientText: String
    )
    @Serializable private data class LegacyFinding(
        val id: Long, @SerialName("medication_id_1") val medicationId1: Long,
        @SerialName("medication_id_2") val medicationId2: Long? = null,
        val type: String, val severity: String? = null, val source: String? = null,
        val confidence: String, @SerialName("created_at") val createdAt: String? = null
    )

    private companion object {
        const val MIN_PASSPHRASE_LENGTH = 12
        const val DATA_KEY_BYTES = 32
        const val SALT_BYTES = 16
        const val GCM_NONCE_BYTES = 12
        const val PBKDF2_ITERATIONS = 600_000
        const val AES_GCM = "AES/GCM/NoPadding"
    }
}
