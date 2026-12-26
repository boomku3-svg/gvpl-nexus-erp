import type { WorkspaceMember } from '../types/erp';

export interface BomLineItem {
  itemName: string;
  qty: string;
}

export function parseBomLines(raw: string | undefined | null): BomLineItem[] {
  if (!raw || !raw.trim()) return [];
  const trimmed = raw.trim();
  if (trimmed.startsWith('[')) {
    try {
      const parsed = JSON.parse(trimmed) as Array<{ itemName?: string; qty?: string | number }>;
      if (Array.isArray(parsed)) {
        return parsed
          .map((row) => ({
            itemName: String(row.itemName || '').trim(),
            qty: String(row.qty ?? '1').trim() || '1',
          }))
          .filter((r) => r.itemName.length > 0);
      }
    } catch {
      // fall through to line parser
    }
  }
  return trimmed
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => Boolean(line) && !line.startsWith('@ENG_META::') && !line.startsWith('@POL::'))
    .map((line) => {
      if (line.includes('::')) {
        const [itemName, qty] = line.split('::').map((s) => s.trim());
        return { itemName, qty: qty || '1' };
      }
      if (line.includes('|')) {
        const [itemName, qty] = line.split('|').map((s) => s.trim());
        return { itemName, qty: qty || '1' };
      }
      return { itemName: line, qty: '1' };
    })
    .filter((r) => r.itemName.length > 0);
}

export function serializeBomLines(lines: BomLineItem[]): string {
  return lines
    .filter((l) => l.itemName.trim().length > 0)
    .map((l) => `${l.itemName.replace(/::/g, ' ').trim()} :: ${(l.qty || '1').trim()}`)
    .join('\n');
}

export function parseGroupNames(raw: string | undefined | null): string[] {
  if (!raw || !raw.trim()) return [];
  const seen = new Set<string>();
  const result: string[] = [];
  raw
    .split(/[\r\n|;]+/)
    .map((part) => part.trim())
    .filter(Boolean)
    .forEach((part) => {
      const key = part.toLowerCase();
      if (!seen.has(key)) {
        seen.add(key);
        result.push(part);
      }
    });
  return result;
}

export function serializeGroupNames(groups: string[]): string {
  const seen = new Set<string>();
  const clean: string[] = [];
  groups
    .map((g) => g.replace(/\|/g, '/').trim())
    .filter(Boolean)
    .forEach((g) => {
      const key = g.toLowerCase();
      if (!seen.has(key)) {
        seen.add(key);
        clean.push(g);
      }
    });
  return clean.join(' | ').slice(0, 950);
}

export function formatAuditStamp(
  createdByUid: string | undefined,
  millis: number | undefined,
  members: WorkspaceMember[]
): string {
  const actor =
    members.find((m) => m.uid === createdByUid || m.id === createdByUid)?.displayName ||
    (createdByUid ? 'GVPL' : '-');
  if (!millis) return actor;
  const d = new Date(millis);
  const pad = (n: number) => String(n).padStart(2, '0');
  const stamp = `${pad(d.getDate())}-${pad(d.getMonth() + 1)}-${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
  return `${actor}\n${stamp}`;
}

export function compressImageToThumbnail(
  file: File,
  maxDim = 240,
  maxChars = 68000
): Promise<{ dataUrl: string; approxKb: number }> {
  return new Promise((resolve, reject) => {
    if (!file.type.startsWith('image/')) {
      reject(new Error('Please select a valid image file (PNG, JPG, or WebP).'));
      return;
    }
    const reader = new FileReader();
    reader.onerror = () => reject(new Error('Could not read the selected image file.'));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error('Selected file could not be decoded as an image.'));
      img.onload = () => {
        const scale = Math.min(1, maxDim / Math.max(img.width || 1, img.height || 1));
        const w = Math.max(1, Math.round(img.width * scale));
        const h = Math.max(1, Math.round(img.height * scale));
        const canvas = document.createElement('canvas');
        canvas.width = w;
        canvas.height = h;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          reject(new Error('Canvas compression unavailable in this browser.'));
          return;
        }
        ctx.fillStyle = '#FFFFFF';
        ctx.fillRect(0, 0, w, h);
        ctx.drawImage(img, 0, 0, w, h);

        let quality = 0.78;
        const encode = (q: number) => {
          const webp = canvas.toDataURL('image/webp', q);
          return webp.startsWith('data:image/webp') ? webp : canvas.toDataURL('image/jpeg', q);
        };
        let dataUrl = encode(quality);
        while (dataUrl.length > maxChars && quality > 0.25) {
          quality -= 0.12;
          dataUrl = encode(quality);
        }
        if (dataUrl.length > maxChars) {
          reject(new Error('Image thumbnail is still too large after compression. Try a simpler image.'));
          return;
        }
        const approxKb = Math.max(1, Math.round((dataUrl.length * 3) / 4 / 1024));
        resolve({ dataUrl, approxKb });
      };
      img.src = String(reader.result || '');
    };
    reader.readAsDataURL(file);
  });
}
