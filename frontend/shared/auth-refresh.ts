import {
  HttpClient,
  HttpErrorResponse,
  HttpEvent,
  HttpHandlerFn,
  HttpRequest,
} from '@angular/common/http';
import { Observable, catchError, finalize, shareReplay, switchMap, throwError } from 'rxjs';

interface RefreshResponse {
  accessToken: string;
}

export interface AuthRefreshOptions {
  refreshUrl: string;
  shouldRefresh(request: HttpRequest<unknown>): boolean;
  onTokenRefreshed?(accessToken: string): void;
  onRefreshFailure?(): void;
}

let refreshRequest: Observable<RefreshResponse> | null = null;

function refresh(http: HttpClient, refreshUrl: string): Observable<RefreshResponse> {
  if (!refreshRequest) {
    refreshRequest = http
      .post<RefreshResponse>(
        refreshUrl,
        {},
        { withCredentials: true, headers: { 'X-Refresh-Request': '1' } },
      )
      .pipe(
        finalize(() => (refreshRequest = null)),
        shareReplay({ bufferSize: 1, refCount: false }),
      );
  }
  return refreshRequest;
}

export function refreshAfterUnauthorized(
  request: HttpRequest<unknown>,
  next: HttpHandlerFn,
  http: HttpClient,
  options: AuthRefreshOptions,
): Observable<HttpEvent<unknown>> {
  if (request.url.includes('/api/auth/')) return next(request);

  return next(request).pipe(
    catchError((error: unknown) => {
      if (
        !(error instanceof HttpErrorResponse) ||
        error.status !== 401 ||
        !options.shouldRefresh(request)
      ) {
        return throwError(() => error);
      }

      const retriedRequest = refresh(http, options.refreshUrl).pipe(
        switchMap(({ accessToken }) => {
          options.onTokenRefreshed?.(accessToken);
          return next(request.clone({ setHeaders: { Authorization: `Bearer ${accessToken}` } }));
        }),
      );

      return options.onRefreshFailure
        ? retriedRequest.pipe(
            catchError((refreshError: unknown) => {
              options.onRefreshFailure?.();
              return throwError(() => refreshError);
            }),
          )
        : retriedRequest;
    }),
  );
}
