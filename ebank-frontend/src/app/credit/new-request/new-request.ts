import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { CreditRequest } from '../../model/credit.model';
import { CreditRequestsService } from '../../services/credit-requests.service';
import { describeHttpError } from '../../services/http-state';
import { LoadingService } from '../../services/loading.service';

type Step = 'form' | 'recap' | 'done';

export const MAX_AMOUNT = 10_000_000;
export const MAX_DURATION_MONTHS = 360;

/**
 * Filing of a credit request: form, then a summary to confirm, then the reference of the registered request.
 * Nothing is sent to the server before the customer confirms the summary.
 */
@Component({
  imports: [ReactiveFormsModule, RouterLink, DecimalPipe],
  selector: 'app-new-request',
  templateUrl: './new-request.html',
})
export class NewRequest {
  private readonly requests = inject(CreditRequestsService);
  protected readonly loading = inject(LoadingService);

  protected readonly maxAmount = MAX_AMOUNT;
  protected readonly maxDuration = MAX_DURATION_MONTHS;

  protected readonly form = inject(FormBuilder).nonNullable.group({
    amount: [null as number | null, [Validators.required, Validators.min(1), Validators.max(MAX_AMOUNT)]],
    durationMonths: [
      null as number | null,
      [Validators.required, Validators.min(1), Validators.max(MAX_DURATION_MONTHS), Validators.pattern(/^\d+$/)],
    ],
  });

  protected readonly step = signal<Step>('form');
  protected readonly error = signal<string | null>(null);
  protected readonly created = signal<CreditRequest | null>(null);
  /** True from the click on "Confirmer" until the answer: a second click can not file a second request. */
  protected readonly submitting = signal(false);

  protected showRecap(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      return;
    }
    this.error.set(null);
    this.step.set('recap');
  }

  protected edit(): void {
    this.error.set(null);
    this.step.set('form');
  }

  protected confirm(): void {
    if (this.submitting() || this.form.invalid) {
      return;
    }
    const { amount, durationMonths } = this.form.getRawValue();
    this.submitting.set(true);
    this.error.set(null);
    this.requests.submit({ amount: amount!, durationMonths: durationMonths! }).subscribe({
      next: (request) => {
        this.created.set(request);
        this.step.set('done');
        this.submitting.set(false);
      },
      error: (e: HttpErrorResponse) => {
        // the request was not registered (or the answer was lost): the customer can try again
        this.error.set(describeHttpError(e, 'de demandes de crédit'));
        this.submitting.set(false);
      },
    });
  }

  protected newRequest(): void {
    this.form.reset();
    this.created.set(null);
    this.step.set('form');
  }
}
