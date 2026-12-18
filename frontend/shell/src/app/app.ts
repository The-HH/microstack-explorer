import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Component, computed, HostListener, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { FeatureFlagAdminComponent } from './feature-flag-admin/feature-flag-admin';
import { EMPTY, map, switchMap } from 'rxjs';
import { AuthSession } from './auth-session';
import { environment } from '../environments/environment';
import { AUTH_CHANNEL } from '../../../shared/mfe-auth';
import type { FeatureKey, MfeAuthRequest } from '../../../shared/mfe-auth';

interface FeatureApp {
  featureKey: FeatureKey;
  label: string;
  symbol: string;
  description: string;
  href: string;
  origins: readonly string[];
}

const registeredApps: readonly FeatureApp[] = [
  {
    featureKey: 'electricity',
    label: 'Elektriandmed',
    symbol: 'E',
    description: 'Vaata oma EIC-dega seotud elektriandmeid.',
    href: environment.electricityMfe.url,
    origins: environment.electricityMfe.origins,
  },
  {
    featureKey: 'courses',
    label: 'Kursused',
    symbol: 'K',
    description: 'Jätka sulle määratud kursuste ja õppesisuga.',
    href: environment.coursesMfe.url,
    origins: environment.coursesMfe.origins,
  },
  {
    featureKey: 'garfield',
    label: 'Drum and bass',
    symbol: 'D',
    description: 'Tee väike paus.',
    href: environment.garfieldMfe.url,
    origins: environment.garfieldMfe.origins,
  },
];

@Component({
  imports: [FeatureFlagAdminComponent, FormsModule],
  selector: 'app-root',
  templateUrl: './app.html',
})
export class App implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly session = inject(AuthSession);
  protected readonly username = signal('');
  protected readonly password = signal('');
  protected readonly token = this.session.token;
  protected readonly features = signal<string[]>([]);
  protected readonly enabledFeatures = signal<string[]>([]);
  protected readonly activeSection = signal<'overview' | 'access'>('overview');
  protected readonly isAdmin = signal(false);
  protected readonly loginPending = signal(false);
  protected readonly logoutPending = signal(false);
  protected readonly logoutError = signal('');
  protected readonly restoringSession = signal(true);
  protected readonly availableApps = computed(() => {
    const enabledFeatures = new Set(this.enabledFeatures());
    return registeredApps.filter((app) => enabledFeatures.has(app.featureKey));
  });
  protected readonly error = signal('');
  private readonly accessApiUrl = environment.accessApiBaseUrl;

  ngOnInit(): void {
    const currentUrl = new URL(window.location.href);
    if (currentUrl.searchParams.get('loggedOut') === '1') {
      currentUrl.searchParams.delete('loggedOut');
      window.history.replaceState(
        null,
        '',
        `${currentUrl.pathname}${currentUrl.search}${currentUrl.hash}`,
      );
      this.restoringSession.set(false);
      return;
    }

    this.http
      .post<{ accessToken: string } | null>(
        `${this.accessApiUrl}/auth/session`,
        {},
        { withCredentials: true, headers: { 'X-Refresh-Request': '1' } },
      )
      .pipe(
        switchMap((response) => {
          if (!response?.accessToken) return EMPTY;
          const { accessToken } = response;
          this.token.set(accessToken);
          const headers = new HttpHeaders({ Authorization: `Bearer ${accessToken}` });
          return this.http
            .get<string[]>(`${this.accessApiUrl}/users/me/features`, { headers })
            .pipe(map((features) => ({ features })));
        }),
      )
      .subscribe({
        next: ({ features }) => {
          this.features.set(features);
          this.enabledFeatures.set(features);
        },
        error: () => {
          this.token.set(null);
          this.features.set([]);
          this.enabledFeatures.set([]);
          this.restoringSession.set(false);
        },
        complete: () => this.restoringSession.set(false),
      });
  }

  @HostListener('window:message', ['$event'])
  protected handleMfeAuthRequest(event: MessageEvent<unknown>): void {
    if (!event.source || !('closed' in event.source)) return;

    const message = event.data as Partial<MfeAuthRequest> | null;
    if (
      !message ||
      message.channel !== AUTH_CHANNEL ||
      message.type !== 'request' ||
      (message.featureKey !== 'electricity' &&
        message.featureKey !== 'courses' &&
        message.featureKey !== 'garfield')
    ) {
      return;
    }

    const app = registeredApps.find(
      (candidate) =>
        candidate.featureKey === message.featureKey && candidate.origins.includes(event.origin),
    );
    if (!app) return;

    const accessToken = this.token();
    const response = !accessToken
      ? { channel: AUTH_CHANNEL, type: 'error', featureKey: app.featureKey, status: 401 }
      : !this.features().includes(app.featureKey)
        ? {
            channel: AUTH_CHANNEL,
            type: 'error',
            featureKey: app.featureKey,
            status: 403,
            code: 'FEATURE_DISABLED',
          }
        : !this.enabledFeatures().includes(app.featureKey)
          ? {
              channel: AUTH_CHANNEL,
              type: 'error',
              featureKey: app.featureKey,
              status: 403,
              code: 'FEATURE_DISABLED',
            }
          : { channel: AUTH_CHANNEL, type: 'token', featureKey: app.featureKey, accessToken };

    (event.source as Window).postMessage(response, event.origin);
  }

  protected login(): void {
    if (this.loginPending()) return;
    this.error.set('');
    this.loginPending.set(true);
    this.http
      .post<{ accessToken: string }>(
        `${this.accessApiUrl}/auth/token`,
        {
          username: this.username(),
          password: this.password(),
        },
        { withCredentials: true },
      )
      .pipe(
        switchMap(({ accessToken }) => {
          const headers = new HttpHeaders({ Authorization: `Bearer ${accessToken}` });
          return this.http
            .get<string[]>(`${this.accessApiUrl}/users/me/features`, { headers })
            .pipe(map((features) => ({ accessToken, features })));
        }),
      )
      .subscribe({
        next: ({ accessToken, features }) => {
          this.token.set(accessToken);
          this.features.set(features);
          this.enabledFeatures.set(features);
          this.activeSection.set('overview');
        },
        error: () => {
          this.loginPending.set(false);
          this.error.set('Sisselogimine ebaõnnestus. Kontrolli andmeid ja proovi uuesti.');
        },
        complete: () => this.loginPending.set(false),
      });
  }

  protected logout(): void {
    if (this.logoutPending()) return;
    this.logoutPending.set(true);
    this.logoutError.set('');
    this.http
      .post(
        `${this.accessApiUrl}/auth/logout`,
        {},
        { withCredentials: true, headers: { 'X-Refresh-Request': '1' } },
      )
      .subscribe({
        next: () => {
          this.token.set(null);
          this.features.set([]);
          this.enabledFeatures.set([]);
          this.isAdmin.set(false);
          this.activeSection.set('overview');
          this.password.set('');
          this.logoutPending.set(false);
        },
        error: () => {
          this.logoutPending.set(false);
          this.logoutError.set('Väljalogimine ebaõnnestus. Proovi uuesti.');
        },
      });
  }
}
