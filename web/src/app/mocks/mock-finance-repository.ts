import { Injectable } from '@angular/core';
import { FinanceRepository } from '../core/finance-repository';
import { FinanceData } from '../models/finance';
import { demoData } from './fixtures';

/** Ephemeral synthetic ledger; no provider or network access. */
@Injectable()
export class MockFinanceRepository implements FinanceRepository {
  private data = demoData();
  read(): FinanceData { return this.data; }
  write(data: FinanceData): void { this.data = data; }
}
