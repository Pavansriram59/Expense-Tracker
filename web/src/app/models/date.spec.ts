import { formatIstDate, formatIstDateTime, formatIstIsoDate, formatMonthLabel, istCurrentMonth, istToday } from './date';

describe('IST date display helpers', () => {
  it('converts UTC timestamps across midnight into IST dates without timezone labels', () => {
    const raw = '2026-12-30T19:00:00Z';
    expect(formatIstIsoDate(raw)).toBe('2026-12-31');
    expect(formatIstDate(raw)).toBe('31 Dec 2026');
    const formattedDateTime = formatIstDateTime(raw);
    expect(formattedDateTime).toContain('31 Dec 2026');
    expect(formattedDateTime).toMatch(/12:30\s*am/i);
    expect(formattedDateTime).not.toMatch(/UTC|IST/i);
  });

  it('preserves date-only calendar values without shifting them', () => {
    expect(formatIstIsoDate('2026-12-25')).toBe('2026-12-25');
    expect(formatIstDate('2026-12-25')).toBe('25 Dec 2026');
  });

  it('computes IST current date, month, and statement labels accurately', () => {
    const lateUtc = new Date('2026-12-31T20:00:00Z');
    expect(istToday(lateUtc)).toBe('2027-01-01');
    expect(istCurrentMonth(lateUtc)).toBe('2027-01');
    expect(formatMonthLabel('2026-12')).toBe('December 2026');
    expect(formatMonthLabel('2026-12', true)).toBe('Dec');
  });
});
