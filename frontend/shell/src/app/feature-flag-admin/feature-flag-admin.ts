import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Component, inject, input, OnInit, output, signal } from '@angular/core';
import { environment } from '../../environments/environment';
import type { FeatureKey } from '../../../../shared/mfe-auth';

interface FeatureFlag {
  featureKey: FeatureKey;
  enabled: boolean;
}

const featureNames: Record<FeatureKey, string> = {
  electricity: 'Elektriandmed',
  courses: 'Kursused',
  garfield: 'Drum and bass',
};

const featureOrder: readonly FeatureKey[] = ['electricity', 'courses', 'garfield'];

@Component({
  selector: 'app-feature-flag-admin',
  styleUrl: './feature-flag-admin.css',
  templateUrl: './feature-flag-admin.html',
})
export class FeatureFlagAdminComponent implements OnInit {
  readonly accessToken = input.required<string>();
  readonly active = input(false);
  readonly adminDetected = output<boolean>();
  readonly enabledFeaturesChanged = output<FeatureKey[]>();
  protected readonly isAdmin = signal(false);
  protected readonly featureFlags = signal<FeatureFlag[]>([]);
  protected readonly loading = signal(false);
  protected readonly savingFeature = signal<FeatureKey | null>(null);
  protected readonly errorMessage = signal('');
  protected readonly successMessage = signal('');

  protected featureName(featureKey: FeatureKey): string {
    return featureNames[featureKey];
  }

  private readonly http = inject(HttpClient);
  private readonly apiUrl = environment.accessApiBaseUrl;

  ngOnInit(): void {
    this.detectAdmin();
  }

  protected updateFeature(feature: FeatureFlag, event: Event): void {
    if (this.savingFeature()) return;
    const input = event.target as HTMLInputElement;
    const enabled = input.checked;
    this.errorMessage.set('');
    this.successMessage.set('');
    this.savingFeature.set(feature.featureKey);
    this.http
      .put<FeatureFlag>(
        `${this.apiUrl}/features/${feature.featureKey}`,
        { enabled },
        { headers: this.headers() },
      )
      .subscribe({
        next: (saved) => {
          const flags = this.featureFlags().map((flag) =>
            flag.featureKey === saved.featureKey ? saved : flag,
          );
          this.featureFlags.set(flags);
          this.enabledFeaturesChanged.emit(
            flags.filter((flag) => flag.enabled).map((flag) => flag.featureKey),
          );
          this.successMessage.set(
            `${featureNames[saved.featureKey]} lülitati ${saved.enabled ? 'sisse' : 'välja'}.`,
          );
          this.savingFeature.set(null);
        },
        error: (error: { status?: number }) => {
          input.checked = feature.enabled;
          this.savingFeature.set(null);
          this.errorMessage.set(this.errorFor(error.status));
        },
      });
  }

  private detectAdmin(): void {
    this.http
      .get<{ role: string }>(`${this.apiUrl}/users/me`, { headers: this.headers() })
      .subscribe({
        next: (user) => {
          if (user.role !== 'SUPER_ADMIN') {
            this.adminDetected.emit(false);
            return;
          }
          this.isAdmin.set(true);
          this.adminDetected.emit(true);
          this.loadFeatureFlags();
        },
        error: (error: { status?: number }) => {
          if (error.status === 403) this.adminDetected.emit(false);
          else this.errorMessage.set(this.errorFor(error.status));
        },
      });
  }

  private loadFeatureFlags(): void {
    this.loading.set(true);
    this.errorMessage.set('');
    this.http.get<FeatureFlag[]>(`${this.apiUrl}/features`, { headers: this.headers() }).subscribe({
      next: (flags) => {
        const flagsByKey = new Map(flags.map((flag) => [flag.featureKey, flag]));
        const orderedFlags = featureOrder
          .map((featureKey) => flagsByKey.get(featureKey))
          .filter((flag): flag is FeatureFlag => flag !== undefined);
        if (orderedFlags.length !== featureOrder.length) {
          this.loading.set(false);
          this.errorMessage.set('Access API ei tagastanud kõigi mikrofrontendide olekut.');
          return;
        }
        this.featureFlags.set(orderedFlags);
        this.enabledFeaturesChanged.emit(
          orderedFlags.filter((flag) => flag.enabled).map((flag) => flag.featureKey),
        );
        this.loading.set(false);
      },
      error: (error: { status?: number }) => {
        this.loading.set(false);
        this.errorMessage.set(this.errorFor(error.status));
      },
    });
  }

  private headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.accessToken()}` });
  }

  private errorFor(status?: number): string {
    if (status === 401) return 'Sisselogimine aegus. Logi uuesti sisse.';
    if (status === 403) return 'Selleks toiminguks puudub administraatoriõigus.';
    return 'Mikrofrontendide oleku laadimine või salvestamine ebaõnnestus. Proovi uuesti.';
  }
}
