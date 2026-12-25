import { expect, Page, test } from '@playwright/test';
import { expectNoSeriousA11yViolations } from './support/axe';
import { fakeAccountApi } from './support/fake-api';
import { fakeListingApi } from './support/fake-listing-api';
import { connection, fakeSocialApi } from './support/fake-social-api';

/**
 * Bulk import of a pro's stock (PRO-02) with a faked back end: the upload on a computer, the
 * review of the rows with the fix of a row in error, the publication with one share choice, and
 * the history on a phone, where the upload is not offered.
 */
const ID = '7a3c1b2e-1f4d-4c6b-9a8e-2d5f6e7a8b9c';

const COLUMNS = [
  { code: 'ref', label: { fr: 'Référence', ar: 'المرجع', en: 'Reference' } },
  { code: 'category', label: { fr: 'Catégorie', ar: 'الصنف', en: 'Category' } },
  { code: 'title', label: { fr: 'Titre', ar: 'العنوان', en: 'Title' } },
  { code: 'price', label: { fr: 'Prix (DT)', ar: 'السعر (د.ت)', en: 'Price (TND)' } },
  { code: 'governorate', label: { fr: 'Gouvernorat', ar: 'الولاية', en: 'Governorate' } },
  { code: 'photos', label: { fr: 'Photos', ar: 'الصور', en: 'Photos' } },
];

interface FakeRow {
  sheet: string;
  rowNumber: number;
  ref: string;
  status: string;
  cells: Record<string, string>;
  errors: { column: string; code: string; value: string | null }[];
  warnings: { column: string; code: string; value: string | null }[];
  listingId: string | null;
}

function row(
  rowNumber: number,
  ref: string,
  title: string,
  price: string,
  status = 'CREATED',
): FakeRow {
  return {
    sheet: 'vehicles',
    rowNumber,
    ref,
    status,
    cells: {
      ref,
      category: 'Voitures',
      title,
      price,
      governorate: 'Sfax',
      photos: `${ref}-1.jpg;${ref}-2.jpg`,
    },
    errors: [],
    warnings: [],
    listingId: status === 'ERROR' ? null : `0b9d6c3e-6a43-4c5e-9f0e-2d7a1b8c4e${50 + rowNumber}`,
  };
}

interface FakeImports {
  rows: FakeRow[];
  uploads: number;
  published: { shareTo: string[]; houseShare: boolean } | null;
}

async function fakeImports(page: Page): Promise<FakeImports> {
  const state: FakeImports = {
    rows: [
      row(2, 'C-10', 'Golf 7 TDI 2016', '43500'),
      row(3, 'C-11', 'Clio 4 2019', '36900'),
      { ...row(4, 'C-12', 'Polo 8 2021', '52000', 'UPDATED') },
      {
        ...row(5, 'C-13', 'Peugeot 208 2018', '1500.500', 'ERROR'),
        errors: [{ column: 'price', code: 'price.whole-dinars', value: '1500.500' }],
      },
      {
        ...row(6, 'C-14', 'Kia Picanto 2020', '29900', 'ERROR'),
        errors: [{ column: 'photos', code: 'photo.not-found', value: 'C-14-1.jpg' }],
      },
      {
        ...row(7, 'C-15', 'Clio 4 2019', '36900'),
        warnings: [{ column: 'row', code: 'row.duplicate', value: null }],
      },
    ],
    uploads: 0,
    published: null,
  };
  const count = (status: string[]) =>
    state.rows.filter((item) => status.includes(item.status)).length;
  const summary = () => ({
    id: ID,
    status: 'READY',
    fileName: 'stock-decembre.xlsx',
    rowCount: state.rows.length,
    createdCount: state.rows.filter(
      (item) => item.status === 'CREATED' || (item.status === 'PUBLISHED' && item.ref !== 'C-12'),
    ).length,
    updatedCount: 1,
    errorCount: count(['ERROR']),
    skippedCount: count(['SKIPPED']),
    publishedCount: count(['PUBLISHED']),
    publishable: count(['CREATED', 'UPDATED']),
    filesDeleted: false,
    createdAt: '2026-12-25T09:00:00Z',
    updatedAt: '2026-12-25T09:01:00Z',
  });
  const detail = () => ({
    summary: summary(),
    sheets: [{ name: 'vehicles', familyCode: 'vehicles', columns: COLUMNS }],
    rows: state.rows,
  });
  await page.route('**/api/listings/imports**', (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const method = request.method();
    if (method === 'GET' && path === '/api/listings/imports') {
      return route.fulfill({ json: { items: [summary()] } });
    }
    if (method === 'POST' && path === '/api/listings/imports') {
      state.uploads++;
      return route.fulfill({ status: 201, json: detail() });
    }
    if (method === 'POST' && path.endsWith('/publish')) {
      state.published = request.postDataJSON();
      const published = count(['CREATED', 'UPDATED']);
      state.rows.forEach((item) => {
        if (item.status === 'CREATED' || item.status === 'UPDATED') {
          item.status = 'PUBLISHED';
        }
      });
      return route.fulfill({ json: { published, failed: 0 } });
    }
    const fix = path.match(/\/rows\/([^/]+)\/(\d+)(\/skipped)?$/);
    if (fix) {
      const target = state.rows.find((item) => item.rowNumber === Number(fix[2]))!;
      if (fix[3]) {
        target.status = method === 'PUT' ? 'SKIPPED' : 'ERROR';
      } else {
        target.cells = (request.postDataJSON() as { cells: Record<string, string> }).cells;
        target.status = /^\d+$/.test(target.cells['price']) ? 'CREATED' : 'ERROR';
        target.errors = target.status === 'ERROR' ? target.errors : [];
      }
      return route.fulfill({ json: detail() });
    }
    return route.fulfill({ json: detail() });
  });
  return state;
}

