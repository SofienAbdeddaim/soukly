import { expect, test } from '@playwright/test';
import { fakeAccountApi } from '../support/fake-api';
import { draft, fakeListingApi, LISTING_ID } from '../support/fake-listing-api';
import { fakeNativeApp } from '../support/fake-native';

/**
 * Typing in the publish form of the app: the web view shrinks above the keyboard of the phone
 * (played here by a shorter viewport). The bottom bar of the app is hidden meanwhile, so a tap
 * just above the keyboard, meant to close it, stays on the form instead of opening the home page.
 */
test.describe('mobile app keyboard', () => {
  test('the bottom bar hides while typing, and a tap above the keyboard stays on the form', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: true });
    await fakeListingApi(page, [draft()]);
    await fakeNativeApp(page);
    const viewport = page.viewportSize() ?? { width: 412, height: 839 };
    await page.goto(`/fr/publish/${LISTING_ID}/details`);
    const nav = page.getByTestId('bottom-nav');
    await expect(nav).toBeVisible();

    const description = page.locator('#details-description');
    await description.tap();
    await description.pressSequentially('Très bon état');
    await page.setViewportSize({ width: viewport.width, height: 480 });

    await expect(nav).toBeHidden();
    // The actions of the step come down to the bottom edge, where the bar was.
    const footer = await page.locator('.flow__footer').boundingBox();
    expect(Math.round((footer?.y ?? 0) + (footer?.height ?? 0))).toBe(480);

    // Where "Accueil" was, just above the keyboard
    await page.touchscreen.tap(30, 455);
    await description.blur();
    await page.setViewportSize(viewport);

    await expect(page).toHaveURL(`/fr/publish/${LISTING_ID}/details`);
    await expect(description).toHaveValue('Très bon état');
    await expect(nav).toBeVisible();
  });
});
