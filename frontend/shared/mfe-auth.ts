export const AUTH_CHANNEL = 'microstack-auth';

export type FeatureKey = 'electricity' | 'courses' | 'garfield';

export interface MfeAuthRequest {
  channel: typeof AUTH_CHANNEL;
  type: 'request';
  featureKey: FeatureKey;
}

export type MfeAuthResponse =
  | {
      channel: typeof AUTH_CHANNEL;
      type: 'token';
      featureKey: FeatureKey;
      accessToken: string;
    }
  | {
      channel: typeof AUTH_CHANNEL;
      type: 'error';
      featureKey: FeatureKey;
      status: number;
      code?: 'FEATURE_DISABLED';
    };

export function requestMfeToken(opener: WindowProxy, featureKey: FeatureKey): void {
  const message: MfeAuthRequest = { channel: AUTH_CHANNEL, type: 'request', featureKey };
  opener.postMessage(message, '*');
}

export function isShellAuthResponse(
  event: MessageEvent<unknown>,
  opener: WindowProxy,
  allowedOrigins: readonly string[],
  featureKey: FeatureKey,
): event is MessageEvent<MfeAuthResponse> {
  if (event.source !== opener || !allowedOrigins.includes(event.origin)) return false;

  const message = event.data as Partial<MfeAuthResponse> | null;
  return (
    message?.channel === AUTH_CHANNEL &&
    message.featureKey === featureKey &&
    ((message.type === 'token' && typeof message.accessToken === 'string') ||
      (message.type === 'error' &&
        typeof message.status === 'number' &&
        (message.code === undefined || message.code === 'FEATURE_DISABLED')))
  );
}
