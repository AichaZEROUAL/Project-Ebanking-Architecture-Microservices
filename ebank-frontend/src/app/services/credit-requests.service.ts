import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URL } from '../config';
import { CreditRequest, CreditRequestForm, CreditStats, CreditStatus, DecisionForm } from '../model/credit.model';
import { DataState } from '../model/data-state.model';
import { toDataState } from './http-state';

@Injectable({ providedIn: 'root' })
export class CreditRequestsService {
  private readonly http = inject(HttpClient);

  /** Files a request for the signed-in customer (its identity comes from the access token). Errors are thrown. */
  submit(form: CreditRequestForm): Observable<CreditRequest> {
    return this.http.post<CreditRequest>(`${API_URL}/credit-requests`, form);
  }

  /** The requests of the signed-in customer, whatever the channel they were filed from. */
  mine(): Observable<DataState<CreditRequest[]>> {
    return toDataState(this.http.get<CreditRequest[]>(`${API_URL}/credit-requests/mine`), 'de demandes de crédit');
  }

  // ---- advisor ----

  /** Every request, optionally of one status (advisor only). */
  all(status?: CreditStatus): Observable<DataState<CreditRequest[]>> {
    let params = new HttpParams();
    if (status) {
      params = params.set('status', status);
    }
    return toDataState(this.http.get<CreditRequest[]>(`${API_URL}/credit-requests`, { params }), 'de demandes de crédit');
  }

  /** Accepts or refuses a pending request, with a reason (advisor only). Errors are thrown. */
  decide(reference: string, form: DecisionForm): Observable<CreditRequest> {
    return this.http.post<CreditRequest>(`${API_URL}/credit-requests/${reference}/decision`, form);
  }

  /** Figures of the dashboard; {@code from} and {@code to} are yyyy-MM-dd dates (both optional, both included). */
  stats(from?: string, to?: string): Observable<DataState<CreditStats>> {
    let params = new HttpParams();
    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }
    return toDataState(this.http.get<CreditStats>(`${API_URL}/credit-requests/stats`, { params }), 'de demandes de crédit');
  }
}
