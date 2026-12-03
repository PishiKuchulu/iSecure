/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import test from 'node:test';
import assert from 'node:assert/strict';

import {
  generateSalt,
  bytesToBase64,
  base64ToBytes,
  deriveAesKey,
  encryptVaultPayload,
  decryptVaultEnvelope,
  isValidEncryptedEnvelope,
  VaultPayload,
} from '../crypto';
import {
  getSecureRandomInt,
  generateSecureId,
  calculateEntropy,
  getPasswordStrength,
  auditVault,
  getSafeExternalUrl,
  purgeExpiredTrashEntries,
} from '../utils';
import { localesMap } from '../locales';
import { VaultEntry } from '../types';
import { copyTextWithAutoClear } from '../services/clipboard';

function makeEntry(overrides: Partial<VaultEntry> = {}): VaultEntry {
  const now = new Date().toISOString();
  return {
    id: generateSecureId('test'),
    title: 'Test Service',
    username: 'user@example.com',
    password: 'Strong!Password#2025$XYZ',
    tags: [],
    category: 'Work',
    isFavorite: false,
    isTrash: false,
    createdDate: now,
    modifiedDate: now,
    entryType: 'website',
    history: [],
    ...overrides,
  };
}

test('crypto: AES-256-GCM + PBKDF2 encrypt/decrypt round-trip succeeds and rejects wrong password or tampering', async () => {
  const saltBytes = generateSalt(16);
  const saltB64 = bytesToBase64(saltBytes);
  const iterations = 10_000; // fast test cost; production uses 600_000
  const masterPassword = 'Correct-Horse-Battery-Staple!99';

  const key = await deriveAesKey(masterPassword, saltBytes, iterations);
  const payload: VaultPayload = {
    entries: [makeEntry({ title: 'GitHub', password: 'SuperSecret!Value#123' })],
    customCategories: ['DevOps'],
    lastBackupTime: '2026-01-01T00:00:00.000Z',
  };

  const envelope = await encryptVaultPayload(payload, key, saltB64, iterations);
  assert.equal(isValidEncryptedEnvelope(envelope), true);
  assert.equal(envelope.version, 2);
  assert.equal(envelope.kdf, 'PBKDF2-SHA256');

  const decrypted = await decryptVaultEnvelope(envelope, masterPassword);
  assert.equal(decrypted.payload.entries.length, 1);
  assert.equal(decrypted.payload.entries[0].title, 'GitHub');
  assert.equal(decrypted.payload.entries[0].password, 'SuperSecret!Value#123');
  assert.deepEqual(decrypted.payload.customCategories, ['DevOps']);

  // Wrong password must reject
  await assert.rejects(decryptVaultEnvelope(envelope, 'Wrong-Password!123'));

  // Tampered ciphertext must reject due to GCM tag failure
  const rawCipher = base64ToBytes(envelope.ciphertext);
  rawCipher[0] ^= 0xff;
  const tamperedEnvelope = {
    ...envelope,
    ciphertext: bytesToBase64(rawCipher),
  };
  await assert.rejects(decryptVaultEnvelope(tamperedEnvelope, masterPassword));

  // Invalid envelope validation
  assert.equal(isValidEncryptedEnvelope(null), false);
  assert.equal(isValidEncryptedEnvelope({ version: 1 }), false);
});

test('utils: CSPRNG bounds and secure ID uniqueness', () => {
  for (let i = 0; i < 200; i++) {
    const val = getSecureRandomInt(37);
    assert.ok(val >= 0 && val < 37 && Number.isInteger(val));
  }
  assert.throws(() => getSecureRandomInt(0), RangeError);
  assert.throws(() => getSecureRandomInt(-5), RangeError);

  const ids = new Set<string>();
  for (let i = 0; i < 50; i++) {
    ids.add(generateSecureId('item'));
  }
  assert.equal(ids.size, 50);
});

test('utils: calculateEntropy handles Unicode codepoints and penalizes repetition', () => {
  const repeated = calculateEntropy('aaaaaaaaaaaa');
  const varied = calculateEntropy('aB3$kL9!pQ2@');
  assert.ok(varied > repeated * 1.5);

  // Astral emoji codepoints should count as 4 codepoints, not 8 UTF-16 units
  const emojiEntropy = calculateEntropy('🔐🔑🛡🗝');
  assert.ok(emojiEntropy > 0 && emojiEntropy < 30);
  assert.equal(getPasswordStrength('12345'), 'weak');
});

