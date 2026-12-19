import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URL } from '../config';
import { DataState } from '../model/data-state.model';
import { TelegramLinkCode, TelegramLinkStatus } from '../model/credit.model';
import { toDataState } from './http-state';

@Injectable({ providedIn: 'root' })
export class TelegramLinkService {
  private readonly http = inject(HttpClient);

  /** Is the Telegram account of the signed-in customer linked? */
  status(): Observable<DataState<TelegramLinkStatus>> {
    return toDataState(this.http.get<TelegramLinkStatus>(`${API_URL}/telegram-link`), 'de crédit');
  }

  /** A new 6-digit code for the signed-in customer (the previous one stops working). Errors are thrown. */
  newCode(): Observable<TelegramLinkCode> {
    return this.http.post<TelegramLinkCode>(`${API_URL}/telegram-link/code`, null);
  }

  unlink(): Observable<void> {
    return this.http.delete<void>(`${API_URL}/telegram-link`);
  }
}
