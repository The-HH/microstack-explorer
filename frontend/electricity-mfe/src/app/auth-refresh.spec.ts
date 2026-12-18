import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpErrorResponse } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { MfeAuthSession } from '../../../shared/mfe-auth-session';
import { refreshOnUnauthorized } from './auth-refresh';
import { environment } from '../environments/environment';

describe('refreshOnUnauthorized', () => {
  let http: HttpClient;
  let httpTesting: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([refreshOnUnauthorized])),
        provideHttpClientTesting(),
      ],
    });
    TestBed.inject(MfeAuthSession).token.set('expired-token');
    http = TestBed.inject(HttpClient);
    httpTesting = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpTesting.verify());

  it('refreshes an authenticated request once and retries it with the new token', async () => {
    const result = firstValueFrom(
      http.get<{ value: string }>(`${environment.electricityApiBaseUrl}/electricity`, {
        headers: { Authorization: 'Bearer expired-token' },
      }),
    );

    httpTesting.expectOne(`${environment.electricityApiBaseUrl}/electricity`).flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });
    const refresh = httpTesting.expectOne(`${environment.accessApiBaseUrl}/auth/refresh`);
    expect(refresh.request.withCredentials).toBe(true);
    expect(refresh.request.headers.get('X-Refresh-Request')).toBe('1');
    refresh.flush({ accessToken: 'fresh-token' });

    const retry = httpTesting.expectOne(`${environment.electricityApiBaseUrl}/electricity`);
    expect(retry.request.headers.get('Authorization')).toBe('Bearer fresh-token');
    retry.flush({ value: 'available' });

    await expect(result).resolves.toEqual({ value: 'available' });
  });

  it('does not attempt refresh for an unauthorized request without a bearer token', async () => {
    const result = firstValueFrom(
      http.get(`${environment.electricityApiBaseUrl}/electricity`),
    ).catch((error: unknown) => error);

    httpTesting.expectOne(`${environment.electricityApiBaseUrl}/electricity`).flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });

    expect(await result).toBeInstanceOf(HttpErrorResponse);
    httpTesting.expectNone(`${environment.accessApiBaseUrl}/auth/refresh`);
  });
});
