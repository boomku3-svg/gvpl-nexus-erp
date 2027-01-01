import assert from 'node:assert/strict';
import test from 'node:test';
import {
  CANONICAL_ERP_TREE_FOLDERS,
  buildStorageFilePath,
  sanitizeRootFolder,
} from '../src/lib/storagePathBuilder.ts';
import {
  CONFIG_ENC_FORMAT,
  DEFAULT_LAN_ALLOWLIST_HOSTS,
  SECRET_MASK,
  buildNormalizedBaseUrl,
  buildS3ObjectUrlWeb,
  buildSelfHostedGatewayStarterKit,
  buildUniversalAttachmentString,
  classifyStorageErrorWeb,
  computeCollectionManifestSha256Web,
  createDefaultAdminStorageSecrets,
  createDefaultPublicStorageConfig,
  decryptStorageConfigBundleWeb,
  encryptStorageConfigBundleWeb,
  isPrivateLanHost,
  isVirtualHostedS3Url,
  mergePreservingMaskedSecretsWeb,
  normalizeAllowlistHost,
  normalizePublicStorageConfig,
  parseCustomHeadersJson,
  parseUniversalAttachment,
  parseWebDavQuotaXml,
  signS3RequestWeb,
  validateStorageEndpoint,
} from '../src/lib/universalStorageEngine.ts';

test('default LAN allowlist includes 127.0.0.1 and localhost', () => {
  assert.deepEqual(DEFAULT_LAN_ALLOWLIST_HOSTS, ['127.0.0.1', 'localhost']);
  assert.deepEqual(createDefaultPublicStorageConfig().lanAllowlistHosts, ['127.0.0.1', 'localhost']);
  assert.deepEqual(normalizePublicStorageConfig({}).lanAllowlistHosts, ['127.0.0.1', 'localhost']);

  const loopbackAllowed = validateStorageEndpoint(
    { hostUrl: 'http://127.0.0.1', port: '8787', useTls: false, allowLanHttp: true },
    true,
    createDefaultPublicStorageConfig().lanAllowlistHosts
  );
  assert.equal(loopbackAllowed.valid, true);
  assert.equal(loopbackAllowed.normalizedBaseUrl, 'http://127.0.0.1:8787');
});

test('CANONICAL_ERP_TREE_FOLDERS defines all 14 canonical GVPL_ERP paths', () => {
  assert.equal(CANONICAL_ERP_TREE_FOLDERS.length, 14);
  const paths = new Set(CANONICAL_ERP_TREE_FOLDERS.map((f) => f.relativePath));
  assert.ok(paths.has('Store/Main_Storage/Inward'));
  assert.ok(paths.has('Store/Main_Storage/Outward'));
  assert.ok(paths.has('Store/Main_Storage/Rejection'));
  assert.ok(paths.has('Store/Main_Storage/Total_Stock'));
  assert.ok(paths.has('Store/Job_Work'));
  assert.ok(paths.has('Quality_Control/MTC_EN_10204_3_1'));
  assert.ok(paths.has('Quality_Control/IBR_Form_III_G'));
  assert.ok(paths.has('Quality_Control/NDT_Reports'));
  assert.ok(paths.has('Production/Casting'));
  assert.ok(paths.has('Production/Forging'));
  assert.ok(paths.has('Production/Machining'));
  assert.ok(paths.has('Production/Testing'));
  assert.ok(paths.has('Dispatch/Invoices_and_POs'));
  assert.ok(paths.has('System_Backups/Database_JSON_Snapshots'));

  assert.equal(sanitizeRootFolder(' /// '), 'GVPL_ERP');
  assert.equal(
    buildStorageFilePath({
      rootFolder: 'GVPL_ERP',
      categoryPrefix: 'MTC',
      refNo: 'HEAT-402',
      originalFileName: 'mill cert final.pdf',
    }),
    'GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_HEAT-402_mill_cert_final.pdf'
  );
  assert.equal(
    buildStorageFilePath({
      rootFolder: 'GVPL_ERP',
      categoryPrefix: 'IBR',
      refNo: 'FORM-3G-11',
      originalFileName: 'certificate.pdf',
    }),
    'GVPL_ERP/Quality_Control/IBR_Form_III_G/IBR_FORM-3G-11_certificate.pdf'
  );
});

