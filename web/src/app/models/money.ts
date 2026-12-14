/** Format integer paise as Indian rupees. */
export function inr(paise: number, currency = 'INR'): string {
  return new Intl.NumberFormat('en-IN', {
    style: 'currency', currency, maximumFractionDigits: 2, minimumFractionDigits: paise % 100 ? 2 : 0,
  }).format(paise / 100);
}

/** Parse up to two decimal places without floating-point rounding. */
export function paise(value: string): number {
  if (!/^-?\d{1,12}(\.\d{1,2})?$/.test(value)) return NaN;
  const [whole = '', decimal = ''] = value.replace(/^-/, '').split('.');
  return (Number(whole) * 100 + Number(decimal.padEnd(2, '0'))) * (value.startsWith('-') ? -1 : 1);
}

/** Use the local calendar for user-entered transaction dates. */
export function today(): string {
  const now = new Date();
  const local = new Date(now.getTime() - now.getTimezoneOffset() * 60_000);
  return local.toISOString().slice(0, 10);
}

/** Allocate remainder paise deterministically, without changing the gross payment. */
export function equalShares(total: number, people: number): number[] {
  return Array.from({ length: people }, (_, index) =>
    Math.floor(total / people) + Number(index < total % people),
  );
}

/** Format exact backend decimal strings without rounding an aggregate through Number. */
export function decimalCurrency(value: string, currency: string): string {
  const [whole = '0', fraction = '00'] = value.split('.');
  const digits = fraction.padEnd(2, '0');
  const negativeZero = whole === '-0';
  const formatter = new Intl.NumberFormat('en-IN', {
    style: 'currency', currency, minimumFractionDigits: digits === '00' ? 0 : 2,
    maximumFractionDigits: digits === '00' ? 0 : 2,
  });
  return formatter.formatToParts(negativeZero ? -1n : BigInt(whole)).map(part => {
    if (part.type === 'fraction') return digits;
    return negativeZero && part.type === 'integer' ? '0' : part.value;
  }).join('');
}
