import React, { useRef, useState } from 'react';
import { Camera, Check, ExternalLink, FileText, Loader2, Trash2, Upload } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { compressImageFileToDataUrl } from '../lib/phase3Engines';
import { openValidatedHttpsUrl } from '../lib/storageTransfer';
import {
  buildDriveAttachmentUrl,
  formatStorageBytes,
  hasActiveDriveRelay,
  isImageDataUrl,
  parseDriveAttachment,
  uploadFileToGoogleDrive,
  uploadFileViaCompanyDriveRelay,
} from '../lib/googleDrive';

interface DriveAttachmentControlProps {
  value: string;
  onChange: (nextValue: string) => void;
  categoryPrefix: string;
  refNo?: string;
  label?: string;
  allowInlineImageFallback?: boolean;
}

export const DriveAttachmentControl: React.FC<DriveAttachmentControlProps> = ({
  value,
  onChange,
  categoryPrefix,
  refNo = '',
  label = 'Attach PDF / Certificate / Drawing (5 TB Google Drive)',
  allowInlineImageFallback = true,
}) => {
  const { companyInfo, driveSession, connectGoogleDrive, notify } = useErp();
  const [uploading, setUploading] = useState(false);
  const driveInputRef = useRef<HTMLInputElement | null>(null);
  const photoInputRef = useRef<HTMLInputElement | null>(null);

  const relayActive = hasActiveDriveRelay(companyInfo);
  const parsedDrive = parseDriveAttachment(value);
  const hasInlineImage = isImageDataUrl(value);

  const handleDriveFilePick = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setUploading(true);
    try {
      let uploaded;
      if (relayActive && companyInfo?.driveRelayUrl && companyInfo?.driveRelaySecret) {
        uploaded = await uploadFileViaCompanyDriveRelay(
          companyInfo.driveRelayUrl,
          companyInfo.driveRelaySecret,
          file,
          { categoryPrefix, refNo }
        );
      } else {
        let session = driveSession?.accessToken ? driveSession : await connectGoogleDrive();
        try {
          uploaded = await uploadFileToGoogleDrive(session.accessToken, file, {
            categoryPrefix,
            refNo,
          });
        } catch (firstErr) {
          const msg = firstErr instanceof Error ? firstErr.message.toLowerCase() : '';
          if (msg.includes('expired') || msg.includes('401')) {
            session = await connectGoogleDrive();
            uploaded = await uploadFileToGoogleDrive(session.accessToken, file, {
              categoryPrefix,
              refNo,
            });
          } else {
            throw firstErr;
          }
        }
      }
      const attachmentUrl = buildDriveAttachmentUrl(uploaded);
      onChange(attachmentUrl);
      const destLabel = relayActive ? 'Company 5 TB Google Drive' : 'Google Drive';
      notify(`Saved to ${destLabel}: ${uploaded.name} (${formatStorageBytes(uploaded.sizeBytes)})`, 'success');
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Google Drive upload failed.', 'error');
    } finally {
      setUploading(false);
    }
  };

  const handleQuickPhotoPick = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    try {
      const dataUrl = await compressImageFileToDataUrl(file, 520, 0.72);
      onChange(dataUrl);
      notify('Compressed photo attached.', 'success');
    } catch {
      notify('Unable to compress photo. Try uploading to Google Drive instead.', 'error');
    }
  };

  return (
    <div className="p-2.5 rounded-lg border border-dashed border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2 text-xs">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <span className="font-semibold text-[var(--gvpl-text-sec)] flex items-center gap-1.5">
            <FileText className="w-3.5 h-3.5 text-emerald-600" />
            {label}
          </span>
          {relayActive && (
            <span className="px-2 py-0.5 rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 text-[10px] font-bold">
              Company 5 TB Vault{companyInfo?.driveRelayOwnerEmail ? ` (${companyInfo.driveRelayOwnerEmail})` : ''}
            </span>
          )}
        </div>
        <div className="flex flex-wrap items-center gap-1.5">
          <button
            type="button"
            disabled={uploading}
            onClick={() => driveInputRef.current?.click()}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-emerald-600 text-white font-semibold hover:bg-emerald-700 disabled:opacity-60"
          >
            {uploading ? <Loader2 className="w-3 h-3 animate-spin" /> : <Upload className="w-3 h-3" />}
            {uploading
              ? 'Uploading to 5 TB Drive...'
              : parsedDrive
                ? 'Replace Drive PDF / Photo'
                : relayActive
                  ? 'Upload PDF / Photo to 5 TB Drive'
                  : 'Upload PDF / File to Drive'}
          </button>
          <input
            ref={driveInputRef}
            type="file"
            accept="application/pdf,image/*,.pdf"
            className="hidden"
            onChange={(e) => void handleDriveFilePick(e)}
          />
          {allowInlineImageFallback && (
            <>
              <button
                type="button"
                disabled={uploading}
                onClick={() => photoInputRef.current?.click()}
                className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
              >
                <Camera className="w-3 h-3" />
                Quick Photo
              </button>
              <input
                ref={photoInputRef}
                type="file"
                accept="image/*"
                className="hidden"
                onChange={(e) => void handleQuickPhotoPick(e)}
              />
            </>
          )}
        </div>
      </div>

      {parsedDrive && (
        <div className="flex flex-wrap items-center justify-between gap-2 px-2.5 py-1.5 rounded bg-emerald-500/10 border border-emerald-500/30">
          <div className="min-w-0">
            <div className="font-semibold text-emerald-800 dark:text-emerald-200 truncate">{parsedDrive.name}</div>
            <div className="text-[10px] font-mono text-emerald-700/80 dark:text-emerald-300/80">
              Google Drive Vault {parsedDrive.sizeBytes > 0 ? `• ${formatStorageBytes(parsedDrive.sizeBytes)}` : ''}
            </div>
          </div>
          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={() => openValidatedHttpsUrl(parsedDrive.viewUrl)}
              className="inline-flex items-center gap-1 px-2 py-1 rounded bg-white dark:bg-slate-900 border border-emerald-500/40 text-emerald-700 dark:text-emerald-300 font-semibold"
            >
              <ExternalLink className="w-3 h-3" /> Open PDF
            </button>
            <button
              type="button"
              onClick={() => onChange('')}
              className="p-1 rounded text-rose-600 hover:bg-rose-500/10"
              title="Remove attachment"
            >
              <Trash2 className="w-3.5 h-3.5" />
            </button>
          </div>
        </div>
      )}

      {!parsedDrive && hasInlineImage && (
        <div className="flex items-center justify-between gap-2 px-2.5 py-1.5 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
          <div className="flex items-center gap-2">
            <img src={value} alt="Attached scan" className="h-10 w-10 rounded object-cover border border-[var(--gvpl-border)]" />
            <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-emerald-600">
              <Check className="w-3.5 h-3.5" />
              Image Scan Attached
            </span>
          </div>
          <button
            type="button"
            onClick={() => onChange('')}
            className="text-xs text-rose-600 font-semibold hover:underline"
          >
            Remove
          </button>
        </div>
      )}
    </div>
  );
};

export const DriveRowAttachmentChip: React.FC<{ value?: string | null }> = ({ value }) => {
  const parsed = parseDriveAttachment(value);
  if (parsed) {
    return (
      <button
        type="button"
        onClick={() => openValidatedHttpsUrl(parsed.viewUrl)}
        title={`Open ${parsed.name} in Google Drive`}
        className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-bold bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/25"
      >
        <FileText className="w-3 h-3" />
        PDF (Drive)
      </button>
    );
  }
  if (isImageDataUrl(value)) {
    return (
      <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-emerald-500/15 text-emerald-700 dark:text-emerald-300">
        Photo
      </span>
    );
  }
  return null;
};
