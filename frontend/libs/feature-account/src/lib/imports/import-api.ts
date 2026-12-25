import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { Labels, ShareNetwork } from '@soukly/listing-data';
import { firstValueFrom } from 'rxjs';

export type ImportStatus = 'PROCESSING' | 'READY' | 'FAILED';
export type RowStatus = 'VALID' | 'ERROR' | 'CREATED' | 'UPDATED' | 'SKIPPED' | 'PUBLISHED';

/** An import in "My imports" (PRO-02). */
export interface ImportSummary {
  id: string;
  status: ImportStatus;
  fileName: string;
  rowCount: number;
  createdCount: number;
  updatedCount: number;
  errorCount: number;
  skippedCount: number;
  publishedCount: number;
  /** Drafts of the import that "Publish N listings" publishes. */
  publishable: number;
  /** The photos sent with the file were deleted: a row can no longer be fixed with them. */
  filesDeleted: boolean;
  createdAt: string;
  updatedAt: string;
}

/**
 * A problem of a row: `column` is a column code (`price`, `attr.year`, `photos`) or `row`; `code`
 * is translated under `account.imports.codes`; `value` is what it refers to (a file name).
 */
export interface RowError {
  column: string;
  code: string;
  value: string | null;
}

export interface ImportColumn {
  code: string;
  label: Labels;
}

export interface ImportSheet {
  name: string;
  familyCode: string | null;
  columns: ImportColumn[];
}

export interface ImportRow {
  sheet: string;
  rowNumber: number;
  ref: string | null;
  status: RowStatus;
  /** Text of each column, by column code. */
  cells: Record<string, string>;
  errors: RowError[];
  warnings: RowError[];
  listingId: string | null;
}

export interface ImportDetail {
  summary: ImportSummary;
  sheets: ImportSheet[];
  rows: ImportRow[];
}

export interface Published {
  published: number;
  failed: number;
}

/** Endpoints of the bulk import of listing-service (PRO-02), `/api/listings/imports`. */
@Injectable({ providedIn: 'root' })
export class ImportApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_PREFIX}/listings/imports`;

  list(): Promise<ImportSummary[]> {
    return firstValueFrom(this.http.get<{ items: ImportSummary[] }>(this.base)).then(
      (page) => page.items,
    );
  }

  get(id: string): Promise<ImportDetail> {
    return firstValueFrom(this.http.get<ImportDetail>(`${this.base}/${id}`));
  }

  /** The spreadsheet and the photos (images or zip archives) in one request. */
  start(file: File, photos: File[]): Promise<ImportDetail> {
    const body = new FormData();
    body.append('file', file, file.name);
    for (const photo of photos) {
      body.append('photos', photo, photo.name);
    }
    return firstValueFrom(this.http.post<ImportDetail>(this.base, body));
  }

  fix(id: string, row: ImportRow, cells: Record<string, string>): Promise<ImportDetail> {
    return firstValueFrom(this.http.put<ImportDetail>(`${this.rowPath(id, row)}`, { cells }));
  }

  skip(id: string, row: ImportRow, skip: boolean): Promise<ImportDetail> {
    const path = `${this.rowPath(id, row)}/skipped`;
    return firstValueFrom(
      skip ? this.http.put<ImportDetail>(path, null) : this.http.delete<ImportDetail>(path),
    );
  }

  publish(id: string, shareTo: ShareNetwork[], houseShare: boolean): Promise<Published> {
    return firstValueFrom(
      this.http.post<Published>(`${this.base}/${id}/publish`, { shareTo, houseShare }),
    );
  }

  template(format: 'xlsx' | 'csv', lang: string, family?: string): Promise<Blob> {
    const params: Record<string, string> = { format, lang };
    if (family) {
      params['family'] = family;
    }
    return firstValueFrom(this.http.get(`${this.base}/template`, { params, responseType: 'blob' }));
  }

  private rowPath(id: string, row: ImportRow): string {
    return `${this.base}/${id}/rows/${encodeURIComponent(row.sheet)}/${row.rowNumber}`;
  }
}
