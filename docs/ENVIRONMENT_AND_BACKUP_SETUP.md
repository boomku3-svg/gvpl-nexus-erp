# Environment Separation, Automated Backups, and Rollback Guide

## 1. Strict Environment Separation

Keep Development/Staging completely isolated from Production factory data:

- **Production Firebase Project:** `gen-lang-client-0238064153`
- **Production Firestore Database:** `ai-studio-android-gvplnexu-0c2161f7-7f86-4ec8-aa61-03b5102a4491`
- **Production Workspace ID:** `gvpl-main`
- **Staging / Dev Rule:** Use a separate Firebase project or named Firestore database when testing schema changes or destructive migrations. Never point test scripts at `gvpl-main`.
- **Secrets Rule:** Never hardcode service account keys, passphrases, GitHub tokens, or AI keys in client source code or committed files. Store client public keys via platform configuration (`.env.example` / AI Studio Secrets) and store server/CI credentials only in **GitHub Actions Secrets**.

---

## 2. Automated Encrypted Backups (Firebase Spark Free Plan)

The workflow `.github/workflows/firestore-backup.yml` runs daily at **02:30 UTC (08:00 AM IST)** and can also be triggered manually from GitHub Actions (`Run workflow`).

It exports all 36 operational `ALLOWED_BACKUP_COLLECTIONS`, plus `system_counters`, `erp_rollups`, and `workspaceMeta` (excluding ephemeral `presence_sessions`), validates structure with `scripts/verify-backup.mjs`, compresses with `gzip -9`, encrypts with **OpenSSL AES-256-CBC + PBKDF2 (200,000 iterations)**, generates a `.sha256` checksum, deletes plaintext temp files, and uploads the encrypted artifact with **30-day retention**.

### Required GitHub Actions Secrets

Configure at:
`https://github.com/boomku3-svg/gvpl-nexus-erp/settings/secrets/actions`

| Secret Name | Required | Description |
| --- | --- | --- |
| `FIREBASE_SERVICE_ACCOUNT_JSON` | Yes (or `FIREBASE_SERVICE_ACCOUNT`) | Full JSON key (raw JSON or base64) for a backup service account with `Cloud Datastore Viewer` (`roles/datastore.viewer`). Backup and rules/index workflows automatically fall back between `FIREBASE_SERVICE_ACCOUNT_JSON` and `FIREBASE_SERVICE_ACCOUNT`. |
| `FIREBASE_SERVICE_ACCOUNT` | Optional if `FIREBASE_SERVICE_ACCOUNT_JSON` is set | Full JSON key (raw JSON or base64) used by **Validate & Deploy Firestore Rules** (falls back to `FIREBASE_SERVICE_ACCOUNT_JSON`). Deploying rules/indexes requires `Firebase Rules Admin` (`roles/firebaserules.admin`), `Cloud Datastore Index Admin` (`roles/datastore.indexAdmin`), and `Service Usage Consumer` (`roles/serviceusage.serviceUsageConsumer`). |
| `BACKUP_ENCRYPTION_PASSPHRASE` | Yes | Strong random passphrase (minimum 24 characters). Store a copy in your company password manager — encrypted backups cannot be restored without it. |
| `FIREBASE_PROJECT_ID` | Optional | Defaults to `gen-lang-client-0238064153`. Override when targeting a staging project. |
| `FIRESTORE_DATABASE_ID` | Optional | Defaults to `ai-studio-android-gvplnexu-0c2161f7-7f86-4ec8-aa61-03b5102a4491`. |
| `WORKSPACE_ID` | Optional | Defaults to `gvpl-main`. |

Until both a service account secret (`FIREBASE_SERVICE_ACCOUNT_JSON` or `FIREBASE_SERVICE_ACCOUNT`) and `BACKUP_ENCRYPTION_PASSPHRASE` are configured, scheduled backup runs skip gracefully with a notice so they do not send daily failure alerts; manual backup or rules/index deploy runs fail explicitly with exact missing-secret or missing-IAM-role diagnostics.

### Creating the Least-Privilege Service Account(s)

1. Open Google Cloud Console IAM & Admin -> Service Accounts for project `gen-lang-client-0238064153`.
2. For scheduled backups only, create `gvpl-firestore-backup-ro` and grant **Cloud Datastore Viewer** (`roles/datastore.viewer`).
3. If using the same (or a dedicated) service account to deploy Firestore rules & composite indexes via **Validate & Deploy Firestore Rules**, also grant **Firebase Rules Admin** (`roles/firebaserules.admin`), **Cloud Datastore Index Admin** (`roles/datastore.indexAdmin`), and **Service Usage Consumer** (`roles/serviceusage.serviceUsageConsumer`).
4. Create a JSON key, copy its full contents into GitHub Secret `FIREBASE_SERVICE_ACCOUNT_JSON` (and/or `FIREBASE_SERVICE_ACCOUNT` in Repository Secrets or the `firebase-production` environment), and delete the downloaded JSON file from your computer.

---

## 3. Encrypted Backup Restore-Verification Drill

Run this drill monthly and before major ERP upgrades:

1. Download the latest `gvpl-firestore-backup-<timestamp>` artifact zip from GitHub Actions and unzip it.
2. Verify checksum integrity:
   ```bash
   sha256sum -c gvpl-nexus-backup-<timestamp>.json.gz.enc.sha256
   ```
3. Decrypt using your saved passphrase:
   ```bash
   openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 \
     -in gvpl-nexus-backup-<timestamp>.json.gz.enc \
     -out gvpl-nexus-backup-<timestamp>.json.gz
   ```
4. Decompress:
   ```bash
   gunzip gvpl-nexus-backup-<timestamp>.json.gz
   ```
5. Validate backup schema and document counts:
   ```bash
   node scripts/verify-backup.mjs gvpl-nexus-backup-<timestamp>.json
   ```
6. To restore records, sign in as Admin, open **App Settings -> Backup & Restore**, load the decrypted JSON file, review the collection counts in the preview modal, and run a merge/restore only after verifying workspace ID matches.

---

## 4. Rollback Procedure After a Faulty Release

1. Stop affected shop-floor clients from submitting new writes if data corruption is suspected.
2. Revert the bad commit on `main` using GitHub UI (**Revert**) or `git revert <commit-sha>` and push so GitHub Actions rebuilds the previous known-good APK and Desktop/Web installers.
3. Verify the most recent healthy `gvpl-firestore-backup-<timestamp>` artifact using Section 3 above.
4. Restore only affected collections via **App Settings -> Backup & Restore** (or into a staging database first to compare counts before overwriting production records).
5. Confirm `audit_logs` records remain intact and verify one Sales Order, PRC, Valve Serial, and MTC record before resuming full shift operations.
