import { AsyncPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { BehaviorSubject, switchMap } from 'rxjs';
import { LoadingService } from '../services/loading.service';
import { AccountsService } from '../services/accounts.service';

@Component({
  imports: [AsyncPipe, DatePipe, DecimalPipe],
  selector: 'app-accounts',
  styleUrl: './accounts.css',
  templateUrl: './accounts.html',
})
export class Accounts {
  private readonly accountsService = inject(AccountsService);
  protected readonly loading = inject(LoadingService);

  private readonly refresh$ = new BehaviorSubject<void>(undefined);
  protected readonly result$ = this.refresh$.pipe(switchMap(() => this.accountsService.loadAccounts()));

  protected reload(): void {
    this.refresh$.next();
  }
}
