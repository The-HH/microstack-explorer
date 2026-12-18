import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Component, inject, input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { of, switchMap } from 'rxjs';
import {
  AccessStatus,
  accessStatusLabel,
  formatAccessDateTime,
  toAccessApiDateTime,
} from '../../../../shared/access-format';
import { environment } from '../../environments/environment';

interface AdminUser {
  subject: string;
  username: string;
  role: string;
}

interface CurrentUser {
  role: string;
}

interface CourseGrant {
  id: number;
  courseId: string;
  validFrom: string;
  validUntil: string | null;
  status: AccessStatus;
}

@Component({
  imports: [FormsModule],
  selector: 'app-course-access-admin',
  styleUrl: './course-access-admin.css',
  templateUrl: './course-access-admin.html',
})
export class CourseAccessAdminComponent implements OnInit {
  readonly accessToken = input.required<string>();
  protected readonly isAdmin = signal(false);
  protected readonly adminUsers = signal<AdminUser[]>([]);
  protected readonly selectedSubject = signal('');
  protected readonly grants = signal<CourseGrant[]>([]);
  protected readonly courseId = signal('');
  protected readonly validFrom = signal('');
  protected readonly validUntil = signal('');
  protected readonly editingGrantId = signal<number | null>(null);
  protected readonly message = signal('');
  protected readonly saving = signal(false);
  protected readonly formatDateTime = formatAccessDateTime;
  protected readonly statusLabel = accessStatusLabel;

  private readonly http = inject(HttpClient);
  private readonly apiUrl = environment.coursesApiBaseUrl;
  private readonly accessApiUrl = environment.accessApiBaseUrl;

  ngOnInit(): void {
    this.http
      .get<CurrentUser>(`${this.accessApiUrl}/users/me`, { headers: this.headers() })
      .pipe(
        switchMap((user) => {
          if (user.role !== 'SUPER_ADMIN') return of([] as AdminUser[]);
          this.isAdmin.set(true);
          return this.http.get<AdminUser[]>(`${this.accessApiUrl}/admin/users`, {
            headers: this.headers(),
          });
        }),
      )
      .subscribe({
        next: (users) => this.adminUsers.set(users.filter((user) => user.role !== 'SUPER_ADMIN')),
        error: (error: { status?: number }) => this.setError(error.status),
      });
  }

  protected selectUser(subject: string): void {
    this.selectedSubject.set(subject);
    this.editingGrantId.set(null);
    this.message.set('');
    if (!subject) {
      this.grants.set([]);
      return;
    }
    this.http
      .get<CourseGrant[]>(`${this.apiUrl}/users/${encodeURIComponent(subject)}/course-access`, {
        headers: this.headers(),
      })
      .subscribe({
        next: (grants) => this.grants.set(grants),
        error: (error: { status?: number }) => this.setError(error.status),
      });
  }

  protected saveGrant(): void {
    const subject = this.selectedSubject();
    if (
      !subject ||
      !this.courseId().trim() ||
      !this.validFrom() ||
      (this.validUntil() && this.validUntil() <= this.validFrom()) ||
      this.saving()
    ) {
      this.message.set('Vali kasutaja ning sisesta kursuse ID ja kehtivuse algus.');
      return;
    }
    const body = {
      courseId: this.courseId(),
      validFrom: toAccessApiDateTime(this.validFrom()),
      validUntil: this.validUntil() ? toAccessApiDateTime(this.validUntil()) : null,
    };
    const url = `${this.apiUrl}/users/${encodeURIComponent(subject)}/course-access`;
    const request = this.editingGrantId()
      ? this.http.put<CourseGrant>(`${url}/${this.editingGrantId()}`, body, {
          headers: this.headers(),
        })
      : this.http.post<CourseGrant>(url, body, { headers: this.headers() });
    this.saving.set(true);
    request.subscribe({
      next: () => {
        this.message.set('Kursuseõigus salvestati.');
        this.editingGrantId.set(null);
        this.courseId.set('');
        this.validFrom.set('');
        this.validUntil.set('');
        this.saving.set(false);
        this.loadGrants();
      },
      error: (error: { status?: number }) => {
        this.saving.set(false);
        this.setError(error.status);
      },
    });
  }

  protected editGrant(grant: CourseGrant): void {
    this.editingGrantId.set(grant.id);
    this.courseId.set(grant.courseId);
    this.validFrom.set(grant.validFrom.slice(0, 16));
    this.validUntil.set(grant.validUntil?.slice(0, 16) ?? '');
  }

  protected deleteGrant(grant: CourseGrant): void {
    const subject = this.selectedSubject();
    if (!subject) return;
    this.http
      .delete(`${this.apiUrl}/users/${encodeURIComponent(subject)}/course-access/${grant.id}`, {
        headers: this.headers(),
      })
      .subscribe({
        next: () => {
          this.message.set('Kursuseõigus eemaldati.');
          this.loadGrants();
        },
        error: (error: { status?: number }) => this.setError(error.status),
      });
  }

  private loadGrants(): void {
    const subject = this.selectedSubject();
    if (!subject) return;
    this.http
      .get<CourseGrant[]>(`${this.apiUrl}/users/${encodeURIComponent(subject)}/course-access`, {
        headers: this.headers(),
      })
      .subscribe({
        next: (grants) => this.grants.set(grants),
        error: (error: { status?: number }) => this.setError(error.status),
      });
  }

  private headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.accessToken()}` });
  }

  private setError(status?: number): void {
    if (status === 401) this.message.set('Sisselogimine aegus. Ava vaade uuesti shellist.');
    else if (status === 403) this.message.set('Sul puudub administraatoriõigus.');
    else this.message.set('Kursuseõiguste haldamine ebaõnnestus. Kontrolli sisestatud andmeid.');
  }
}
