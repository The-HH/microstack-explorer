import { HttpClient, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { refreshAfterUnauthorized } from '../../../shared/auth-refresh';
import { MfeAuthSession } from '../../../shared/mfe-auth-session';
import { environment } from '../environments/environment';

export const refreshOnUnauthorized: HttpInterceptorFn = (request, next) => {
  const http = inject(HttpClient);
  const session = inject(MfeAuthSession);
  return refreshAfterUnauthorized(request, next, http, {
    refreshUrl: `${environment.accessApiBaseUrl}/auth/refresh`,
    shouldRefresh: (originalRequest) =>
      Boolean(session.token()) && originalRequest.headers.has('Authorization'),
    onTokenRefreshed: (accessToken) => session.token.set(accessToken),
    onRefreshFailure: () => session.token.set(''),
  });
};
