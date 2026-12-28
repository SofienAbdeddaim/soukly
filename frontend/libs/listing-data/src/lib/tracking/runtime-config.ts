import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { catchError, Observable, of, shareReplay } from 'rxjs';

/** Written by the front-end image at startup (docker/entrypoint.sh); missing in local dev. */
export const RUNTIME_CONFIG_URL = '/runtime-config.json';

/** Settings of the environment, read at runtime so that one image serves dev and prod. */
export interface RuntimeConfig {
  /** Meta Pixel of the environment (TRK-01); empty: none. */
  metaPixelId?: string;
  /** Version deployed, the commit SHA of the images; empty: unknown. */
  appVersion?: string;
}

/** Reads `/runtime-config.json` once for the whole app; a missing file is an empty configuration. */
@Injectable({ providedIn: 'root' })
export class RuntimeConfigStore {
  private readonly http = inject(HttpClient);
  private request: Observable<RuntimeConfig> | null = null;

  load(): Observable<RuntimeConfig> {
    this.request ??= this.http.get<RuntimeConfig>(RUNTIME_CONFIG_URL).pipe(
      catchError(() => of({})),
      shareReplay(1),
    );
    return this.request;
  }
}
