import { ImportDetail, ImportRow, ImportSummary } from './import-api';

/** Test data of the import pages (PRO-02). */
export function importSummary(overrides: Partial<ImportSummary> = {}): ImportSummary {
  return {
    id: '7a3c1b2e-1f4d-4c6b-9a8e-2d5f6e7a8b9c',
    status: 'READY',
    fileName: 'stock-decembre.xlsx',
    rowCount: 3,
    createdCount: 1,
    updatedCount: 0,
    errorCount: 1,
    skippedCount: 0,
    publishedCount: 0,
    publishable: 1,
    filesDeleted: false,
    createdAt: '2026-12-25T09:00:00Z',
    updatedAt: '2026-12-25T09:01:00Z',
    ...overrides,
  };
}

export function importRow(overrides: Partial<ImportRow> = {}): ImportRow {
  return {
    sheet: 'home',
    rowNumber: 2,
    ref: 'C-10',
    status: 'CREATED',
    cells: {
      ref: 'C-10',
      category: 'Meubles',
      title: 'Table en chêne',
      description: 'Table en chêne massif, très bon état, livraison à Sfax.',
      price: '450',
      governorate: 'Sfax',
      delegation: 'Sfax Ville',
      photos: 'c10-1.jpg;c10-2.jpg',
    },
    errors: [],
    warnings: [],
    listingId: '3f1e2d3c-4b5a-4987-8a6b-5c4d3e2f1a0b',
    ...overrides,
  };
}

export function importDetail(overrides: Partial<ImportDetail> = {}): ImportDetail {
  return {
    summary: importSummary(),
    sheets: [
      {
        name: 'home',
        familyCode: 'home',
        columns: [
          { code: 'ref', label: { fr: 'Référence', ar: 'المرجع', en: 'Reference' } },
          { code: 'title', label: { fr: 'Titre', ar: 'العنوان', en: 'Title' } },
          { code: 'price', label: { fr: 'Prix (DT)', ar: 'السعر (د.ت)', en: 'Price (TND)' } },
          { code: 'photos', label: { fr: 'Photos', ar: 'الصور', en: 'Photos' } },
        ],
      },
    ],
    rows: [
      importRow(),
      importRow({
        rowNumber: 3,
        ref: 'C-13',
        status: 'ERROR',
        cells: { ...importRow().cells, ref: 'C-13', title: 'Commode', price: '1500.500' },
        errors: [{ column: 'price', code: 'price.whole-dinars', value: '1500.500' }],
        listingId: null,
      }),
      importRow({
        rowNumber: 4,
        ref: 'C-15',
        status: 'CREATED',
        warnings: [{ column: 'row', code: 'row.duplicate', value: null }],
      }),
    ],
    ...overrides,
  };
}
