// Tests of write-app-config.mjs (MOB-02, MOB-08).
//   node --test apps/mobile/scripts/
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { describe, it } from 'node:test';
import { appId, publicOrigin } from './write-app-config.mjs';

describe('publicOrigin', () => {
  it('keeps the origin of an https address', () => {
    assert.equal(publicOrigin('https://dev.example.test/fr/'), 'https://dev.example.test');
  });

  it('refuses http and a missing address', () => {
    assert.throws(() => publicOrigin('http://dev.example.test'), /must use https/);
    assert.throws(() => publicOrigin(''), /not set/);
  });
});

describe('appId', () => {
  it('accepts the app id of app-identity.json', () => {
    const identity = JSON.parse(
      readFileSync(new URL('../app-identity.json', import.meta.url), 'utf8'),
    );
    assert.equal(appId(identity), identity.appId);
  });

  it('refuses an id that one of the stores would refuse', () => {
    for (const id of [
      'soukly',
      'tn.soukly-app',
      'tn.soukly_app',
      'tn.1soukly',
      'tn..app',
      '',
      undefined,
    ]) {
      assert.throws(() => appId({ appId: id }), /not a reverse domain name/, String(id));
    }
  });
});
