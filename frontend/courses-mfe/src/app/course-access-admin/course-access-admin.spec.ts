import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import type { WritableSignal } from '@angular/core';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { CourseAccessAdminComponent } from './course-access-admin';
import { environment } from '../../environments/environment';

describe('CourseAccessAdminComponent', () => {
  let fixture: ComponentFixture<CourseAccessAdminComponent>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [CourseAccessAdminComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(CourseAccessAdminComponent);
    fixture.componentRef.setInput('accessToken', 'admin-token');
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(`${environment.accessApiBaseUrl}/users/me`).flush({ role: 'SUPER_ADMIN' });
    http
      .expectOne(`${environment.accessApiBaseUrl}/admin/users`)
      .flush([{ subject: 'user-1', username: 'Kasutaja', role: 'USER' }]);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('creates, updates, and revokes a course grant', () => {
    const component = fixture.componentInstance as unknown as {
      selectedSubject: WritableSignal<string>;
      courseId: WritableSignal<string>;
      validFrom: WritableSignal<string>;
      validUntil: WritableSignal<string>;
      saveGrant: () => void;
      deleteGrant: (grant: { id: number }) => void;
      editGrant: (grant: {
        id: number;
        courseId: string;
        validFrom: string;
        validUntil: string | null;
        status: 'ACTIVE';
      }) => void;
    };
    component.selectedSubject.set('user-1');
    component.courseId.set('JAVA-101');
    component.validFrom.set('2027-01-01T09:00');
    component.validUntil.set('');
    component.saveGrant();
    const create = http.expectOne(`${environment.coursesApiBaseUrl}/users/user-1/course-access`);
    expect(create.request.method).toBe('POST');
    expect(create.request.headers.get('Authorization')).toBe('Bearer admin-token');
    expect(create.request.body).toEqual({
      courseId: 'JAVA-101',
      validFrom: '2027-01-01T09:00:00',
      validUntil: null,
    });
    create.flush({
      id: 9,
      courseId: 'JAVA-101',
      validFrom: '2027-01-01T09:00:00',
      validUntil: null,
      status: 'ACTIVE',
    });
    http.expectOne(`${environment.coursesApiBaseUrl}/users/user-1/course-access`).flush([]);
    component.editGrant({
      id: 9,
      courseId: 'JAVA-101',
      validFrom: '2027-01-01T09:00:00',
      validUntil: null,
      status: 'ACTIVE',
    });
    component.courseId.set('JAVA-201');
    component.validUntil.set('2027-01-02T09:00');
    component.saveGrant();
    const update = http.expectOne(`${environment.coursesApiBaseUrl}/users/user-1/course-access/9`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body.courseId).toBe('JAVA-201');
    expect(update.request.body.validUntil).toBe('2027-01-02T09:00:00');
    update.flush({
      id: 9,
      courseId: 'JAVA-201',
      validFrom: '2027-01-01T09:00:00',
      validUntil: '2027-01-02T09:00:00',
      status: 'ACTIVE',
    });
    http.expectOne(`${environment.coursesApiBaseUrl}/users/user-1/course-access`).flush([]);

    component.deleteGrant({ id: 9 });
    const remove = http.expectOne(`${environment.coursesApiBaseUrl}/users/user-1/course-access/9`);
    expect(remove.request.method).toBe('DELETE');
    expect(remove.request.headers.get('Authorization')).toBe('Bearer admin-token');
    remove.flush(null);
    http.expectOne(`${environment.coursesApiBaseUrl}/users/user-1/course-access`).flush([]);
  });
});
