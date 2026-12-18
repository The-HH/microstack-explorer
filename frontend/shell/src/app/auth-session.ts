import { HttpClient, HttpInterceptorFn } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { refreshAfterUnauthorized } from '../../../shared/auth-refresh';
import { environment } from '../environments/environment';

@Injectable({ providedIn: 'root' })
export class AuthSession {
  readonly token = signal<string | null>(null);
}

export const refreshOnUnauthorized: HttpInterceptorFn = (request, next) => {
  const session = inject(AuthSession);
  const http = inject(HttpClient);
  return refreshAfterUnauthorized(request, next, http, {
    refreshUrl: `${environment.accessApiBaseUrl}/auth/refresh`,
    shouldRefresh: () => Boolean(session.token()),
    onTokenRefreshed: (accessToken) => session.token.set(accessToken),
    onRefreshFailure: () => session.token.set(null),
  });
};
