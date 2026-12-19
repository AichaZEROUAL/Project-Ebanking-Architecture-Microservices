import { HttpErrorResponse } from '@angular/common/http';
import { AsyncPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { BehaviorSubject, switchMap } from 'rxjs';
import { CreditRequest, CreditStatus } from '../../model/credit.model';
import { CreditRequestsService } from '../../services/credit-requests.service';
import { describeHttpError } from '../../services/http-state';
import { LoadingService } from '../../services/loading.service';
import { CHANNEL_LABEL, STATUS_BADGE, STATUS_LABEL } from '../../shared-labels';

export const MAX_REASON_LENGTH = 1000;

/** All the credit requests, from every channel, and the decision of the advisor (accept or refuse, with a reason). */
@Component({
  imports: [AsyncPipe, DatePipe, DecimalPipe, FormsModule],
  selector: 'app-advisor-requests',
  templateUrl: './advisor-requests.html',
})
export class AdvisorRequests {
  private readonly requests = inject(CreditRequestsService);
  protected readonly loading = inject(LoadingService);

  protected readonly statusLabel = STATUS_LABEL;
  protected readonly statusBadge = STATUS_BADGE;
  protected readonly channelLabel = CHANNEL_LABEL;
  protected readonly maxReason = MAX_REASON_LENGTH;

  /** '' = every status. */
  protected statusFilter: '' | CreditStatus = '';
  private readonly refresh$ = new BehaviorSubject<void>(undefined);
  protected readonly result$ = this.refresh$.pipe(
    switchMap(() => this.requests.all(this.statusFilter || undefined)),
  );

  // ---- decision ----
  protected readonly selected = signal<CreditRequest | null>(null);
  protected decision: 'ACCEPTED' | 'REFUSED' = 'ACCEPTED';
  protected reason = '';
  protected readonly reasonMissing = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly confirmation = signal<string | null>(null);

  protected reload(): void {
    this.refresh$.next();
  }

  protected open(request: CreditRequest): void {
    this.selected.set(request);
    this.decision = 'ACCEPTED';
    this.reason = '';
    this.reasonMissing.set(false);
    this.error.set(null);
    this.confirmation.set(null);
  }

  protected cancel(): void {
    this.selected.set(null);
  }

  protected save(): void {
    const request = this.selected();
    if (!request || this.saving()) {
      return;
    }
    const reason = this.reason.trim();
    if (!reason) {
      this.reasonMissing.set(true);   // the reason is compulsory: nothing is sent without it
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    this.requests.decide(request.reference, { decision: this.decision, reason }).subscribe({
      next: (decided) => {
        this.saving.set(false);
        this.selected.set(null);
        this.confirmation.set(`La demande ${decided.reference} a été ${decided.status === 'ACCEPTED' ? 'acceptée' : 'refusée'}.`);
        this.reload();
      },
      error: (e: HttpErrorResponse) => {
        this.saving.set(false);
        this.error.set(this.describe(e));
        if (e.status === 409) {
          this.reload();   // someone decided it meanwhile: show the real state
        }
      },
    });
  }

  private describe(e: HttpErrorResponse): string {
    if (e.status === 409) {
      return 'Cette demande a déjà été traitée : sa décision ne peut plus changer.';
    }
    if (e.status === 404) {
      return "Cette demande n'existe plus.";
    }
    if (e.status === 400) {
      return 'La décision est refusée par le serveur : le motif est obligatoire.';
    }
    return describeHttpError(e, 'de demandes de crédit');
  }
}
