import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { firstValueFrom } from 'rxjs';
import { AuthSession, refreshOnUnauthorized } from './auth-session';
import { environment } from '../environments/environment';

describe('refreshOnUnauthorized', () => {
  let httpTesting: HttpTestingController;
  let session: AuthSession;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([refreshOnUnauthorized])),
        provideHttpClientTesting(),
      ],
    });
    httpTesting = TestBed.inject(HttpTestingController);
    session = TestBed.inject(AuthSession);
    session.token.set('expired-token');
  });

  afterEach(() => httpTesting.verify());

  it('refreshes a rejected request once and stores the new access token', async () => {
    const response = TestBed.inject(HttpClient).get<{ ok: boolean }>(
      `${environment.accessApiBaseUrl}/features`,
    );
    const result = firstValueFrom(response);

    httpTesting.expectOne(`${environment.accessApiBaseUrl}/features`).flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });
    const refresh = httpTesting.expectOne(`${environment.accessApiBaseUrl}/auth/refresh`);
    expect(refresh.request.withCredentials).toBe(true);
    expect(refresh.request.headers.get('X-Refresh-Request')).toBe('1');
    refresh.flush({ accessToken: 'fresh-token' });

    const retry = httpTesting.expectOne(`${environment.accessApiBaseUrl}/features`);
    expect(retry.request.headers.get('Authorization')).toBe('Bearer fresh-token');
    retry.flush({ ok: true });

    await expect(result).resolves.toEqual({ ok: true });
    expect(session.token()).toBe('fresh-token');
  });

  it('clears the session when refresh fails', async () => {
    const http = TestBed.inject(HttpClient);
    const outcome = firstValueFrom(http.get(`${environment.accessApiBaseUrl}/features`)).catch(
      (error: unknown) => error,
    );

    httpTesting.expectOne(`${environment.accessApiBaseUrl}/features`).flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });
    httpTesting.expectOne(`${environment.accessApiBaseUrl}/auth/refresh`).flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });

    expect(await outcome).toBeInstanceOf(HttpErrorResponse);
    expect(session.token()).toBeNull();
  });

  it('shares one refresh across simultaneous unauthorized requests', async () => {
    const http = TestBed.inject(HttpClient);
    const first = firstValueFrom(http.get(`${environment.accessApiBaseUrl}/features/one`));
    const second = firstValueFrom(http.get(`${environment.accessApiBaseUrl}/features/two`));

    httpTesting.expectOne(`${environment.accessApiBaseUrl}/features/one`).flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });
    httpTesting.expectOne(`${environment.accessApiBaseUrl}/features/two`).flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });

    const refresh = httpTesting.expectOne(`${environment.accessApiBaseUrl}/auth/refresh`);
    refresh.flush({ accessToken: 'fresh-token' });

    httpTesting.expectOne(`${environment.accessApiBaseUrl}/features/one`).flush({ ok: true });
    httpTesting.expectOne(`${environment.accessApiBaseUrl}/features/two`).flush({ ok: true });

    await expect(Promise.all([first, second])).resolves.toEqual([{ ok: true }, { ok: true }]);
  });
});
