import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URL } from '../config';
import { CreditRequest, CreditRequestForm } from '../model/credit.model';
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
}
