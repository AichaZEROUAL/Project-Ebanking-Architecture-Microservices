import { AsyncPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { BehaviorSubject, switchMap } from 'rxjs';
import { CreditStats } from '../../model/credit.model';
import { CreditRequestsService } from '../../services/credit-requests.service';
import { LoadingService } from '../../services/loading.service';
import { CHANNEL_LABEL } from '../../shared-labels';
import { formatDuration } from '../../shared-format';

interface Period {
  from?: string;
  to?: string;
}

/** The advisor's dashboard: requests by status, average decision delay, with a filter on the filing date. */
@Component({
  imports: [AsyncPipe, FormsModule],
  selector: 'app-dashboard',
  templateUrl: './dashboard.html',
})
export class Dashboard {
  private readonly requests = inject(CreditRequestsService);
  protected readonly loading = inject(LoadingService);

  protected readonly channelLabel = CHANNEL_LABEL;
  protected readonly channels = ['ANGULAR', 'TELEGRAM'] as const;
  protected readonly formatDuration = formatDuration;

  // yyyy-MM-dd values of the two <input type="date">
  protected from = '';
  protected to = '';
  protected readonly periodError = signal<string | null>(null);

  private readonly period$ = new BehaviorSubject<Period>({});
  protected readonly result$ = this.period$.pipe(switchMap((p) => this.requests.stats(p.from, p.to)));

  protected apply(): void {
    if (this.from && this.to && this.from > this.to) {
      this.periodError.set('La date de début doit être antérieure ou égale à la date de fin.');
      return;   // nothing is asked to the server for an impossible period
    }
    this.periodError.set(null);
    this.period$.next({ from: this.from || undefined, to: this.to || undefined });
  }

  protected reset(): void {
    this.from = '';
    this.to = '';
    this.periodError.set(null);
    this.period$.next({});
  }

  protected refresh(): void {
    this.period$.next(this.period$.value);
  }

  /** Share of one status in the total, for the bar (0 when there is no request). */
  protected share(stats: CreditStats, count: number): number {
    return stats.total === 0 ? 0 : Math.round((count * 1000) / stats.total) / 10;
  }

  /**
   * "du 21/12/2026 jusqu'au 21/12/2026", written from the dates the user chose (not from the instants returned by
   * the server, which a browser in another time zone would show a day early); empty when there is no filter.
   */
  protected get periodLabel(): string {
    const { from, to } = this.period$.value;
    const parts: string[] = [];
    if (from) {
      parts.push(`du ${french(from)}`);
    }
    if (to) {
      parts.push(`jusqu'au ${french(to)}`);
    }
    return parts.join(' ');
  }
}

/** "2026-12-21" as "21/12/2026". */
function french(isoDate: string): string {
  return isoDate.split('-').reverse().join('/');
}
