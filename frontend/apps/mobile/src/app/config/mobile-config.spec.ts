import { loadMobileConfig } from './mobile-config';

function answer(body: unknown, status = 200): typeof fetch {
  return vi.fn(async () => new Response(JSON.stringify(body), { status })) as typeof fetch;
}

describe('loadMobileConfig', () => {
  it('keeps the origin of PUBLIC_BASE_URL only', async () => {
    const config = await loadMobileConfig(
      answer({ publicBaseUrl: 'https://soukly.example/fr/' }),
      'https://localhost',
    );

    expect(config.publicOrigin).toBe('https://soukly.example');
  });

  it('uses the origin of the page when no address is configured (dev server)', async () => {
    const config = await loadMobileConfig(answer({ publicBaseUrl: '' }), 'http://localhost:4300');

    expect(config.publicOrigin).toBe('http://localhost:4300');
  });

  it('turns push on only for the platforms whose build has the Firebase settings', async () => {
    const config = await loadMobileConfig(
      answer({ publicBaseUrl: '', push: { android: true, ios: 'yes' } }),
      'https://localhost',
    );
    expect(config.push).toEqual({ android: true, ios: false });

    const older = await loadMobileConfig(answer({ publicBaseUrl: '' }), 'https://localhost');
    expect(older.push).toEqual({ android: false, ios: false });
  });

  it('fails loudly when the file is missing', async () => {
    await expect(loadMobileConfig(answer({}, 404), 'https://localhost')).rejects.toThrow(
      'HTTP 404',
    );
  });
});
