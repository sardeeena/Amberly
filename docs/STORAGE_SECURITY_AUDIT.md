# Storage Security Audit

## 1. Buckets & Policies
Two Supabase Storage buckets are used:
- **`amberly-public-assets`**: Public catalog banners (task/reward images). Staff-only write and delete (`public_assets_staff_delete` added in `20261230000700`).
- **`amberly-private-attachments`**: Private support ticket attachments. Owner-scoped read/insert/delete (`private_attachments_owner_delete` added in `20261230000700`) paired with `public.support_attachments` metadata table (`support_attachments_select`, `support_attachments_insert`, `support_attachments_delete`).

## 2. Input Validation & Path Safety
`AttachmentValidator` (`app/src/main/java/com/example/data/remote/SupabaseStorageRepository.kt`) enforces:
- **MIME allowlist:** `image/jpeg`, `image/png`, `image/webp`, `application/pdf` only.
- **Size limit:** `1L..5_242_880L` bytes (5 MiB max).
- **Filename sanitization:** strips directory segments (`/` and `\`), replaces unsafe characters with `_`, trims dots/underscores/spaces, caps length at 80 chars.
- **Owner-prefixed paths:** `<userId>/<ticketId>/<timestamp>_<safeFileName>`; rejects blank values, `..`, and `/` in `userId` or `ticketId`.
- **Orphan rollback:** if `support_attachments` metadata insert fails after upload, `SupabaseStorageRepository.uploadSupportAttachment` deletes the uploaded Storage object.
- **Short-lived downloads:** private attachments are accessed via `createSignedUrl(..., expiresIn = 5.minutes)`.

## 3. Google Play Policy Compliance
- Uses Android's zero-permission Storage Access Framework (`ActivityResultContracts.OpenDocument`) inside `HelpSupportScreen`.
- Requests **no** broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`).

## 4. Verification & Remaining Checks
- `ProductionCompletionTest` verifies MIME allowlist, 0-byte and >5 MiB rejections, filename sanitization, and path traversal rejection.
- **Remaining:** Live upload/signed-URL/delete verification against the deployed Supabase project after applying migration `20261230000700` on a real device/emulator.
