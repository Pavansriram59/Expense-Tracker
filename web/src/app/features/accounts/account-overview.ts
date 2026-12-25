import { AccountKind } from '../../models/finance';
import { decimalCurrency } from '../../models/money';

/** Signed positions already supplied by the API or calculated by the demo store. */
export interface AccountPosition {
  amount: number;
  currency: string;
  kind: AccountKind;
  archived: boolean;
}

/** Summarize active accounts without mixing currencies or treating card credit as cash. */
export function summarizePositions(positions: readonly AccountPosition[]) {
  const totals = new Map<string, { assets: bigint | null; debt: bigint | null }>();
  for (const { amount, currency, kind, archived } of positions) {
    if (archived || (kind === 'Card' && amount >= 0)) continue;
    const total = totals.get(currency) ?? { assets: null, debt: null };
    const key = kind === 'Card' ? 'debt' : 'assets';
    total[key] = (total[key] ?? 0n) + BigInt(amount);
    totals.set(currency, total);
  }
  return [...totals.entries()].map(([currency, { assets, debt }]) => ({
    currency,
    assets: assets === null ? null : formatPosition(assets, currency),
    debt: debt === null ? null : formatPosition(debt, currency),
  }));
}

function formatPosition(amount: bigint, currency: string): string {
  const sign = amount < 0n ? '-' : '';
  const magnitude = amount < 0n ? -amount : amount;
  const decimal = sign + String(magnitude / 100n) + '.' + String(magnitude % 100n).padStart(2, '0');
  return decimalCurrency(decimal, currency);
}