test('utils: auditVault ignores Secure Notes and empty passwords, detects weak/reused/old', () => {
  assert.equal(auditVault([]).score, 100);

  const oldDate = new Date(Date.now() - 120 * 24 * 60 * 60 * 1000).toISOString();
  const noteEntry = makeEntry({
    id: 'note-1',
    entryType: 'note',
    password: '',
    notes: 'Recovery codes here',
  });
  const weakEntry = makeEntry({ id: 'weak-1', password: 'abc' });
  const reusedA = makeEntry({ id: 'reused-1', password: 'Shared!Password#12345' });
  const reusedB = makeEntry({ id: 'reused-2', password: 'Shared!Password#12345', modifiedDate: oldDate });

  const result = auditVault([noteEntry, weakEntry, reusedA, reusedB]);
  assert.deepEqual(result.weakIds, ['weak-1']);
  assert.deepEqual(result.reusedIds.sort(), ['reused-1', 'reused-2']);
  assert.deepEqual(result.oldIds, ['reused-2']);
  // 100 - 20 (1 weak) - 20 (2 reused) - 5 (1 old) = 55
  assert.equal(result.score, 55);
});

test('utils: auditVault treats Object.prototype member names as ordinary passwords (P-01 regression)', () => {
  // Before the fix these threw "passwordCounts[pwd].push is not a function"
  // because a plain {} inherits constructor/toString/__proto__ properties.
  for (const special of ['__proto__', 'constructor', 'toString', 'valueOf', 'hasOwnProperty']) {
    const single = auditVault([makeEntry({ id: `special-${special}`, password: special })]);
    assert.ok(Array.isArray(single.reusedIds));
  }
  const dupA = makeEntry({ id: 'dup-a', password: 'constructor' });
  const dupB = makeEntry({ id: 'dup-b', password: 'constructor' });
  const result = auditVault([dupA, dupB]);
  assert.deepEqual(result.reusedIds.sort(), ['dup-a', 'dup-b']);
});

test('crypto: isValidEncryptedEnvelope rejects non-integer or absurd PBKDF2 iteration counts', () => {
  const base = {
    version: 2,
    kdf: 'PBKDF2-SHA256',
    salt: 'c2FsdA==',
    iv: 'aXY=',
    ciphertext: 'Y2lwaGVy',
  };
  assert.equal(isValidEncryptedEnvelope({ ...base, iterations: 600_000 }), true);
  assert.equal(isValidEncryptedEnvelope({ ...base, iterations: 10_000_000 }), true);
  assert.equal(isValidEncryptedEnvelope({ ...base, iterations: 1000.5 }), false);
  assert.equal(isValidEncryptedEnvelope({ ...base, iterations: 1e100 }), false);
  assert.equal(isValidEncryptedEnvelope({ ...base, iterations: Infinity }), false);
  assert.equal(isValidEncryptedEnvelope({ ...base, iterations: 10_000_001 }), false);
  assert.equal(isValidEncryptedEnvelope({ ...base, iterations: 999 }), false);
});

test('utils: getSafeExternalUrl restricts dangerous schemes', () => {
  assert.equal(getSafeExternalUrl('https://example.com/login'), 'https://example.com/login');
  assert.equal(getSafeExternalUrl('http://localhost:3000'), 'http://localhost:3000/');
  assert.equal(getSafeExternalUrl('javascript:alert(1)'), null);
  assert.equal(getSafeExternalUrl('data:text/html,<script>alert(1)</script>'), null);
  assert.equal(getSafeExternalUrl('not a url'), null);
});

test('utils: purgeExpiredTrashEntries enforces 30-day retention', () => {
  const recentTrash = makeEntry({
    id: 'trash-recent',
    isTrash: true,
    deletedAt: new Date(Date.now() - 5 * 24 * 60 * 60 * 1000).toISOString(),
  });
  const expiredTrash = makeEntry({
    id: 'trash-old',
    isTrash: true,
    deletedAt: new Date(Date.now() - 31 * 24 * 60 * 60 * 1000).toISOString(),
  });
  const active = makeEntry({ id: 'active-1', isTrash: false });

  const remaining = purgeExpiredTrashEntries([recentTrash, expiredTrash, active], 30);
  assert.deepEqual(remaining.map(e => e.id), ['trash-recent', 'active-1']);
});

