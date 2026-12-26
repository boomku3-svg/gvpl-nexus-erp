/**
 * Strictly validates image data URLs and HTTPS/relative asset URIs before interpolating
 * into printable HTML or popup documents, blocking script/SVG/XSS payloads.
 */
const SAFE_DATA_IMAGE_RE = /^data:image\/(?:png|jpeg|jpg|webp|gif);base64,[A-Za-z0-9+/=\r\n]+$/i;

export function sanitizeImageDataUrl(raw?: string | null): string {
  const clean = (raw || '').trim();
  if (!clean) return '';
  if (/[<>"'`]/.test(clean) || /javascript:/i.test(clean) || /data:image\/svg/i.test(clean)) {
    return '';
  }
  if (SAFE_DATA_IMAGE_RE.test(clean)) {
    return clean.replace(/[\r\n]/g, '');
  }
  if (/^https:\/\/[A-Za-z0-9._~:/?#[\]@!$&()*+,;=%-]+$/i.test(clean)) {
    return clean;
  }
  if (/^(\.\/|\/|assets\/)[A-Za-z0-9._/-]+$/i.test(clean)) {
    return clean;
  }
  return '';
}
