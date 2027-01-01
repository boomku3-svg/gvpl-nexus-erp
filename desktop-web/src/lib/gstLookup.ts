import { verifyIndianGstin } from '../data/gvplCatalogs';
import { resilientFetch } from './resilientFetch';
import { loadWebVaultSecret, saveWebVaultSecret } from './webSecretVault';
import { validateOutboundUrl } from './enterpriseSecurityGuards';
import { sharedWebRateLimiter } from './rateLimiter';

const GST_API_KEY_STORAGE = 'gvpl_gst_lookup_api_key';
const GST_API_KEY_SEALED_SLOT = 'gvpl_web_sec::gst_lookup_key';

export interface GstOnlineLookupResult {
  valid: boolean;
  onlineMatched: boolean;
  normalizedGstin: string;
  legalName: string;
  tradeName: string;
  address: string;
  city: string;
  district: string;
  state: string;
  stateCode: string;
  pincode: string;
  pan: string;
  gstStatus: string;
  entityType: string;
  taxRegime: string;
  sourceLabel: string;
  message: string;
}

export function getSavedGstApiKey(): string {
  try {
    if (typeof localStorage === 'undefined') return '';
    const sealed = loadWebVaultSecret(GST_API_KEY_SEALED_SLOT, localStorage).trim();
    if (sealed) return sealed;
    const legacyPlain = (localStorage.getItem(GST_API_KEY_STORAGE) || '').trim();
    if (legacyPlain) {
      saveWebVaultSecret(GST_API_KEY_SEALED_SLOT, legacyPlain, localStorage);
      localStorage.removeItem(GST_API_KEY_STORAGE);
    }
    return legacyPlain;
  } catch {
    return '';
  }
}

export function saveGstApiKey(key: string): void {
  try {
    if (typeof localStorage === 'undefined') return;
    const clean = key.trim();
    saveWebVaultSecret(GST_API_KEY_SEALED_SLOT, clean, localStorage);
    localStorage.removeItem(GST_API_KEY_STORAGE);
  } catch {
    // ignore storage quota errors
  }
}

function decodePanEntityType(pan: string): string {
  if (!pan || pan.length < 4) return '';
  switch (pan[3].toUpperCase()) {
    case 'C':
      return 'Company (Pvt Ltd / Ltd)';
    case 'P':
      return 'Proprietorship / Individual';
    case 'F':
      return 'Partnership / LLP';
    case 'H':
      return 'HUF';
    case 'T':
      return 'Trust';
    case 'A':
      return 'AOP';
    case 'B':
      return 'BOI';
    case 'G':
      return 'Government';
    default:
      return 'Registered Taxpayer';
  }
}

function parseGstApiPayload(
  json: Record<string, unknown>,
  local: ReturnType<typeof verifyIndianGstin>,
  stateCode: string,
  entityType: string,
  taxRegime: string,
  sourceLabel: string
): GstOnlineLookupResult | null {
  const gstin = local.normalizedGstin;
  const dataObj = ((json.data as Record<string, unknown> | undefined) || json) as Record<string, unknown>;
  const lgnm = String(dataObj.lgnm || '').trim();
  const tradeNam = String(dataObj.tradeNam || '').trim();
  const bestName = tradeNam || lgnm;
  if (!bestName) return null;

  const sts = String(dataObj.sts || 'Active').trim();
  const pradr = (dataObj.pradr as Record<string, unknown> | undefined) || {};
  const addrObj = (pradr.addr as Record<string, unknown> | undefined) || {};
  const formattedAdr = String(pradr.adr || '').trim();

  const parts = [
    String(addrObj.bno || '').trim(),
    String(addrObj.flno || '').trim(),
    String(addrObj.bnm || '').trim(),
    String(addrObj.st || '').trim(),
    String(addrObj.loc || '').trim(),
    String(addrObj.dst || '').trim(),
    String(addrObj.stcd || '').trim(),
    String(addrObj.pncd || '').trim(),
  ].filter(Boolean);
  const address = formattedAdr || Array.from(new Set(parts)).join(', ');
  const district = String(addrObj.dst || '').trim();
  const city = district || String(addrObj.loc || '').trim();
  const state = String(addrObj.stcd || '').trim() || local.stateName;
  const pincode = String(addrObj.pncd || '').trim();

  return {
    valid: true,
    onlineMatched: true,
    normalizedGstin: gstin,
    legalName: lgnm,
    tradeName: tradeNam,
    address,
    city,
    district,
    state,
    stateCode,
    pincode,
    pan: local.extractedPan,
    gstStatus: sts,
    entityType,
    taxRegime,
    sourceLabel,
    message: `${sourceLabel} matched: ${bestName} | Status: ${sts} | ${state} (${stateCode}) | ${taxRegime}`,
  };
}

