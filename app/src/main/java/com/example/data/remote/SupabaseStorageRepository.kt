package com.example.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.storage.storage
import kotlin.time.Duration.Companion.minutes

/**
 * Validated Supabase Storage access for private support ticket attachments.
 * Uses owner-prefixed paths (`<userId>/<ticketId>/<safeFileName>`), strict MIME allowlist,
 * 5 MiB max size, and short-lived signed URLs. Requires NO broad Android storage permissions.
 */
object AttachmentValidator {
    const val MAX_SIZE_BYTES: Long = 5L * 1024L * 1024L
    const val PRIVATE_BUCKET = "amberly-private-attachments"
    const val PUBLIC_BUCKET = "amberly-public-assets"

    val ALLOWED_MIME_TYPES: Set<String> = setOf(
        "image/jpeg",
        "image/png",
        "image/webp",
        "application/pdf",
    )

    fun sanitizeFileName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_', ' ')
        if (base.isEmpty()) return "attachment"
        return base.take(80)
    }

    fun buildOwnerStoragePath(userId: String, ticketId: String, rawFileName: String): String {
        require(userId.isNotBlank() && !userId.contains("..") && !userId.contains('/')) {
            "Invalid user ID for storage path."
        }
        require(ticketId.isNotBlank() && !ticketId.contains("..") && !ticketId.contains('/')) {
            "Invalid ticket ID for storage path."
        }
        val safeName = sanitizeFileName(rawFileName)
        return "$userId/$ticketId/$safeName"
    }

    fun validate(mimeType: String, sizeBytes: Long): Result<Unit> = runCatching {
        require(mimeType.lowercase() in ALLOWED_MIME_TYPES) {
            "Unsupported file type ($mimeType). Allowed: JPEG, PNG, WebP, or PDF."
        }
        require(sizeBytes in 1L..MAX_SIZE_BYTES) {
            "Attachment must be between 1 byte and 5 MB."
        }
    }
}

class SupabaseStorageRepository(
    private val client: SupabaseClient?,
    private val remoteDataSource: AmberlyRemoteDataSource?,
) {
    val isConfigured: Boolean get() = client != null && remoteDataSource != null

    suspend fun uploadSupportAttachment(
        ticketId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): Result<SupportAttachmentDto> = runCatching {
        val sb = client ?: error("Supabase is not configured.")
        val remote = remoteDataSource ?: error("Supabase remote data source unavailable.")
        val uid = sb.auth.currentUserOrNull()?.id ?: error("Sign in required to upload attachments.")

        AttachmentValidator.validate(mimeType, bytes.size.toLong()).getOrThrow()
        val uniqueName = "${System.currentTimeMillis()}_${AttachmentValidator.sanitizeFileName(fileName)}"
        val path = AttachmentValidator.buildOwnerStoragePath(uid, ticketId, uniqueName)

        val bucket = sb.storage.from(AttachmentValidator.PRIVATE_BUCKET)
        bucket.upload(path = path, data = bytes) { upsert = false }

        try {
            remote.insertSupportAttachment(
                SupportAttachmentDto(
                    ticketId = ticketId,
                    userId = uid,
                    storagePath = path,
                    fileName = AttachmentValidator.sanitizeFileName(fileName),
                    mimeType = mimeType.lowercase(),
                    sizeBytes = bytes.size.toLong(),
                ),
            )
        } catch (err: Throwable) {
            // Roll back the orphaned object if metadata persistence fails.
            runCatching { bucket.delete(path) }
            throw err
        }
    }

    suspend fun createSignedDownloadUrl(storagePath: String): Result<String> = runCatching {
        val sb = client ?: error("Supabase is not configured.")
        require(!storagePath.contains("..")) { "Invalid storage path." }
        sb.storage.from(AttachmentValidator.PRIVATE_BUCKET)
            .createSignedUrl(path = storagePath, expiresIn = 5.minutes)
    }

    suspend fun deleteSupportAttachment(attachment: SupportAttachmentDto): Result<Unit> = runCatching {
        val sb = client ?: error("Supabase is not configured.")
        val remote = remoteDataSource ?: error("Supabase remote data source unavailable.")
        require(!attachment.storagePath.contains("..")) { "Invalid storage path." }
        sb.storage.from(AttachmentValidator.PRIVATE_BUCKET).delete(attachment.storagePath)
        attachment.id?.let { remote.deleteSupportAttachmentRecord(it) }
    }
}
