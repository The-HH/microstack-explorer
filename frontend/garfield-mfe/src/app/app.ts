import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { map, of, switchMap } from 'rxjs';
import { environment } from '../environments/environment';

interface SessionResponse {
  accessToken: string;
}

interface FeatureFlagResult {
  authenticated: boolean;
  allowed: boolean;
}

@Component({
  selector: 'app-root',
  templateUrl: './app.html',
})
export class App implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly accessApiUrl = environment.accessApiBaseUrl;

  protected readonly loading = signal(true);
  protected readonly authorized = signal(false);
  protected readonly isGif = signal(false);
  protected readonly error = signal('');
  protected readonly loggingOut = signal(false);
  protected readonly shellOrigin = environment.shellOrigin;
  protected readonly imageSource = computed(() =>
    this.isGif()
      ? 'assets/Garfield Playing the Drums.gif'
      : 'assets/Garfield Playing the Drums.jpg',
  );

  ngOnInit(): void {
    this.http
      .post<SessionResponse | null>(
        `${this.accessApiUrl}/auth/session`,
        {},
        { withCredentials: true, headers: { 'X-Refresh-Request': '1' } },
      )
      .pipe(
        switchMap((session) => {
          if (!session?.accessToken) return of({ authenticated: false, allowed: false });
          const headers = new HttpHeaders({ Authorization: `Bearer ${session.accessToken}` });
          return this.http
            .get<string[]>(`${this.accessApiUrl}/users/me/features`, { headers })
            .pipe(
              map((features): FeatureFlagResult => ({
                authenticated: true,
                allowed: features.includes('garfield'),
              })),
            );
        }),
      )
      .subscribe({
        next: ({ authenticated, allowed }) => {
          this.loading.set(false);
          if (!authenticated) {
            this.error.set('Logi töölauale sisse ja ava see vaade uuesti.');
          } else if (allowed) this.authorized.set(true);
          else this.error.set('See mikrofrontend on praegu välja lülitatud.');
        },
        error: () => {
          this.loading.set(false);
          this.error.set('Seanssi ei saanud taastada. Logi töölauale sisse ja ava vaade uuesti.');
        },
      });
  }

  protected toggleImage(): void {
    this.isGif.update((isGif) => !isGif);
  }

  protected logout(): void {
    if (this.loggingOut()) return;
    this.loggingOut.set(true);
    this.http
      .post(
        `${this.accessApiUrl}/auth/logout`,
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
}