test('validateStorageEndpoint enforces HTTPS on public hosts, IPv6 brackets, quotes, and LAN HTTP allowlist', () => {
  assert.equal(isPrivateLanHost('192.168.1.50'), true);
  assert.equal(isPrivateLanHost('10.0.0.12'), true);
  assert.equal(isPrivateLanHost('172.16.4.8'), true);
  assert.equal(isPrivateLanHost('100.80.12.5'), true);
  assert.equal(isPrivateLanHost('raspberrypi.local'), true);
  assert.equal(isPrivateLanHost('gvpl-pi.tail123.ts.net'), true);
  assert.equal(isPrivateLanHost('[::1]'), true);
  assert.equal(isPrivateLanHost('storage.gvpl.in'), false);
  assert.equal(isPrivateLanHost('8.8.8.8'), false);

  const pubHttp = validateStorageEndpoint(
    { hostUrl: 'http://storage.gvpl.in', port: '8787', useTls: false, allowLanHttp: true },
    true
  );
  assert.equal(pubHttp.valid, false);
  assert.match(pubHttp.reason, /HTTPS/i);

  const lanBlocked = validateStorageEndpoint(
    { hostUrl: 'http://192.168.1.50', port: '8787', useTls: false, allowLanHttp: false },
    false
  );
  assert.equal(lanBlocked.valid, false);

  const lanAllowed = validateStorageEndpoint(
    { hostUrl: 'http://192.168.1.50', port: '8787', useTls: false, allowLanHttp: false },
    true,
    ['192.168.1.50', 'raspberrypi.local']
  );
  assert.equal(lanAllowed.valid, true);
  assert.equal(lanAllowed.isLanHost, true);
  assert.equal(lanAllowed.normalizedBaseUrl, 'http://192.168.1.50:8787');

  const lanDeniedAllowlist = validateStorageEndpoint(
    { hostUrl: 'http://192.168.1.50', port: '8787', useTls: false, allowLanHttp: false },
    true,
    ['192.168.1.99']
  );
  assert.equal(lanDeniedAllowlist.valid, false);
  assert.match(lanDeniedAllowlist.reason, /Allowlist/i);

  assert.equal(normalizeAllowlistHost('http://[::1]:8787/api'), '::1');
  assert.equal(buildNormalizedBaseUrl(' "192.168.1.60" ', '8787', true, true), 'http://192.168.1.60:8787');
  const ipv6Loopback = validateStorageEndpoint(
    { hostUrl: 'http://[::1]', port: '8787', useTls: false, allowLanHttp: true },
    true,
    ['[::1]']
  );
  assert.equal(ipv6Loopback.valid, true);
  assert.equal(ipv6Loopback.normalizedBaseUrl, 'http://[::1]:8787');

  const rawSftp = validateStorageEndpoint(
    { protocol: 'SFTP_FTP_GATEWAY', hostUrl: 'sftp://192.168.1.50', port: '22', useTls: false, allowLanHttp: true },
    true
  );
  assert.equal(rawSftp.valid, false);
  assert.match(rawSftp.reason, /8787/);

  const port22 = validateStorageEndpoint(
    { protocol: 'SFTP_FTP_GATEWAY', hostUrl: 'http://192.168.1.50', port: '22', useTls: false, allowLanHttp: true },
    true
  );
  assert.equal(port22.valid, false);
  assert.match(port22.reason, /raw SFTP\/FTP/i);
});

test('signS3RequestWeb generates deterministic AWS SigV4 authorization headers and virtual-hosted URLs', async () => {
  const fixedDate = new Date(1766448000000);
  const payload = new TextEncoder().encode('{"ok":true}');
  const sig1 = await signS3RequestWeb({
    method: 'PUT',
    endpointBaseUrl: 'https://minio.gvpl.in:9000',
    bucket: 'gvpl-erp',
    objectKey: 'GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/test.pdf',
    region: 'us-east-1',
    accessKeyId: 'AKIAEXAMPLE',
    secretAccessKey: 'SECRETKEYEXAMPLE',
    payloadBytes: payload,
    timestampUtc: fixedDate,
  });
  const sig2 = await signS3RequestWeb({
    method: 'PUT',
    endpointBaseUrl: 'https://minio.gvpl.in:9000',
    bucket: 'gvpl-erp',
    objectKey: 'GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/test.pdf',
    region: 'us-east-1',
    accessKeyId: 'AKIAEXAMPLE',
    secretAccessKey: 'SECRETKEYEXAMPLE',
    payloadBytes: payload,
    timestampUtc: fixedDate,
  });
  assert.deepEqual(sig1, sig2);
  assert.ok(sig1.authorization.startsWith('AWS4-HMAC-SHA256 Credential=AKIAEXAMPLE/'));
  assert.equal(sig1.host, 'minio.gvpl.in:9000');
  assert.equal(sig1.contentSha256.length, 64);

  assert.equal(isVirtualHostedS3Url('https://minio.gvpl.in:9000', 'gvpl-erp'), false);
  assert.equal(
    buildS3ObjectUrlWeb({
      endpointBaseUrl: 'https://minio.gvpl.in:9000',
      bucket: 'gvpl-erp',
      objectKey: 'GVPL_ERP/test.pdf',
    }),
    'https://minio.gvpl.in:9000/gvpl-erp/GVPL_ERP/test.pdf'
  );

  assert.equal(isVirtualHostedS3Url('https://gvpl-erp.s3.ap-south-1.amazonaws.com', 'gvpl-erp'), true);
  assert.equal(
    buildS3ObjectUrlWeb({
      endpointBaseUrl: 'https://gvpl-erp.s3.ap-south-1.amazonaws.com',
      bucket: 'gvpl-erp',
      objectKey: 'GVPL_ERP/test.pdf',
      queryString: 'list-type=2',
    }),
    'https://gvpl-erp.s3.ap-south-1.amazonaws.com/GVPL_ERP/test.pdf?list-type=2'
  );
});