test('locales: all 11 locales share identical key sets and proper RTL/script invariants', () => {
  const localeCodes = Object.keys(localesMap);
  assert.equal(localeCodes.length, 11);

  const enKeys = Object.keys(localesMap.en).sort();
  for (const code of localeCodes) {
    const keys = Object.keys(localesMap[code]).sort();
    assert.deepEqual(keys, enKeys, `Locale ${code} key mismatch`);
  }

  assert.equal(localesMap.fa.isRTL, true);
  assert.equal(localesMap.ar.isRTL, true);
  assert.equal(localesMap.en.isRTL, false);
  assert.ok(!/[\u0590-\u05FF]/.test(localesMap.ar.launch), 'Arabic launch string must not contain Hebrew');
});

import {
  UPDATE_FEED_ORIGIN,
  compareVersions,
  parseUpdateFeed,
} from '../services/updateLogic';

test('clipboard: copy succeeds through the Web Clipboard API when present', async () => {
  const prev = Object.getOwnPropertyDescriptor(globalThis, 'navigator');
  Object.defineProperty(globalThis, 'navigator', {
    value: { clipboard: { writeText: async () => undefined } },
    configurable: true,
  });
  try {
    assert.equal(await copyTextWithAutoClear('secret-value', 0), true);
  } finally {
    if (prev) Object.defineProperty(globalThis, 'navigator', prev);
    else delete (globalThis as Record<string, unknown>).navigator;
  }
});

test('clipboard: copy fails cleanly (false, no throw) when no channel works', async () => {
  // Node has no usable clipboard channel: the Web API is absent, the
  // native plugin has no bridge, and there is no document for the
  // execCommand fallback. The call must still resolve false, never throw.
  const prev = Object.getOwnPropertyDescriptor(globalThis, 'navigator');
  Object.defineProperty(globalThis, 'navigator', { value: {}, configurable: true });
  try {
    assert.equal(await copyTextWithAutoClear('secret-value', 0), false);
  } finally {
    if (prev) Object.defineProperty(globalThis, 'navigator', prev);
    else delete (globalThis as Record<string, unknown>).navigator;
  }
});

test('updater: compareVersions orders dotted versions numerically', () => {
  assert.equal(compareVersions('1.0.0', '1.0.0'), 0);
  assert.ok(compareVersions('1.0.1', '1.0.0') > 0);
  assert.ok(compareVersions('1.10.0', '1.9.9') > 0);
  assert.ok(compareVersions('2.0.0', '1.99.99') > 0);
  assert.ok(compareVersions('1.0.0', '1.0.1') < 0);
});

test('updater: parseUpdateFeed validates the Cloudflare feed manifest strictly', () => {
  const sha = 'b'.repeat(64);
  const feed = {
    version: '1.0.3',
    tag: 'v1.0.3',
    apkName: 'iSecure-1.0.3-release.apk',
    sizeBytes: 7126609,
    sha256: sha,
    downloadUrl: `${UPDATE_FEED_ORIGIN}/dl/iSecure-1.0.3-release.apk`,
  };

  const info = parseUpdateFeed(feed, '1.0.2');
  assert.equal(info?.version, '1.0.3');
  assert.equal(info?.sha256, sha);
  assert.equal(info?.apkSize, 7126609);
  assert.equal(info?.apkUrl, feed.downloadUrl);

  // Not newer than the installed version.
  assert.equal(parseUpdateFeed(feed, '1.0.3'), null);
  assert.equal(parseUpdateFeed(feed, '1.1.0'), null);
  // Missing or malformed checksum -> refused (checksum is mandatory).
  assert.equal(parseUpdateFeed({ ...feed, sha256: '' }, '1.0.2'), null);
  assert.equal(parseUpdateFeed({ ...feed, sha256: 'xyz' }, '1.0.2'), null);
  // Download URL must stay under the feed origin's /dl/ prefix.
  assert.equal(
    parseUpdateFeed({ ...feed, downloadUrl: 'https://evil.example.com/a.apk' }, '1.0.2'),
    null,
  );
  assert.equal(
    parseUpdateFeed(
      { ...feed, downloadUrl: 'https://github.com/PishiKuchulu/iSecure/releases/download/v1.0.3/a.apk' },
      '1.0.2',
    ),
    null,
  );
  // Non-strict version -> refused.
  assert.equal(parseUpdateFeed({ ...feed, version: '1.0' }, '1.0.2'), null);
  assert.equal(parseUpdateFeed({ ...feed, version: 'v1.0.3' }, '1.0.2'), null);
  // Garbage input is safe.
  assert.equal(parseUpdateFeed(null, '1.0.2'), null);
  assert.equal(parseUpdateFeed('nope', '1.0.2'), null);
});

