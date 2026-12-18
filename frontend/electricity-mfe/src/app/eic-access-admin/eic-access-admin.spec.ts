import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import type { WritableSignal } from '@angular/core';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { EicAccessAdminComponent } from './eic-access-admin';
import { environment } from '../../environments/environment';

describe('EicAccessAdminComponent', () => {
  let fixture: ComponentFixture<EicAccessAdminComponent>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [EicAccessAdminComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(EicAccessAdminComponent);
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

  it('creates, updates, and revokes an EIC grant', () => {
    const component = fixture.componentInstance as unknown as {
      selectedSubject: WritableSignal<string>;
      eic: WritableSignal<string>;
      validFrom: WritableSignal<string>;
      validUntil: WritableSignal<string>;
      saveGrant: () => void;
      deleteGrant: (grant: { id: number }) => void;
      editGrant: (grant: {
        id: number;
        eic: string;
        validFrom: string;
        validUntil: string | null;
        status: 'ACTIVE';
      }) => void;
    };
    component.selectedSubject.set('user-1');
    component.eic.set('EIC-123');
    component.validFrom.set('2027-01-01T09:00');
    component.validUntil.set('');
    component.saveGrant();
    const create = http.expectOne(`${environment.electricityApiBaseUrl}/users/user-1/eic-access`);
    expect(create.request.method).toBe('POST');
    expect(create.request.headers.get('Authorization')).toBe('Bearer admin-token');
    expect(create.request.body).toEqual({
      eic: 'EIC-123',
      validFrom: '2027-01-01T09:00:00',
      validUntil: null,
    });
    create.flush({
      id: 8,
      eic: 'EIC-123',
      validFrom: '2027-01-01T09:00:00',
      validUntil: null,
      status: 'ACTIVE',
    });
    http.expectOne(`${environment.electricityApiBaseUrl}/users/user-1/eic-access`).flush([]);
    component.editGrant({
      id: 8,
      eic: 'EIC-123',
      validFrom: '2027-01-01T09:00:00',
      validUntil: null,
      status: 'ACTIVE',
    });
    component.eic.set('EIC-456');
    component.validUntil.set('2027-01-02T09:00');
    component.saveGrant();
    const update = http.expectOne(`${environment.electricityApiBaseUrl}/users/user-1/eic-access/8`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body.eic).toBe('EIC-456');
    expect(update.request.body.validUntil).toBe('2027-01-02T09:00:00');
    update.flush({
      id: 8,
      eic: 'EIC-456',
      validFrom: '2027-01-01T09:00:00',
      validUntil: '2027-01-02T09:00:00',
      status: 'ACTIVE',
    });
    http.expectOne(`${environment.electricityApiBaseUrl}/users/user-1/eic-access`).flush([]);

    component.deleteGrant({ id: 8 });
    const remove = http.expectOne(`${environment.electricityApiBaseUrl}/users/user-1/eic-access/8`);
    expect(remove.request.method).toBe('DELETE');
    expect(remove.request.headers.get('Authorization')).toBe('Bearer admin-token');
    remove.flush(null);
    http.expectOne(`${environment.electricityApiBaseUrl}/users/user-1/eic-access`).flush([]);
  });
});
