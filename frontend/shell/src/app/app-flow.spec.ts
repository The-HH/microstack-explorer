import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ComponentFixture } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './app';
import { AuthSession, refreshOnUnauthorized } from './auth-session';
import { environment } from '../environments/environment';
import { AUTH_CHANNEL } from '../../../shared/mfe-auth';

describe('shell login, MFE authorization, and logout flow', () => {
  let fixture: ComponentFixture<App>;
  let http: HttpTestingController;
  let session: AuthSession;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideHttpClient(withInterceptors([refreshOnUnauthorized])),
        provideHttpClientTesting(),
      ],
    });
    fixture = TestBed.createComponent(App);
    http = TestBed.inject(HttpTestingController);
    session = TestBed.inject(AuthSession);
    fixture.detectChanges();
    http.expectOne(`${environment.accessApiBaseUrl}/auth/session`).flush(null);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('filters cards and MFE tokens using global enabled flags', () => {
    const username = fixture.nativeElement.querySelector('#username') as HTMLInputElement;
    const password = fixture.nativeElement.querySelector('#password') as HTMLInputElement;
    username.value = 'helju';
    username.dispatchEvent(new Event('input'));
    password.value = 'secret';
    password.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('form') as HTMLFormElement).dispatchEvent(
      new Event('submit'),
    );

    const login = http.expectOne(`${environment.accessApiBaseUrl}/auth/token`);
    expect(login.request.body).toEqual({ username: 'helju', password: 'secret' });
    expect(login.request.withCredentials).toBe(true);
    login.flush({ accessToken: 'access-token' });

    const features = http.expectOne(`${environment.accessApiBaseUrl}/users/me/features`);
    expect(features.request.headers.get('Authorization')).toBe('Bearer access-token');
    features.flush(['electricity']);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[aria-label="Elektriandmed"]')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('[aria-label="Kursused"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('[aria-label="Drum and bass"]')).toBeNull();
    http.expectOne(`${environment.accessApiBaseUrl}/users/me`).flush({ role: 'USER' });

    const source = { closed: false, postMessage: vi.fn() } as unknown as Window;
    const request = (featureKey: string, origin: string) =>
      window.dispatchEvent(
        new MessageEvent('message', {
          data: { channel: AUTH_CHANNEL, type: 'request', featureKey },
          origin,
          source,
        }),
      );
    const electricityOrigin = new URL(environment.electricityMfe.url).origin;
    const coursesOrigin = new URL(environment.coursesMfe.url).origin;
    const garfieldOrigin = new URL(environment.garfieldMfe.url).origin;
    request('electricity', electricityOrigin);
    expect(source.postMessage).toHaveBeenLastCalledWith(
      expect.objectContaining({
        type: 'token',
        featureKey: 'electricity',
        accessToken: 'access-token',
      }),
      electricityOrigin,
    );
    request('courses', coursesOrigin);
    expect(source.postMessage).toHaveBeenLastCalledWith(
      expect.objectContaining({
        type: 'error',
        featureKey: 'courses',
        status: 403,
        code: 'FEATURE_DISABLED',
      }),
      coursesOrigin,
    );
    request('garfield', garfieldOrigin);
    expect(source.postMessage).toHaveBeenLastCalledWith(
      expect.objectContaining({
        type: 'error',
        featureKey: 'garfield',
        status: 403,
        code: 'FEATURE_DISABLED',
      }),
      garfieldOrigin,
    );

    fixture.nativeElement.querySelector('.topbar-logout').click();
    const logout = http.expectOne(`${environment.accessApiBaseUrl}/auth/logout`);
    expect(logout.request.withCredentials).toBe(true);
    expect(logout.request.headers.get('X-Refresh-Request')).toBe('1');
    logout.flush(null);
    expect(session.token()).toBeNull();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#username')).toBeTruthy();
  });

  it('updates desktop cards and blocks token requests after an admin disables an MFE', () => {
    const username = fixture.nativeElement.querySelector('#username') as HTMLInputElement;
    const password = fixture.nativeElement.querySelector('#password') as HTMLInputElement;
    username.value = 'admin';
    username.dispatchEvent(new Event('input'));
    password.value = 'secret';
    password.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('form') as HTMLFormElement).dispatchEvent(
      new Event('submit'),
    );

    http.expectOne(`${environment.accessApiBaseUrl}/auth/token`).flush({
      accessToken: 'admin-access-token',
    });
    http.expectOne(`${environment.accessApiBaseUrl}/users/me/features`).flush(['electricity']);
    fixture.detectChanges();
    http.expectOne(`${environment.accessApiBaseUrl}/users/me`).flush({ role: 'SUPER_ADMIN' });
    http.expectOne(`${environment.accessApiBaseUrl}/features`).flush([
      { featureKey: 'electricity', enabled: true },
      { featureKey: 'courses', enabled: true },
      { featureKey: 'garfield', enabled: true },
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[aria-label="Kursused"]')).toBeTruthy();

    const source = { closed: false, postMessage: vi.fn() } as unknown as Window;
    window.dispatchEvent(
      new MessageEvent('message', {
        data: { channel: AUTH_CHANNEL, type: 'request', featureKey: 'courses' },
        origin: new URL(environment.coursesMfe.url).origin,
        source,
      }),
    );
    expect(source.postMessage).toHaveBeenLastCalledWith(
      expect.objectContaining({
        type: 'error',
        featureKey: 'courses',
        status: 403,
        code: 'FEATURE_DISABLED',
      }),
      new URL(environment.coursesMfe.url).origin,
    );

    const accessNavigation = (
      Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLButtonElement[]
    ).find((button) => button.textContent.includes('Mikrofrontendid')) as HTMLButtonElement;
    accessNavigation.click();
    fixture.detectChanges();
    const courseSwitch = Array.from(
      fixture.nativeElement.querySelectorAll('input[role="switch"]'),
    ).find((element) =>
      (element as HTMLInputElement).parentElement?.textContent?.includes('Kursused'),
    ) as HTMLInputElement;
    courseSwitch.checked = false;
    courseSwitch.dispatchEvent(new Event('change'));

    const update = http.expectOne(`${environment.accessApiBaseUrl}/features/courses`);
    expect(update.request.body).toEqual({ enabled: false });
    update.flush({ featureKey: 'courses', enabled: false });
    fixture.detectChanges();

    const overviewNavigation = (
      Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLButtonElement[]
    ).find((button) => button.textContent.includes('Ülevaade')) as HTMLButtonElement;
    overviewNavigation.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[aria-label="Kursused"]')).toBeNull();

    window.dispatchEvent(
      new MessageEvent('message', {
        data: { channel: AUTH_CHANNEL, type: 'request', featureKey: 'courses' },
        origin: new URL(environment.coursesMfe.url).origin,
        source,
      }),
    );
    expect(source.postMessage).toHaveBeenLastCalledWith(
      expect.objectContaining({
        type: 'error',
        featureKey: 'courses',
        status: 403,
        code: 'FEATURE_DISABLED',
      }),
      new URL(environment.coursesMfe.url).origin,
    );
  });
});
