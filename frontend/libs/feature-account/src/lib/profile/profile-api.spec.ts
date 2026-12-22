import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthService } from '@soukly/auth';
import { ProfileApi } from './profile-api';

describe('ProfileApi.changePassword', () => {
  function setup(device: { headers: Record<string, string>; refreshToken?: string }) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { deviceSession: async () => device } },
      ],
    });
    return { api: TestBed.inject(ProfileApi), http: TestBed.inject(HttpTestingController) };
  }

  it('on the web, sends the passwords only: the refresh cookie tells the device', async () => {
    const { api, http } = setup({ headers: {} });

    const change = api.changePassword('old-password', 'new-password');
    await new Promise((resolve) => setTimeout(resolve));
    const request = http.expectOne('/api/users/me/password');
    expect(request.request.body).toEqual({
      currentPassword: 'old-password',
      newPassword: 'new-password',
    });
    expect(request.request.headers.has('X-Soukly-Client')).toBe(false);
    request.flush(null, { status: 204, statusText: 'No Content' });
    await change;
  });

  it('in the app, adds the stored refresh token so that this device stays signed in (MOB-03)', async () => {
    const { api, http } = setup({
      headers: { 'X-Soukly-Client': 'mobile' },
      refreshToken: 'refresh-1',
    });

    const change = api.changePassword('old-password', 'new-password');
    await new Promise((resolve) => setTimeout(resolve));
    const request = http.expectOne('/api/users/me/password');
    expect(request.request.body).toEqual({
      currentPassword: 'old-password',
      newPassword: 'new-password',
      refreshToken: 'refresh-1',
    });
    expect(request.request.headers.get('X-Soukly-Client')).toBe('mobile');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await change;
  });
});
