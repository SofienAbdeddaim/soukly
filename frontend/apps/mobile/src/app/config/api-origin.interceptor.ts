import { HttpInterceptorFn } from '@angular/common/http';
import { DOCUMENT, inject } from '@angular/core';
import { API_PREFIX } from '@soukly/auth';
import { PUBLIC_ORIGIN } from '@soukly/i18n';

/**
 * The libraries call the API with relative `/api/…` URLs, on the origin of the page. The app is
 * served from "https://localhost" (Android) or "capacitor://localhost" (iOS): this interceptor,
 * last in the chain, sends those calls to the web site instead (PUBLIC_ORIGIN). The interceptors
 * before it (session, language) still see the relative URL.
 */
export const apiOriginInterceptor: HttpInterceptorFn = (request, next) => {
  const origin = inject(PUBLIC_ORIGIN);
  if (origin === inject(DOCUMENT).location.origin || !isApiUrl(request.url)) {
    return next(request);
  }
  return next(request.clone({ url: `${origin}${request.url}` }));
};

function isApiUrl(url: string): boolean {
  return url === API_PREFIX || /^\/api[/?#]/.test(url);
}
