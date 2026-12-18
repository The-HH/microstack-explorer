import { formatAppLocalDateTime } from './date-time';

export type AccessStatus = 'UPCOMING' | 'ACTIVE' | 'EXPIRED';

export function formatAccessDateTime(value: string): string {
  return formatAppLocalDateTime(value);
}

export function accessStatusLabel(status: AccessStatus): string {
  return status === 'UPCOMING' ? 'Tulemas' : status === 'EXPIRED' ? 'Aegunud' : 'Aktiivne';
}

export function toAccessApiDateTime(value: string): string {
  return value.length === 16 ? `${value}:00` : value;
}
