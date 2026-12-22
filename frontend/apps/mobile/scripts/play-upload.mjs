// Uploads an Android App Bundle to a Google Play testing track (MOB-08), with the Google Play
// Developer API (androidpublisher v3, "edits"): insert an edit, upload the bundle, set the track
// release, commit. Run by the build-mobile workflow only; no third-party action, no dependency.
//
//   PLAY_SERVICE_ACCOUNT_JSON='<key of the service account>' \
//     node scripts/play-upload.mjs <file.aab> <versionCode> <release name> [track] [status]
//
// track: internal (default); status: completed (default) or draft, which Google Play requires
// while the app has never been sent for review. The package name is the app id of
// app-identity.json. The service account key and the access token are never printed.
import { createSign } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const API = 'https://androidpublisher.googleapis.com';
const SCOPE = 'https://www.googleapis.com/auth/androidpublisher';
const STATUSES = ['completed', 'draft'];
const json = { 'Content-Type': 'application/json' };

const base64url = (value) => Buffer.from(value).toString('base64url');

/**
 * OAuth 2.0 access token of a service account (signed JWT exchanged at the token endpoint of the
 * key, "OAuth 2.0 for server to server applications").
 */
export async function accessToken(serviceAccount, fetchFn = fetch, now = Date.now()) {
  const { client_email: email, private_key: key, token_uri: tokenUri } = serviceAccount ?? {};
  if (!email || !key || !tokenUri) {
    throw new Error('the service account key has no client_email, private_key or token_uri');
  }
  const issuedAt = Math.floor(now / 1000);
  const unsigned = `${base64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }))}.${base64url(
    JSON.stringify({
      iss: email,
      scope: SCOPE,
      aud: tokenUri,
      iat: issuedAt,
      exp: issuedAt + 3600,
    }),
  )}`;
  const signature = createSign('RSA-SHA256').update(unsigned).sign(key, 'base64url');
  const response = await fetchFn(tokenUri, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion: `${unsigned}.${signature}`,
    }).toString(),
  });
  const body = await readJson(response, 'access token');
  return body.access_token;
}

/** Uploads the bundle to the track in one edit, committed only when every step succeeded. */
export async function uploadBundle(
  {
    packageName,
    bundle,
    versionCode,
    releaseName,
    track = 'internal',
    status = 'completed',
    token,
  },
  fetchFn = fetch,
) {
  if (!STATUSES.includes(status)) {
    throw new Error(`unknown release status '${status}' (${STATUSES.join(' or ')})`);
  }
  const app = `${API}/androidpublisher/v3/applications/${encodeURIComponent(packageName)}`;
  const auth = { Authorization: `Bearer ${token}` };
  const call = async (step, url, init) =>
    readJson(await fetchFn(url, { ...init, headers: { ...auth, ...init.headers } }), step);

  const edit = await call('insert edit', `${app}/edits`, {
    method: 'POST',
    body: '{}',
    headers: json,
  });
  const editUrl = `${app}/edits/${encodeURIComponent(edit.id)}`;
  const uploaded = await call(
    'upload bundle',
    `${API}/upload/androidpublisher/v3/applications/${encodeURIComponent(packageName)}/edits/${encodeURIComponent(edit.id)}/bundles?uploadType=media`,
    { method: 'POST', body: bundle, headers: { 'Content-Type': 'application/octet-stream' } },
  );
  if (String(uploaded.versionCode) !== String(versionCode)) {
    throw new Error(`the bundle has versionCode ${uploaded.versionCode}, expected ${versionCode}`);
  }
  await call('update track', `${editUrl}/tracks/${encodeURIComponent(track)}`, {
    method: 'PUT',
    headers: json,
    body: JSON.stringify({
      track,
      releases: [{ name: releaseName, versionCodes: [String(versionCode)], status }],
    }),
  });
  await call('commit edit', `${editUrl}:commit`, { method: 'POST', body: '{}', headers: json });
  return { editId: edit.id, versionCode: String(versionCode), track, status };
}

/** JSON body of a successful response; otherwise an error with the status and Google's message. */
async function readJson(response, step) {
  const text = await response.text();
  let body = {};
  try {
    body = text ? JSON.parse(text) : {};
  } catch {
    body = {};
  }
  if (!response.ok) {
    const message =
      body.error?.message ?? body.error_description ?? body.error ?? response.statusText;
    throw new Error(`${step}: HTTP ${response.status}: ${message}`);
  }
  return body;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const [file, versionCode, releaseName, track = 'internal', status = 'completed'] =
    process.argv.slice(2);
  try {
    if (!file || !versionCode || !releaseName) {
      throw new Error(
        'usage: play-upload.mjs <file.aab> <versionCode> <release name> [track] [status]',
      );
    }
    if (!process.env.PLAY_SERVICE_ACCOUNT_JSON) {
      throw new Error(
        'PLAY_SERVICE_ACCOUNT_JSON is not set (GitHub secret of the service account key)',
      );
    }
    const here = dirname(fileURLToPath(import.meta.url));
    const { appId } = JSON.parse(readFileSync(join(here, '../app-identity.json'), 'utf8'));
    const token = await accessToken(JSON.parse(process.env.PLAY_SERVICE_ACCOUNT_JSON));
    const result = await uploadBundle({
      packageName: appId,
      bundle: readFileSync(file),
      versionCode,
      releaseName,
      track,
      status,
      token,
    });
    console.log(
      `play-upload: ${appId} versionCode ${result.versionCode} on track ${result.track} (${result.status})`,
    );
  } catch (error) {
    console.error(`play-upload: ${error.message}`);
    if (/draft app/i.test(error.message)) {
      console.error(
        'play-upload: the app is still a draft in Play Console: run again with status "draft"',
      );
    }
    process.exit(1);
  }
}
