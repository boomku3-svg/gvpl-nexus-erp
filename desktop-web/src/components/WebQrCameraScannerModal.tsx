import React, { useEffect, useRef, useState } from 'react';
import jsQR from 'jsqr';
import { Camera, QrCode, Upload } from 'lucide-react';
import { Modal } from './UiPrimitives';

interface WebQrCameraScannerModalProps {
  open: boolean;
  onClose: () => void;
  onDecoded: (rawPayload: string) => void;
  title?: string;
}

type BarcodeDetectorLike = {
  detect: (source: CanvasImageSource) => Promise<Array<{ rawValue?: string }>>;
};

export const WebQrCameraScannerModal: React.FC<WebQrCameraScannerModalProps> = ({
  open,
  onClose,
  onDecoded,
  title = 'Scan QR / Barcode Label',
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const rafRef = useRef<number | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const [cameraError, setCameraError] = useState<string | null>(null);
  const [cameraActive, setCameraActive] = useState(false);
  const [manualText, setManualText] = useState('');

  useEffect(() => {
    if (!open) {
      if (rafRef.current != null) cancelAnimationFrame(rafRef.current);
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
      }
      setCameraActive(false);
      setCameraError(null);
      setManualText('');
      return;
    }

    let cancelled = false;
    const startCamera = async () => {
      if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        setCameraError('Camera API is unavailable in this browser. Upload a QR image or paste payload below.');
        return;
      }
      try {
        const stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: 'environment' } },
          audio: false,
        });
        if (cancelled) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        streamRef.current = stream;
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          await videoRef.current.play();
        }
        setCameraActive(true);
        setCameraError(null);

        const DetectorCtor = (
          window as unknown as { BarcodeDetector?: new (opts?: { formats?: string[] }) => BarcodeDetectorLike }
        ).BarcodeDetector;
        const detector = DetectorCtor
          ? new DetectorCtor({ formats: ['qr_code', 'code_128', 'code_39', 'ean_13'] })
          : null;

        let lastTick = 0;
        const scanFrame = async (now: number) => {
          if (cancelled) return;
          if (now - lastTick >= 180) {
            lastTick = now;
            const video = videoRef.current;
            const canvas = canvasRef.current;
            if (video && canvas && video.readyState >= 2 && video.videoWidth > 0) {
              const w = video.videoWidth;
              const h = video.videoHeight;
              if (canvas.width !== w) canvas.width = w;
              if (canvas.height !== h) canvas.height = h;
              const ctx = canvas.getContext('2d', { willReadFrequently: true });
              if (ctx) {
                ctx.drawImage(video, 0, 0, w, h);
                if (detector) {
                  try {
                    const hits = await detector.detect(canvas);
                    const found = hits.find((x) => x.rawValue && x.rawValue.trim())?.rawValue?.trim();
                    if (found) {
                      onDecoded(found);
                      onClose();
                      return;
                    }
                  } catch {
                    // fall back to jsQR below
                  }
                }
                const imgData = ctx.getImageData(0, 0, w, h);
                const qr = jsQR(imgData.data, w, h, { inversionAttempts: 'dontInvert' });
                if (qr?.data?.trim()) {
                  onDecoded(qr.data.trim());
                  onClose();
                  return;
                }
              }
            }
          }
          rafRef.current = requestAnimationFrame(scanFrame);
        };
        rafRef.current = requestAnimationFrame(scanFrame);
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Camera permission denied';
        setCameraError(`Unable to access camera (${msg}). Upload a QR image or paste/type code below.`);
      }
    };

    void startCamera();

    return () => {
      cancelled = true;
      if (rafRef.current != null) cancelAnimationFrame(rafRef.current);
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
      }
    };
  }, [open, onClose, onDecoded]);

  const handleImageFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    try {
      const bitmap = await createImageBitmap(file);
      const canvas = document.createElement('canvas');
      canvas.width = bitmap.width;
      canvas.height = bitmap.height;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;
      ctx.drawImage(bitmap, 0, 0);
      const imgData = ctx.getImageData(0, 0, canvas.width, canvas.height);
      const qr = jsQR(imgData.data, canvas.width, canvas.height);
      if (qr?.data?.trim()) {
        onDecoded(qr.data.trim());
        onClose();
      } else {
        setCameraError('No readable QR code found in the selected image. Try clearer framing or manual entry.');
      }
    } catch {
      setCameraError('Could not decode image file.');
    }
  };

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={title}
      subtitle="Scan GVPL QC Ok QR tags, PRC travel sheets, or Code 128 barcodes"
      maxWidthClass="max-w-lg"
      zIndexClass="z-[85]"
    >
      <div className="space-y-3 text-xs">
        <div className="relative overflow-hidden rounded-lg border border-[var(--gvpl-border)] bg-slate-950 aspect-video flex items-center justify-center">
          <video ref={videoRef} playsInline muted className="w-full h-full object-cover" />
          <canvas ref={canvasRef} className="hidden" />
          {cameraActive && (
            <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
              <div className="w-44 h-44 rounded-xl border-2 border-emerald-400/90 shadow-[0_0_0_9999px_rgba(15,23,42,0.45)]" />
            </div>
          )}
          {!cameraActive && (
            <div className="absolute inset-0 flex flex-col items-center justify-center p-4 text-center text-slate-300 gap-2">
              <Camera className="w-7 h-7 text-sky-400" />
              <div className="font-semibold">
                {cameraError || 'Starting live camera preview...'}
              </div>
            </div>
          )}
        </div>

        <div className="flex flex-wrap items-center justify-between gap-2">
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] font-semibold hover:border-[var(--gvpl-accent)]"
          >
            <Upload className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
            Decode QR from Image File
          </button>
          <input
            ref={fileInputRef}
            type="file"
            accept="image/*"
            onChange={(e) => void handleImageFile(e)}
            className="hidden"
          />
          <span className="text-[11px] text-[var(--gvpl-text-meta)]">
            Supports ISO 18004 QR &amp; Code 128B labels
          </span>
        </div>

        <div className="pt-2 border-t border-[var(--gvpl-border)] space-y-2">
          <label className="block font-semibold text-[var(--gvpl-text)]">
            Or Paste / Scan with USB Barcode Gun:
          </label>
          <div className="flex gap-2">
            <div className="relative flex-1">
              <QrCode className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--gvpl-accent)]" />
              <input
                type="text"
                value={manualText}
                onChange={(e) => setManualText(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && manualText.trim()) {
                    e.preventDefault();
                    onDecoded(manualText.trim());
                    onClose();
                  }
                }}
                placeholder="GVPL-GRN|GI/26-27/1|... or PRC/26-27/001"
                className="w-full pl-8 pr-2.5 py-1.5 font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
              />
            </div>
            <button
              type="button"
              disabled={!manualText.trim()}
              onClick={() => {
                if (manualText.trim()) {
                  onDecoded(manualText.trim());
                  onClose();
                }
              }}
              className="px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold disabled:opacity-50"
            >
              Apply
            </button>
          </div>
        </div>
      </div>
    </Modal>
  );
};
