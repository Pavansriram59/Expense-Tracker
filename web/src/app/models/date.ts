/** Canonical display timezone for the user interface (India Standard Time). */
export const IST_TIME_ZONE = 'Asia/Kolkata';

const isoDatePattern = /^\d{4}-\d{2}-\d{2}$/;

/** Return the current calendar date (`YYYY-MM-DD`) in IST. */
export function istToday(now: Date = new Date()): string {
  return formatIstIsoDate(now);
}

/** Return the current calendar month (`YYYY-MM`) in IST. */
export function istCurrentMonth(now: Date = new Date()): string {
  return formatIstIsoDate(now).slice(0, 7);
}

/** Convert an ISO timestamp (or Date) to its `YYYY-MM-DD` calendar date in IST. */
export function formatIstIsoDate(value: string | Date): string {
  if (typeof value === 'string' && isoDatePattern.test(value)) return value;
  const date = typeof value === 'string' ? new Date(value) : value;
  if (Number.isNaN(date.getTime())) return typeof value === 'string' ? value.slice(0, 10) : '';
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: IST_TIME_ZONE, year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(date);
  const year = parts.find(part => part.type === 'year')?.value ?? '';
  const month = parts.find(part => part.type === 'month')?.value ?? '';
  const day = parts.find(part => part.type === 'day')?.value ?? '';
  return `${year}-${month}-${day}`;
}

/** Format a date or ISO timestamp as a readable date (e.g. `31 Dec 2026`) in IST. */
export function formatIstDate(value: string | Date | null | undefined, style: 'short' | 'medium' = 'medium'): string {
  if (!value) return '';
  const isDateOnly = typeof value === 'string' && isoDatePattern.test(value);
  const date = typeof value === 'string'
    ? new Date(isDateOnly ? value + 'T00:00:00Z' : value)
    : value;
  if (Number.isNaN(date.getTime())) return typeof value === 'string' ? value : '';
  return new Intl.DateTimeFormat('en-IN', {
    day: 'numeric',
    month: 'short',
    year: style === 'short' ? undefined : 'numeric',
    timeZone: IST_TIME_ZONE,
  }).format(date);
}

/** Format an ISO timestamp as date and 12-hour time in IST without a timezone suffix. */
export function formatIstDateTime(value: string | Date | null | undefined): string {
  if (!value) return '';
  const date = typeof value === 'string' ? new Date(value) : value;
  if (Number.isNaN(date.getTime())) return typeof value === 'string' ? value : '';
  return new Intl.DateTimeFormat('en-IN', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
    hour12: true,
    timeZone: IST_TIME_ZONE,
  }).format(date);
}

/** Format a `YYYY-MM` statement month without timezone drift. */
export function formatMonthLabel(month: string, short = false): string {
  return new Intl.DateTimeFormat('en-IN', {
    month: short ? 'short' : 'long',
    year: short ? undefined : 'numeric',
    timeZone: IST_TIME_ZONE,
  }).format(new Date(month + '-01T00:00:00Z'));
}