export async function lookupGstinOnline(
  rawGstin: string,
  companyStateCode = '24',
  customApiKey?: string
): Promise<GstOnlineLookupResult> {
  const local = verifyIndianGstin(rawGstin);
  if (!local.valid) {
    return {
      valid: false,
      onlineMatched: false,
      normalizedGstin: local.normalizedGstin,
      legalName: '',
      tradeName: '',
      address: '',
      city: '',
      district: '',
      state: '',
      stateCode: '',
      pincode: '',
      pan: '',
      gstStatus: '',
      entityType: '',
      taxRegime: '',
      sourceLabel: 'Validation',
      message: local.message,
    };
  }

  const gstin = local.normalizedGstin;
  const stateCode = gstin.slice(0, 2);
  const entityType = decodePanEntityType(local.extractedPan);
  const taxRegime = stateCode === companyStateCode ? 'Intra-State (CGST + SGST)' : 'Inter-State (IGST)';
  const apiKey = (customApiKey ?? getSavedGstApiKey()).trim();

  // Desktop / Electron IPC proxy (CORS-free, rate-limited, host-allowlisted)
  if (typeof window !== 'undefined' && typeof window.gvplDesktop?.lookupGstin === 'function') {
    try {
      const ipcRes = await window.gvplDesktop.lookupGstin({ gstin, apiKey });
      if (ipcRes?.ok && ipcRes.data) {
        const parsed = parseGstApiPayload(
          ipcRes.data,
          local,
          stateCode,
          entityType,
          taxRegime,
          ipcRes.source || 'Desktop GST Proxy'
        );
        if (parsed) return parsed;
      }
    } catch {
      // Fall back cleanly to configured web proxy / direct endpoints
    }
  }

  const endpoints: Array<{ source: string; url: string }> = [];
  const configuredProxyBase = (() => {
    try {
      const meta = import.meta as unknown as { env?: Record<string, string | undefined> };
      return String(meta?.env?.VITE_GST_LOOKUP_PROXY_URL || '').trim().replace(/\/+$/, '');
    } catch {
      return '';
    }
  })();
  if (configuredProxyBase) {
    endpoints.push({
      source: 'Configured GST Proxy',
      url: `${configuredProxyBase}?gstin=${encodeURIComponent(gstin)}`,
    });
  }
  if (apiKey) {
    endpoints.push({
      source: 'Custom GST API',
      url: `https://sheet.gstincheck.co.in/check/${encodeURIComponent(apiKey)}/${encodeURIComponent(gstin)}`,
    });
  }
  endpoints.push({
    source: 'Public GST Lookup',
    url: `https://commonapi.mastersindia.co/commonapis/searchgstin?gstin=${encodeURIComponent(gstin)}`,
  });

  const rateAllowed = sharedWebRateLimiter.tryAcquire('gst_online_lookup', {
    minIntervalMs: 600,
    maxPerWindow: 12,
    windowMs: 60_000,
  });

  if (rateAllowed) {
    for (const ep of endpoints) {
      const urlCheck = validateOutboundUrl(ep.url, {
        allowLanBridge: false,
        requireTrustedHost: true,
        extraAllowedHosts: ['commonapi.mastersindia.co'],
      });
      if (!urlCheck.allowed) continue;
      try {
        const res = await resilientFetch(
          urlCheck.normalizedUrl,
          { headers: { Accept: 'application/json' } },
          { timeoutMs: 6500, maxRetries: 1, circuitKey: `gst_lookup_${ep.source}`, failureThreshold: 3, cooldownMs: 30_000 }
        );
      if (!res.ok) continue;
      const json = (await res.json()) as Record<string, unknown>;
      const parsed = parseGstApiPayload(json, local, stateCode, entityType, taxRegime, ep.source);
      if (parsed) return parsed;
      } catch {
        // Try next endpoint or fall back to instant decoder
      }
    }
  }

  return {
    valid: true,
    onlineMatched: false,
    normalizedGstin: gstin,
    legalName: '',
    tradeName: '',
    address: '',
    city: '',
    district: '',
    state: local.stateName,
    stateCode,
    pincode: '',
    pan: local.extractedPan,
    gstStatus: 'Format Verified',
    entityType,
    taxRegime,
    sourceLabel: 'Instant GSTIN Decoder',
    message: `GSTIN verified (${gstin}) | ${stateCode} - ${local.stateName} | PAN ${local.extractedPan} | ${taxRegime}. Live GST portal CORS/rate-limited — State & PAN auto-filled; enter Company Name/Address or add a GST API Key.`,
  };
}
