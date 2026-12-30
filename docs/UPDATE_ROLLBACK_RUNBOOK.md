# GVPL Nexus ERP — Update Rollback & Disaster Recovery Runbook

## 1. Android APK Release Rollback
- All signed APKs are published per GitHub release tag (`vX.Y.Z`).
- To roll back a bad release:
  1. Download the previous known-good signed APK from GitHub Releases.
  2. Never bump `versionCode` downward on Play-style installs unless reinstalling or shipping a hotfix bump (`vX.Y.(Z+1)`) rebuilt from the last known-good commit tag.
  3. Verify `debug.keystore` / release signing certificate fingerprint matches before distribution.
  4. Verify Firestore schema compatibility and `AppSettings` backup restore compatibility on one test handset before plant-wide rollout.

## 2. Desktop Web & Electron Rollback
- Desktop Web (`desktop-web/dist/`) is deployed statically; keep the previous build artifact tagged in GitHub Actions artifacts or Releases.
- Service worker updates auto-refresh only when zero unsaved form drafts exist (`formDrafts.tsx`).
- Electron installers (`win-x64`, `mac-arm64/x64`, `linux-x64`) are versioned under GitHub Releases (`DESKTOP_RELEASE_TAG`). Users can reinstall the previous release artifact cleanly without losing Firestore cloud data.

## 3. Firestore Backup & DR Drill Procedure
1. Trigger manual or scheduled backup via `.github/workflows/firestore-backup.yml` or `node scripts/backup-firestore.mjs`.
2. Run integrity verification: `node scripts/verify-backup.mjs <backup-file.json>`.
3. Canonical export schema is an object map keyed by `docId` (`{ docId: { ...fields } }`). Restore accepts both object-map and legacy array schemas.
4. Before any production restore, run `AdminDiagnosticsPanel` / `AdminDiagnosticsCard` Smoke Checks + Synthetic Health Probes, capture a fresh pre-restore snapshot, and execute restore behind Step-Up `STRICT_ADMIN_REAUTH`.
5. After restore, run Cross-System Reconciliation (`Stock vs Ledger`, `PO vs GRN vs Bill`, `Serial QC vs Dispatch`) and verify zero critical findings.

## 4. Saga Recovery Queue Procedure
- If a multi-step transaction (`GRN_STOCK_PO`, `PRODUCTION_STAGE_TRANSITION`, `DISPATCH_STOCK_SERIAL_GST`, `CLOUD_STORAGE_MIGRATION`) fails after retries:
  1. Prior completed steps are compensated in strict reverse order.
  2. The saga is parked in the Admin Recovery Queue as `COMPENSATED_PARKED` (or `NEEDS_MANUAL_COMPENSATION` if a rollback step also failed).
  3. Admins inspect the redacted error summary in **App Settings -> Security / Diagnostics**, correct the underlying cause, verify the ledger via Cross-System Reconciliation, and mark the entry **Resolved**.
