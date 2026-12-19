import { AsyncPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BehaviorSubject, switchMap } from 'rxjs';
import { CHANNEL_LABEL, STATUS_BADGE, STATUS_LABEL } from '../../shared-labels';
import { CreditRequestsService } from '../../services/credit-requests.service';
import { LoadingService } from '../../services/loading.service';

/** The credit requests of the signed-in customer, from every channel (web and Telegram). */
@Component({
  imports: [AsyncPipe, DatePipe, DecimalPipe, RouterLink],
  selector: 'app-my-requests',
  templateUrl: './my-requests.html',
})
export class MyRequests {
  private readonly requests = inject(CreditRequestsService);
  protected readonly loading = inject(LoadingService);

  protected readonly statusLabel = STATUS_LABEL;
  protected readonly statusBadge = STATUS_BADGE;
  protected readonly channelLabel = CHANNEL_LABEL;

  private readonly refresh$ = new BehaviorSubject<void>(undefined);
  protected readonly result$ = this.refresh$.pipe(switchMap(() => this.requests.mine()));

  protected reload(): void {
    this.refresh$.next();
  }
}
