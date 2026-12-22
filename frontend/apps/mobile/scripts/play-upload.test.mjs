// Tests of play-upload.mjs (MOB-08) with a fake fetch: never calls Google.
//   node --test apps/mobile/scripts/
import assert from 'node:assert/strict';
import { createVerify, generateKeyPairSync } from 'node:crypto';
import { describe, it } from 'node:test';
import { accessToken, uploadBundle } from './play-upload.mjs';

const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
const serviceAccount = {
  client_email: 'uploader@example.iam.gserviceaccount.com',
  private_key: privateKey.export({ type: 'pkcs8', format: 'pem' }),
  token_uri: 'https://oauth2.example.test/token',
};

/** Fake fetch answering in order, recording every call. */
function fakeFetch(...answers) {
  const calls = [];
  const fn = async (url, init) => {
    calls.push({ url, init });
    const [status, body] = answers.shift();
    return new Response(JSON.stringify(body), { status });
  };
  return { fn, calls };
}

describe('accessToken', () => {
  it('exchanges a JWT signed with the key of the service account', async () => {
    const { fn, calls } = fakeFetch([200, { access_token: 'token-1' }]);
    const token = await accessToken(serviceAccount, fn, Date.UTC(2026, 11, 21));
    assert.equal(token, 'token-1');
    assert.equal(calls[0].url, serviceAccount.token_uri);
    const form = new URLSearchParams(calls[0].init.body);
    assert.equal(form.get('grant_type'), 'urn:ietf:params:oauth:grant-type:jwt-bearer');
    const [header, claims, signature] = form.get('assertion').split('.');
    const payload = JSON.parse(Buffer.from(claims, 'base64url').toString());
    assert.deepEqual(payload, {
      iss: serviceAccount.client_email,
      scope: 'https://www.googleapis.com/auth/androidpublisher',
      aud: serviceAccount.token_uri,
      iat: Date.UTC(2026, 11, 21) / 1000,
      exp: Date.UTC(2026, 11, 21) / 1000 + 3600,
    });
    const verify = createVerify('RSA-SHA256').update(`${header}.${claims}`);
    assert.ok(verify.verify(publicKey, signature, 'base64url'));
  });

  it('refuses an incomplete key', async () => {
    await assert.rejects(accessToken({ client_email: 'a@b' }), /no client_email, private_key/);
  });

  it('reports the error of the token endpoint', async () => {
    const { fn } = fakeFetch([400, { error: 'invalid_grant', error_description: 'Invalid JWT' }]);
    await assert.rejects(accessToken(serviceAccount, fn), /access token: HTTP 400: Invalid JWT/);
  });
});

describe('uploadBundle', () => {
  const options = {
    packageName: 'tn.soukly.app',
    bundle: Buffer.from('aab'),
    versionCode: '42',
    releaseName: '1.2.3 (42)',
    token: 'token-1',
  };
  const app =
    'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/tn.soukly.app';

  it('inserts an edit, uploads the bundle, sets the internal track and commits', async () => {
    const { fn, calls } = fakeFetch(
      [200, { id: 'edit-1' }],
      [200, { versionCode: 42 }],
      [200, {}],
      [200, { id: 'edit-1' }],
    );
    const result = await uploadBundle(options, fn);
    assert.deepEqual(result, {
      editId: 'edit-1',
      versionCode: '42',
      track: 'internal',
      status: 'completed',
    });
    assert.deepEqual(
      calls.map(({ url, init }) => `${init.method} ${url}`),
      [
        `POST ${app}/edits`,
        'POST https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/tn.soukly.app/edits/edit-1/bundles?uploadType=media',
        `PUT ${app}/edits/edit-1/tracks/internal`,
        `POST ${app}/edits/edit-1:commit`,
      ],
    );
    assert.ok(calls.every(({ init }) => init.headers.Authorization === 'Bearer token-1'));
    assert.equal(calls[1].init.headers['Content-Type'], 'application/octet-stream');
    assert.deepEqual(JSON.parse(calls[2].init.body), {
      track: 'internal',
      releases: [{ name: '1.2.3 (42)', versionCodes: ['42'], status: 'completed' }],
    });
  });

  it('creates a draft release when asked', async () => {
    const { fn, calls } = fakeFetch(
      [200, { id: 'e' }],
      [200, { versionCode: 42 }],
      [200, {}],
      [200, {}],
    );
    await uploadBundle({ ...options, status: 'draft' }, fn);
    assert.equal(JSON.parse(calls[2].init.body).releases[0].status, 'draft');
  });

  it('refuses an unknown status before calling Google', async () => {
    const { fn, calls } = fakeFetch();
    await assert.rejects(
      uploadBundle({ ...options, status: 'inProgress' }, fn),
      /unknown release status/,
    );
    assert.equal(calls.length, 0);
  });

  it('does not commit when the bundle has another versionCode', async () => {
    const { fn, calls } = fakeFetch([200, { id: 'e' }], [200, { versionCode: 41 }]);
    await assert.rejects(uploadBundle(options, fn), /versionCode 41, expected 42/);
    assert.equal(calls.length, 2);
  });

  it('stops at the first error with the message of Google', async () => {
    const { fn, calls } = fakeFetch(
      [200, { id: 'e' }],
      [403, { error: { message: 'The caller does not have permission' } }],
    );
    await assert.rejects(
      uploadBundle(options, fn),
      /upload bundle: HTTP 403: The caller does not have permission/,
    );
    assert.equal(calls.length, 2);
  });
});