test.describe('Bulk import (PRO-02)', () => {
  test('a pro uploads a file, fixes a row, skips another and publishes the drafts', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: true });
    await fakeListingApi(page);
    await fakeSocialApi(page, { facebook: connection('Auto Sfax') });
    const imports = await fakeImports(page);
    await page.goto('/fr/account/imports');

    await expect(page.getByTestId('imports-upload')).toBeVisible();
    await page.getByTestId('imports-file').setInputFiles({
      name: 'stock-decembre.xlsx',
      mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
      buffer: Buffer.from('PK'),
    });
    await page.getByTestId('imports-photos').setInputFiles({
      name: 'stock-photos.zip',
      mimeType: 'application/zip',
      buffer: Buffer.from('PK'),
    });
    await page.getByTestId('imports-send').click();

    await expect(page).toHaveURL(`/fr/account/imports/${ID}`);
    expect(imports.uploads).toBe(1);
    await expect(page.getByTestId('import-detail-vehicles/5')).toContainText(
      'Prix (DT) : prix en dinars entiers, sans millimes (1500.500)',
    );
    await expect(page.getByTestId('import-detail-vehicles/6')).toContainText(
      'photo C-14-1.jpg introuvable',
    );
    await expect(page.getByTestId('import-row-vehicles/7')).toContainText('Doublon ?');
    await expectNoSeriousA11yViolations(page);

    await page.getByTestId('import-fix-vehicles/5').click();
    await page.getByTestId('import-cell-price').fill('15000');
    await page.getByTestId('import-save').click();
    await expect(page.getByTestId('import-row-vehicles/5')).toContainText('Prête');
    await page.getByTestId('import-skip-vehicles/6').click();
    await expect(page.getByTestId('import-row-vehicles/6')).toContainText('Ignorée');

    await expect(page.getByTestId('import-share-FACEBOOK')).toBeChecked();
    await page.getByTestId('import-publish').click();
    await expect(page.getByTestId('import-published')).toContainText('Annonces publiées : 5');
    expect(imports.published).toEqual({ shareTo: ['FACEBOOK'], houseShare: true });
  });

  test('on a phone, in Arabic, the history and the publication stay but not the upload', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 780 });
    await fakeAccountApi(page, { signedIn: true });
    await fakeListingApi(page);
    await fakeSocialApi(page);
    await fakeImports(page);
    await page.goto('/ar/account/imports');

    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await expect(page.getByTestId('imports-desktop-only')).toContainText('يتم الاستيراد من حاسوب');
    await expect(page.getByTestId('imports-upload')).toBeHidden();
    await expect(page.getByTestId('imports-history')).toContainText('stock-decembre.xlsx');
    await expect(page.getByTestId('imports-history')).toContainText('نشر الإعلانات (4)');
    await expectNoSeriousA11yViolations(page);
  });
});
