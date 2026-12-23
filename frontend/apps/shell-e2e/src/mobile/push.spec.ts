import { expect, Page, test } from '@playwright/test';
import { fakeAccountApi } from '../support/fake-api';
import { fakeDetailApi, PUBLIC_ID } from '../support/fake-detail-api';
import { LISTING_ID } from '../support/fake-listing-api';
import { FAKE_INSTALLATION_ID, fakeNativeApp, tapNotification } from '../support/fake-native';

/**
 * Push notifications of the app (MOB-06), with a faked Android bridge and Firebase messaging
 * plugin, in a build that has the Firebase settings: the permission asked after the first listing,
 * the device recorded and forgotten, the settings kept by the server, and a tapped notification
 * opening its page. Delivery itself is checked on devices.
 */

interface PushApi {
  devices: { method: string; path: string; body: unknown }[];
  settings: Record<string, boolean>;
  saved: Record<string, boolean>[];
}

/** A build with the Firebase settings of Android, and the push endpoints of user-service. */
async function pushBuild(page: Page): Promise<PushApi> {
  const api: PushApi = {
    devices: [],
    settings: {
      listingExpiring: true,
      postPublished: true,
      postFailed: true,
      newMessage: true,
      newMessageEmail: true,
    },
    saved: [],
  };
  await page.route('**/app-config.json', (route) =>
    route.fulfill({ json: { publicBaseUrl: '', push: { android: true, ios: false } } }),
  );
  await page.route('**/api/users/me/devices**', (route) => {
    const request = route.request();
    api.devices.push({
      method: request.method(),
      path: new URL(request.url()).pathname,
      body: request.postDataJSON(),
    });
    return request.method() === 'POST'
      ? route.fulfill({ status: 201, json: { id: 'device-1' } })
      : route.fulfill({ status: 204 });
  });
  await page.route('**/api/users/me/notifications', (route) => {
    const request = route.request();
    if (request.method() === 'PUT') {
      api.settings = request.postDataJSON() as Record<string, boolean>;
      api.saved.push(api.settings);
    }
    return route.fulfill({ json: api.settings });
  });
  return api;
}

test.describe('mobile app push notifications (MOB-06)', () => {
  test('first listing: the app explains, asks the phone, then records the device', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: true });
    const api = await pushBuild(page);
    await fakeNativeApp(page, { push: { permission: 'prompt', answer: 'granted' } });

    await page.goto(`/fr/publish/${LISTING_ID}/done`);
    const invite = page.getByTestId('push-invite');
    await expect(invite).toBeVisible();
    await expect(invite).toContainText('Facebook');
    expect(api.devices).toEqual([]);

    await page.getByTestId('push-invite-enable').click();
    await expect(invite).toHaveCount(0);
    await expect
      .poll(() => api.devices)
      .toEqual([
        {
          method: 'POST',
          path: '/api/users/me/devices',
          body: { token: FAKE_INSTALLATION_ID, platform: 'android', appVersion: '1.4.0' },
        },
      ]);

    await page.reload();
    await expect(page.getByTestId('publish-done')).toBeVisible();
    await expect(page.getByTestId('push-invite')).toHaveCount(0);
  });

  test('settings: one switch per notification kept by the server; sign-out forgets the device', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: true });
    const api = await pushBuild(page);
    await fakeNativeApp(page, { push: { permission: 'granted' } });

    await page.goto('/fr/account/profile');
    await page.getByTestId('profile-notifications').click();
    await expect(page).toHaveURL('/fr/account/notifications');
    await expect(page.getByTestId('notifications-invite')).toHaveCount(0);
    await expect.poll(() => api.devices.map((call) => call.method)).toEqual(['POST']);

    const published = page.getByTestId('notifications-postPublished').getByRole('switch');
    await expect(published).toHaveAttribute('aria-checked', 'true');
    await published.click();
    await expect(published).toHaveAttribute('aria-checked', 'false');
    expect(api.saved).toEqual([
      {
        listingExpiring: true,
        postPublished: false,
        postFailed: true,
        newMessage: true,
        newMessageEmail: true,
      },
    ]);

    await page.reload();
    await expect(
      page.getByTestId('notifications-postPublished').getByRole('switch'),
    ).toHaveAttribute('aria-checked', 'false');

    await page.getByTestId('user-menu').click();
    await page.getByRole('button', { name: 'Se déconnecter' }).click();
    await expect(page.getByTestId('user-menu')).toHaveCount(0);
    await expect
      .poll(() => api.devices.filter((call) => call.method === 'DELETE').map((call) => call.path))
      .toEqual(['/api/users/me/devices/device-1']);
  });

  test('a tapped notification opens its page, and only the pages of the notifications', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: true });
    await fakeDetailApi(page);
    await pushBuild(page);
    await fakeNativeApp(page, { push: { permission: 'granted' } });
    await page.goto('/fr');
    await expect(page.getByTestId('bottom-nav')).toBeVisible();

    await tapNotification(page, { type: 'post-published', path: 'https://evil.example/fr' });
    await tapNotification(page, { type: 'post-published', path: `/fr/listings/${PUBLIC_ID}` });
    await expect(page).toHaveURL(`/fr/listings/${PUBLIC_ID}`);

    await tapNotification(page, { type: 'post-failed', path: '/fr/account/social' });
    await expect(page).toHaveURL('/fr/account/social');
  });
});
