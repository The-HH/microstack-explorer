import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { environment } from '../environments/environment';
import { App } from './app';

describe('Garfield MFE', () => {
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

  function authenticateWith(features: string[]): void {
    http
      .expectOne(`${environment.accessApiBaseUrl}/auth/session`)
      .flush({ accessToken: 'test-access-token' });
    http.expectOne(`${environment.accessApiBaseUrl}/users/me/features`).flush(features);
    fixture.detectChanges();
  }

  it('toggles between the JPG and GIF and updates the button label', () => {
    authenticateWith(['garfield']);

    const image = fixture.nativeElement.querySelector('img') as HTMLImageElement;
    const button = fixture.nativeElement.querySelector('button.toggle-button') as HTMLButtonElement;
    expect(image.getAttribute('src')).toBe('assets/Garfield Playing the Drums.jpg');
    expect(button.textContent.trim()).toBe('Mängi');

    button.click();
    fixture.detectChanges();
    expect(image.getAttribute('src')).toBe('assets/Garfield Playing the Drums.gif');
    expect(button.textContent.trim()).toBe('Puhka');

    button.click();
    fixture.detectChanges();
    expect(image.getAttribute('src')).toBe('assets/Garfield Playing the Drums.jpg');
    expect(button.textContent.trim()).toBe('Mängi');
  });

  it('does not show the image or toggle button without the Garfield feature', () => {
    authenticateWith(['electricity', 'courses']);

    expect(fixture.nativeElement.querySelector('img')).toBeNull();
    expect(fixture.nativeElement.querySelector('button.toggle-button')).toBeNull();
    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain(
      'mikrofrontend on praegu välja lülitatud',
    );
  });

  it('asks the user to sign in again when no session can be restored', () => {
    http.expectOne(`${environment.accessApiBaseUrl}/auth/session`).flush(null);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain(
      'Logi töölauale sisse',
    );
    expect(fixture.nativeElement.querySelector('img')).toBeNull();
  });

  it('shows a recovery message when the feature authorization request fails', () => {
    http
      .expectOne(`${environment.accessApiBaseUrl}/auth/session`)
      .flush({ accessToken: 'test-access-token' });
    http
      .expectOne(`${environment.accessApiBaseUrl}/users/me/features`)
      .flush({}, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain(
      'Seanssi ei saanud taastada',
    );
    expect(fixture.nativeElement.querySelector('img')).toBeNull();
  });
});
