import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { environment } from '../environments/environment';
import { App } from './app';

describe('Electricity MFE', () => {
  let fixture: ComponentFixture<App>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(App);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('does not render electricity and leaves when its global flag is disabled', () => {
    http
      .expectOne(`${environment.accessApiBaseUrl}/auth/session`)
      .flush({ accessToken: 'test-access-token' });
    const leaveDisabledFeature = vi.spyOn(
      fixture.componentInstance as unknown as { leaveDisabledFeature: () => void },
      'leaveDisabledFeature',
    );

    expect(fixture.nativeElement.querySelector('.mfe-shell')).toBeNull();
    http.expectOne(`${environment.accessApiBaseUrl}/users/me/features`).flush([]);
    fixture.detectChanges();

    expect(leaveDisabledFeature).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.querySelector('.mfe-shell')).toBeNull();
    http.expectNone(`${environment.electricityApiBaseUrl}/electricity`);
  });
});
