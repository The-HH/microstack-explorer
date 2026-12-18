import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { EicAccessAdminComponent } from './eic-access-admin/eic-access-admin';
import { ConsumptionDashboard } from './consumption-dashboard/consumption-dashboard';
import { fromEvent, take, timeout } from 'rxjs';
import { filter, finalize } from 'rxjs/operators';
import { environment } from '../environments/environment';
import { isShellAuthResponse, requestMfeToken } from '../../../shared/mfe-auth';
import { MfeAuthSession } from '../../../shared/mfe-auth-session';
import type { FeatureKey } from '../../../shared/mfe-auth';

const FEATURE_KEY: FeatureKey = 'electricity';
const API_URL = `${environment.electricityApiBaseUrl}/electricity`;

@Component({
  imports: [EicAccessAdminComponent, ConsumptionDashboard, RouterOutlet],
  selector: 'app-root',
  templateUrl: './app.html',
})
export class App implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly session = inject(MfeAuthSession);
  protected readonly loading = signal(true);
  protected readonly results = signal<string[]>([]);
  protected readonly selectedEic = signal('');
  protected readonly error = signal('');
  protected readonly featureCheckComplete = signal(false);
  protected readonly accessToken = this.session.token;
  protected readonly loggingOut = signal(false);
  protected readonly shellOrigin = environment.shellOrigin;

  protected returnToShell(event: Event): void {
    event.preventDefault();
    if (window.opener && !window.opener.closed) {
      window.opener.focus();
      window.close();
      return;
    }
    window.location.href = this.shellOrigin;
  }

  protected logout(): void {
    if (this.loggingOut()) return;
    this.loggingOut.set(true);
    this.http
      .post(
        `${environment.accessApiBaseUrl}/auth/logout`,
        {},
        { withCredentials: true, headers: { 'X-Refresh-Request': '1' } },
      )
      .subscribe({
        next: () => (window.location.href = `${this.shellOrigin}?loggedOut=1`),
        error: () => {
          this.loggingOut.set(false);
          this.error.set('Väljalogimine ebaõnnestus. Proovi uuesti.');
        },
      });
  }

  protected selectEic(eic: string): void {
    this.selectedEic.set(eic);
  }

  ngOnInit(): void {
    const opener = window.opener;
    if (!opener) {
      this.restoreSession();
      return;
    }

    fromEvent<MessageEvent<unknown>>(window, 'message')
      .pipe(
        filter((event) =>
          isShellAuthResponse(event, opener, environment.shellOrigins, FEATURE_KEY),
        ),
        take(1),
        timeout({ first: 10000 }),
      )
      .subscribe({
        next: (event) => {
          const message = event.data;
          if (message.type === 'error') {
            if (message.code === 'FEATURE_DISABLED') {
              this.leaveDisabledFeature();
              return;
            }
            this.featureCheckComplete.set(true);
            this.loading.set(false);
            this.error.set(this.errorForStatus(message.status ?? 0));
            return;
          }
          const accessToken = message.accessToken ?? '';
          this.accessToken.set(accessToken);
          this.verifyFeatureAndLoad(accessToken);
        },
        error: () => {
          this.featureCheckComplete.set(true);
          this.loading.set(false);
          this.error.set(
            'Shelli autentimissessioonile ei saadud vastust. Ava vaade shellist uuesti.',
          );
        },
      });

    requestMfeToken(opener, FEATURE_KEY);
  }

  private restoreSession(): void {
    this.http
      .post<{ accessToken: string } | null>(
        `${environment.accessApiBaseUrl}/auth/session`,
        {},
        { withCredentials: true, headers: { 'X-Refresh-Request': '1' } },
      )
      .pipe(take(1))
      .subscribe({
        next: (response) => {
          if (!response?.accessToken) {
            this.featureCheckComplete.set(true);
            this.loading.set(false);
            this.error.set('Sisselogimine aegus. Mine shelli ja logi uuesti sisse.');
            return;
          }
          const { accessToken } = response;
          this.accessToken.set(accessToken);
          this.verifyFeatureAndLoad(accessToken);
        },
        error: (error: unknown) => {
          this.featureCheckComplete.set(true);
          this.loading.set(false);
          this.error.set(this.messageForError(error));
        },
      });
  }

  private loadElectricity(accessToken: string): void {
    const headers = new HttpHeaders({ Authorization: `Bearer ${accessToken}` });
    this.http
      .get<string[]>(API_URL, { headers })
      .pipe(
        take(1),
        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: (eics) => {
          this.results.set(eics);
          if (eics.length && !eics.includes(this.selectedEic())) this.selectedEic.set(eics[0]);
        },
        error: (error: unknown) => this.error.set(this.messageForError(error)),
      });
  }

  private verifyFeatureAndLoad(accessToken: string): void {
    const headers = new HttpHeaders({ Authorization: `Bearer ${accessToken}` });
    this.http
      .get<string[]>(`${environment.accessApiBaseUrl}/users/me/features`, { headers })
      .pipe(take(1))
      .subscribe({
        next: (features) => {
          if (!features.includes(FEATURE_KEY)) {
            this.leaveDisabledFeature();
            return;
          }
          this.featureCheckComplete.set(true);
          this.loadElectricity(accessToken);
        },
        error: (error: unknown) => {
          this.featureCheckComplete.set(true);
          this.loading.set(false);
          this.error.set(this.messageForError(error));
        },
      });
  }

  private leaveDisabledFeature(): void {
    const opener = window.opener;
    if (opener && !opener.closed) {
      opener.focus();
      window.close();
      return;
    }
    window.location.replace(this.shellOrigin);
  }

  private messageForError(error: unknown): string {
    if (error instanceof HttpErrorResponse) return this.errorForStatus(error.status);
    return 'Elektriandmete päring ebaõnnestus.';
  }

  private errorForStatus(status: number): string {
    if (status === 401) return 'Sisselogimine on aegunud. Mine shelli ja logi uuesti sisse.';
    if (status === 403) return 'Sul puudub ligipääs elektriandmetele.';
    if (status === 0 || status >= 500) {
      return 'Elektriandmete teenusega ei saadud ühendust. Proovi hiljem uuesti.';
    }
    return `Elektriandmete päring ebaõnnestus (HTTP ${status}).`;
  }
}
