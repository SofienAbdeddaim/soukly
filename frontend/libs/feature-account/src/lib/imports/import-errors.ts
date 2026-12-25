import { HttpErrorResponse } from '@angular/common/http';

/** `code` and `value` of an `import-refused` problem (PRO-02), or null for any other error. */
export function refusal(error: unknown): { code: string; value: string | null } | null {
  if (!(error instanceof HttpErrorResponse) || typeof error.error !== 'object' || !error.error) {
    return null;
  }
  const body = error.error as Record<string, unknown>;
  return typeof body['code'] === 'string' &&
    typeof body['type'] === 'string' &&
    body['type'].endsWith(':import-refused')
    ? { code: body['code'], value: typeof body['value'] === 'string' ? body['value'] : null }
    : null;
}

/** Saves a downloaded file under `name` through a temporary link. */
export function saveBlob(document: Document, blob: Blob, name: string): void {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}