import {
  loadVault,
  saveVaultEnvelope,
  VaultFileSystem,
} from '../services/vaultStorage';

// On-disk contract shared with the Capacitor and KMP editions.
const VAULT_PATH = 'vault/pishisecure_vault_v2.json';
const TMP_PATH = `${VAULT_PATH}.tmp`;

class FakeVaultFs implements VaultFileSystem {
  files = new Map<string, string>();
  failRenameOnce = false;
  async exists(path: string) {
    return this.files.has(path);
  }
  async read(path: string) {
    const v = this.files.get(path);
    if (v === undefined) throw new Error('absent');
    return v;
  }
  async write(path: string, data: string) {
    this.files.set(path, data);
  }
  async rename(from: string, to: string) {
    if (this.failRenameOnce) {
      this.failRenameOnce = false;
      throw new Error('rename refuses to replace an existing file');
    }
    const v = this.files.get(from);
    if (v === undefined) throw new Error('absent');
    this.files.set(to, v);
    this.files.delete(from);
  }
  async remove(path: string) {
    if (!this.files.delete(path)) throw new Error('absent');
  }
  async mkdir() {}
}

async function makeEnvelopeJson(): Promise<string> {
  const saltBytes = generateSalt(16);
  const key = await deriveAesKey('Storage-Test-Master!42', saltBytes, 10_000);
  const envelope = await encryptVaultPayload(
    { entries: [], customCategories: [], lastBackupTime: '2026-01-01T00:00:00.000Z' },
    key,
    bytesToBase64(saltBytes),
    10_000,
  );
  return JSON.stringify(envelope);
}

test('storage: load recovers a valid staged tmp envelope when the vault file is missing (AUD-015)', async () => {
  const fs = new FakeVaultFs();
  const json = await makeEnvelopeJson();
  // The post-crash state of the plugin rename window: the vault path was
  // deleted, the complete new envelope survives only in the tmp file.
  fs.files.set(TMP_PATH, json);
  const result = await loadVault({ fs, native: true });
  assert.equal(result.status, 'ok');
  // Recovery promotes the tmp envelope back to the vault path.
  assert.equal(fs.files.get(VAULT_PATH), json);
  assert.equal(fs.files.has(TMP_PATH), false);
});

test('storage: corrupt vault file with a valid tmp envelope recovers the tmp (AUD-015)', async () => {
  const fs = new FakeVaultFs();
  const json = await makeEnvelopeJson();
  fs.files.set(VAULT_PATH, 'not json at all');
  fs.files.set(TMP_PATH, json);
  const result = await loadVault({ fs, native: true });
  assert.equal(result.status, 'ok');
  assert.equal(fs.files.get(VAULT_PATH), json);
});

test('storage: corrupt vault file without a tmp stays corrupt (P-03)', async () => {
  const fs = new FakeVaultFs();
  fs.files.set(VAULT_PATH, '{"version":2,"broken":true');
  const result = await loadVault({ fs, native: true });
  assert.equal(result.status, 'corrupt');
});

test('storage: invalid tmp bytes with no vault file are corrupt, never empty (AUD-015)', async () => {
  const fs = new FakeVaultFs();
  fs.files.set(TMP_PATH, 'garbage');
  const result = await loadVault({ fs, native: true });
  assert.equal(result.status, 'corrupt');
});

test('storage: no vault bytes anywhere is empty', async () => {
  const fs = new FakeVaultFs();
  const result = await loadVault({ fs, native: true });
  assert.equal(result.status, 'empty');
});

test('storage: save then load round-trips, and save survives a refusing rename', async () => {
  const fs = new FakeVaultFs();
  const json = await makeEnvelopeJson();
  const envelope = JSON.parse(json);
  fs.failRenameOnce = true; // plugin-style refusal: fallback must complete
  await saveVaultEnvelope(envelope, { fs, native: true });
  assert.equal(fs.files.get(VAULT_PATH), json);
  assert.equal(fs.files.has(TMP_PATH), false);
  const result = await loadVault({ fs, native: true });
  assert.equal(result.status, 'ok');
});
