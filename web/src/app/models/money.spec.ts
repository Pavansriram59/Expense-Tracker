import { equalShares, paise } from './money';

describe('demo ledger arithmetic', () => {
  it('preserves every paisa when sharing a payment three ways', () => {
    expect(equalShares(10000, 3)).toEqual([3334, 3333, 3333]);
  });

  it('parses fixed decimal values and rejects excess precision', () => {
    expect(paise('199.09')).toBe(19909);
    expect(paise('-17.5')).toBe(-1750);
    expect(paise('19.999')).toBeNaN();
  });
});
