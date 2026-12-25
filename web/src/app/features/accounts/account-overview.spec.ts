import { summarizePositions } from './account-overview';

describe('account overview', () => {
  it('separates debt and assets by currency without counting card credits or archived balances', () => {
    expect(summarizePositions([
      { kind: 'Bank', amount: 100_000, currency: 'INR', archived: false },
      { kind: 'Wallet', amount: 20_000, currency: 'INR', archived: false },
      { kind: 'Card', amount: -8_050, currency: 'INR', archived: false },
      { kind: 'Card', amount: 400, currency: 'INR', archived: false },
      { kind: 'Cash', amount: 10_000, currency: 'USD', archived: false },
      { kind: 'Bank', amount: 40_000, currency: 'USD', archived: true },
    ])).toEqual([
      { currency: 'INR', assets: '₹1,200', debt: '-₹80.50' },
      { currency: 'USD', assets: '$100', debt: null },
    ]);
  });

  it('retains paise when a currency aggregate exceeds the safe integer range', () => {
    const position = { kind: 'Bank', currency: 'INR', archived: false } as const;
    expect(summarizePositions([
      { ...position, amount: Number.MAX_SAFE_INTEGER },
      { ...position, amount: 10 },
    ])[0]?.assets).toBe('₹9,00,71,99,25,47,410.01');
  });
});
