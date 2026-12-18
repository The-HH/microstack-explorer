import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  type TestRequest,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { FeatureFlagAdminComponent } from './feature-flag-admin';
import { environment } from '../../environments/environment';

describe('FeatureFlagAdminComponent', () => {
  let fixture: ComponentFixture<FeatureFlagAdminComponent>;
  let http: HttpTestingController;
  let featureFlagsRequest: TestRequest;
  const flags = [
    { featureKey: 'electricity', enabled: true },
    { featureKey: 'courses', enabled: true },
    { featureKey: 'garfield', enabled: false },
  ];

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [FeatureFlagAdminComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(FeatureFlagAdminComponent);
    fixture.componentRef.setInput('accessToken', 'admin-token');
    fixture.componentRef.setInput('active', true);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(`${environment.accessApiBaseUrl}/users/me`).flush({ role: 'SUPER_ADMIN' });
    featureFlagsRequest = http.expectOne(`${environment.accessApiBaseUrl}/features`);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('loads global MFE flags and shows a loading state', () => {
    expect(fixture.nativeElement.textContent).toContain('Laadin mikrofrontendide olekuid');

    featureFlagsRequest.flush(flags);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Elektriandmed');
    expect(fixture.nativeElement.textContent).toContain('Kursused');
    expect(fixture.nativeElement.textContent).toContain('Drum and bass');
    expect(
      (fixture.nativeElement.querySelector('input[role="switch"]') as HTMLInputElement).checked,
    ).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Peidetud kõigi kasutajate eest');
  });

  it('saves a global flag immediately and emits the updated enabled list', () => {
    featureFlagsRequest.flush(flags);
    fixture.detectChanges();
    const emitted: string[][] = [];
    fixture.componentInstance.enabledFeaturesChanged.subscribe((keys) => emitted.push(keys));

    const courseSwitch = Array.from(
      fixture.nativeElement.querySelectorAll('input[role="switch"]'),
    ).find((element) =>
      (element as HTMLInputElement).parentElement?.textContent?.includes('Kursused'),
    ) as HTMLInputElement;
    courseSwitch.checked = false;
    courseSwitch.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    const update = http.expectOne(`${environment.accessApiBaseUrl}/features/courses`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.headers.get('Authorization')).toBe('Bearer admin-token');
    expect(update.request.body).toEqual({ enabled: false });
    update.flush({ featureKey: 'courses', enabled: false });
    fixture.detectChanges();

    expect(emitted).toEqual([['electricity']]);
    expect(fixture.nativeElement.textContent).toContain('Kursused lülitati välja.');
  });

  it('shows a loading error when global flags cannot be fetched', () => {
    featureFlagsRequest.flush('failure', { status: 500, statusText: 'Server error' });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain(
      'oleku laadimine või salvestamine ebaõnnestus',
    );
  });
});