test('parseWebDavQuotaXml, parseCustomHeadersJson, Starter Kit CORS order, and attachment round-trip work', () => {
  const quota = parseWebDavQuotaXml(
    '<d:multistatus><d:quota-available-bytes>987654321000</d:quota-available-bytes><d:quota-used-bytes>123456</d:quota-used-bytes></d:multistatus>'
  );
  assert.equal(quota.availableBytes, 987654321000);
  assert.equal(quota.usedBytes, 123456);

  const headers = parseCustomHeadersJson('{"X-GVPL-Node":"pi5\\n","X-Plant":"U1"}');
  assert.equal(headers['X-GVPL-Node'], 'pi5');
  assert.equal(headers['X-Plant'], 'U1');

  const packed = buildUniversalAttachmentString({
    providerType: 'PRIVATE_SERVER',
    providerLabel: 'Raspberry Pi 5 NVMe',
    fileId: 'doc_001',
    name: 'MTC_HEAT42.pdf',
    sizeBytes: 245760,
    mimeType: 'application/pdf',
    viewUrl: 'https://pi5.gvpl.in/api/files/download?path=GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_HEAT42.pdf',
    treePath: 'GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_HEAT42.pdf',
  });
  assert.ok(packed.startsWith('gvpl-storage://private_server/'));
  const parsed = parseUniversalAttachment(packed);
  assert.ok(parsed);
  assert.equal(parsed?.providerType, 'PRIVATE_SERVER');
  assert.equal(parsed?.name, 'MTC_HEAT42.pdf');
  assert.equal(parsed?.sizeBytes, 245760);
  assert.equal(parsed?.treePath, 'GVPL_ERP/Quality_Control/MTC_EN_10204_3_1/MTC_HEAT42.pdf');

  const kit = buildSelfHostedGatewayStarterKit('GVPL_PLANT_1');
  assert.ok(kit.includes('GVPL_PLANT_1'));
  assert.ok(kit.includes('/api/health'));
  assert.ok(kit.includes('sha256'));
  assert.ok(kit.includes('sizeBytes'));
  assert.ok(kit.includes('X-Storage-Free-Bytes'));
  const corsIdx = kit.indexOf("app.options('*', cors(corsOptions));");
  const authIdx = kit.indexOf('return res.status(401)');
  assert.ok(corsIdx > 0 && authIdx > corsIdx);
});

test('mergePreservingMaskedSecretsWeb and classifyStorageErrorWeb cover all diagnostic categories', () => {
  const existing = createDefaultAdminStorageSecrets();
  existing.privateDatabaseSecrets = {
    passwordOrToken: 'real_token',
    secretAccessKey: 'real_s3',
    customHeadersJson: '{"X-Plant":"P1"}',
  };

  const incoming = createDefaultAdminStorageSecrets();
  incoming.privateDatabaseSecrets = {
    passwordOrToken: SECRET_MASK,
    secretAccessKey: '',
    customHeadersJson: '{}',
  };

  const mergedStrict = mergePreservingMaskedSecretsWeb(incoming, existing, false);
  assert.equal(mergedStrict.privateDatabaseSecrets.passwordOrToken, 'real_token');
  assert.equal(mergedStrict.privateDatabaseSecrets.secretAccessKey, '');

  const mergedPreload = mergePreservingMaskedSecretsWeb(incoming, existing, true);
  assert.equal(mergedPreload.privateDatabaseSecrets.passwordOrToken, 'real_token');
  assert.equal(mergedPreload.privateDatabaseSecrets.secretAccessKey, 'real_s3');
  assert.equal(mergedPreload.privateDatabaseSecrets.customHeadersJson, '{"X-Plant":"P1"}');

  assert.equal(
    classifyStorageErrorWeb('Save', 'PERMISSION_DENIED: Missing or insufficient permissions.').category,
    'FIRESTORE_PERMISSION'
  );
  assert.equal(
    classifyStorageErrorWeb('Probe', 'CORS preflight blocked Access-Control-Allow-Origin').category,
    'CORS_BLOCKED'
  );
  assert.equal(classifyStorageErrorWeb('Probe', 'Request timed out (aborted)').category, 'TIMEOUT');
  assert.equal(classifyStorageErrorWeb('Probe', 'HTTP 401 Unauthorized').category, 'AUTH_REJECTED');
  assert.equal(classifyStorageErrorWeb('Probe', 'Host is not in LAN HTTP Allowlist').category, 'LAN_POLICY_BLOCKED');
  assert.equal(classifyStorageErrorWeb('Probe', 'SSL certificate handshake failed').category, 'SSL_CERTIFICATE');
  assert.equal(classifyStorageErrorWeb('Save', 'Enter a valid server host or URL').category, 'VALIDATION');
  assert.equal(classifyStorageErrorWeb('Probe', 'Failed to fetch (unreachable)').category, 'NETWORK_UNREACHABLE');
});

