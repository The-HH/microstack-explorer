import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  accessStatusLabel,
  formatAccessDateTime,
  toAccessApiDateTime,
} from '../../../shared/access-format';
import { AUTH_CHANNEL, isShellAuthResponse, requestMfeToken } from '../../../shared/mfe-auth';

describe('shared MFE authentication protocol', () => {
  const expectedOrigin = 'http://localhost:4200';
  const allowedOrigins = [expectedOrigin, 'http://127.0.0.1:4200'];
  const opener = { postMessage: vi.fn() } as unknown as WindowProxy;

  afterEach(() => vi.clearAllMocks());

  it('sends the expected token request to the opener', () => {
    requestMfeToken(opener, 'courses');

    expect(opener.postMessage).toHaveBeenCalledWith(
      { channel: AUTH_CHANNEL, type: 'request', featureKey: 'courses' },
      '*',
    );
  });

  it('accepts only well-formed responses from the expected shell and origin', () => {
    const createEvent = (data: unknown, source: WindowProxy = opener, origin = expectedOrigin) =>
      new MessageEvent('message', { data, source, origin });
    const tokenResponse = {
      channel: AUTH_CHANNEL,
      type: 'token',
      featureKey: 'electricity',
      accessToken: 'access-token',
    };
    const errorResponse = {
      channel: AUTH_CHANNEL,
      type: 'error',
      featureKey: 'electricity',
      status: 403,
    };

    expect(
      isShellAuthResponse(createEvent(tokenResponse), opener, allowedOrigins, 'electricity'),
    ).toBe(true);
    expect(
      isShellAuthResponse(createEvent(errorResponse), opener, allowedOrigins, 'electricity'),
    ).toBe(true);
    expect(
      isShellAuthResponse(
        createEvent(tokenResponse, {} as WindowProxy),
        opener,
        allowedOrigins,
        'electricity',
      ),
    ).toBe(false);
    expect(
      isShellAuthResponse(
        createEvent(tokenResponse, opener, 'https://untrusted.example'),
        opener,
        allowedOrigins,
        'electricity',
      ),
    ).toBe(false);
    expect(
      isShellAuthResponse(
        createEvent({ ...tokenResponse, featureKey: 'courses' }),
        opener,
        allowedOrigins,
        'electricity',
      ),
    ).toBe(false);
    expect(
      isShellAuthResponse(
        createEvent({ ...tokenResponse, accessToken: undefined }),
        opener,
        allowedOrigins,
        'electricity',
      ),
    ).toBe(false);
    expect(
      isShellAuthResponse(
        createEvent({ ...errorResponse, status: '403' }),
        opener,
        allowedOrigins,
        'electricity',
      ),
    ).toBe(false);
  });
});

describe('shared access date and status formatting', () => {
  it('keeps the entered Tallinn clock time when formatting and serializing it', () => {
    expect(formatAccessDateTime('2026-01-01T12:30:00')).toContain('12:30');
    expect(toAccessApiDateTime('2026-01-01T12:30')).toBe('2026-01-01T12:30:00');
    expect(toAccessApiDateTime('2026-01-01T12:30:45')).toBe('2026-01-01T12:30:45');
  });

  it('labels each access status for users', () => {
    expect((['UPCOMING', 'ACTIVE', 'EXPIRED'] as const).map(accessStatusLabel)).toEqual([
      'Tulemas',
      'Aktiivne',
      'Aegunud',
    ]);
  });
});
