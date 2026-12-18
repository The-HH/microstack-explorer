import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { environment } from '../environments/environment';
import { App } from './app';

describe('Courses MFE', () => {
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

  function restoreSessionAndCourseList(courseIds: string[] | null, errorStatus?: number): void {
    http
      .expectOne(`${environment.accessApiBaseUrl}/auth/session`)
      .flush({ accessToken: 'test-access-token' });

    http.expectOne(`${environment.accessApiBaseUrl}/users/me/features`).flush(['courses']);

    const list = http.expectOne(`${environment.coursesApiBaseUrl}/courses`);
    if (errorStatus) {
      list.flush({}, { status: errorStatus, statusText: 'Service Unavailable' });
    } else {
      list.flush(courseIds);
      if (courseIds?.length) {
        http
          .expectOne(`${environment.coursesApiBaseUrl}/courses/${courseIds[0]}`)
          .flush({ courseId: courseIds[0], message: 'Java algkursus' });
      }
    }

    fixture.detectChanges();
    http.expectOne(`${environment.accessApiBaseUrl}/users/me`).flush({ role: 'USER' });
    fixture.detectChanges();
  }

  it('displays the assigned course returned by the course service', () => {
    restoreSessionAndCourseList(['JAVA-101']);

    expect(fixture.nativeElement.textContent).toContain('JAVA-101');
    expect(fixture.nativeElement.textContent).toContain('Java algkursus');
    expect(fixture.nativeElement.querySelector('[role="alert"]')).toBeNull();
  });

  it('shows an empty state when the user has no assigned courses', () => {
    restoreSessionAndCourseList([]);

    expect(fixture.nativeElement.textContent).toContain('Sulle pole veel kursusi');
    expect(fixture.nativeElement.querySelector('[role="alert"]')).toBeNull();
  });

  it('shows a service error when the course list cannot be loaded', () => {
    restoreSessionAndCourseList(null, 503);

    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain(
      'Kursuste teenusega ei saadud',
    );
  });

  it('does not render the courses app and leaves when the global flag is disabled', () => {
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
    http.expectNone(`${environment.coursesApiBaseUrl}/courses`);
  });
});