test('encryptStorageConfigBundleWeb and decryptStorageConfigBundleWeb round-trip and reject wrong passwords or tampering', async () => {
  const cfg = createDefaultPublicStorageConfig();
  cfg.activeDatabaseProvider = 'PRIVATE_SERVER';
  cfg.activeFileProvider = 'PRIVATE_SERVER';
  cfg.allowLanHttp = true;
  cfg.lanAllowlistHosts = ['192.168.1.50', 'raspberrypi.local'];
  cfg.privateDatabaseProfile.hostUrl = 'http://raspberrypi.local';
  cfg.privateDatabaseProfile.port = '8787';
  cfg.privateDatabaseProfile.useTls = false;
  cfg.privateDatabaseProfile.allowLanHttp = true;

  const secrets = createDefaultAdminStorageSecrets();
  secrets.privateDatabaseSecrets.passwordOrToken = 'gvpl_desktop_secret_token_88';
  secrets.privateDatabaseSecrets.secretAccessKey = 's3_secret_456';

  await assert.rejects(
    () =>
      encryptStorageConfigBundleWeb({
        config: cfg,
        secrets,
        passphrase: '12345',
        exportedBy: 'Admin',
      }),
    /at least 6/i
  );

  const encrypted = await encryptStorageConfigBundleWeb({
    config: cfg,
    secrets,
    passphrase: 'Gvpl@Vault#2026',
    exportedBy: 'Harshil Desktop Admin',
  });
  assert.ok(encrypted.includes(CONFIG_ENC_FORMAT));
  assert.equal(encrypted.includes('gvpl_desktop_secret_token_88'), false);

  const decrypted = await decryptStorageConfigBundleWeb(encrypted, 'Gvpl@Vault#2026');
  assert.equal(decrypted.config.activeDatabaseProvider, 'PRIVATE_SERVER');
  assert.equal(decrypted.config.activeFileProvider, 'PRIVATE_SERVER');
  assert.equal(decrypted.config.privateDatabaseProfile.hostUrl, 'http://raspberrypi.local');
  assert.equal(decrypted.secrets.privateDatabaseSecrets.passwordOrToken, 'gvpl_desktop_secret_token_88');
  assert.equal(decrypted.secrets.privateDatabaseSecrets.secretAccessKey, 's3_secret_456');
  assert.equal(decrypted.exportedBy, 'Harshil Desktop Admin');

  await assert.rejects(
    () => decryptStorageConfigBundleWeb(encrypted, 'WrongPassword!'),
    /Incorrect passphrase/i
  );

  const parsedEnv = JSON.parse(encrypted) as { ciphertextB64: string };
  const firstChar = parsedEnv.ciphertextB64[0] === 'A' ? 'B' : 'A';
  parsedEnv.ciphertextB64 = firstChar + parsedEnv.ciphertextB64.slice(1);
  await assert.rejects(
    () => decryptStorageConfigBundleWeb(JSON.stringify(parsedEnv), 'Gvpl@Vault#2026'),
    /Incorrect passphrase|corrupted/i
  );
});

test('computeCollectionManifestSha256Web produces deterministic order-independent SHA-256 digests', async () => {
  const c1 = {
    collection: 'items',
    label: 'Items',
    docCount: 12,
    byteSize: 4096,
    sourceSha256: 'aaa',
    targetSha256: 'aaa',
    verified: true,
  };
  const c2 = {
    collection: 'vendors',
    label: 'Vendors',
    docCount: 8,
    byteSize: 2048,
    sourceSha256: 'bbb',
    targetSha256: 'bbb',
    verified: true,
  };
  const d1 = await computeCollectionManifestSha256Web([c1, c2]);
  const d2 = await computeCollectionManifestSha256Web([c2, c1]);
  assert.equal(d1.length, 64);
  assert.equal(d1, d2);

  const d3 = await computeCollectionManifestSha256Web([c1, { ...c2, docCount: 9 }]);
  assert.notEqual(d1, d3);
});
