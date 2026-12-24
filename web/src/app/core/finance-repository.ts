import { InjectionToken } from '@angular/core';
import { FinanceData } from '../models/finance';

/** Frontend data boundary. Phase 5A uses a synchronous in-memory implementation. */
export interface FinanceRepository {
  read(): FinanceData;
  write(data: FinanceData): void;
}

export const FINANCE_REPOSITORY = new InjectionToken<FinanceRepository>('Finance repository');
