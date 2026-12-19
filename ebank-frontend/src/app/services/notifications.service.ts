import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, catchError, of, tap } from 'rxjs';
import { API_URL } from '../config';
import { AppNotification } from '../model/credit.model';
import { DataState } from '../model/data-state.model';
import { BACKGROUND_REQUEST } from '../interceptors/loading.interceptor';
import { toDataState } from './http-state';

@Injectable({ providedIn: 'root' })
export class NotificationsService {
  private readonly http = inject(HttpClient);

  /** Number of unread notifications, shown on the bell of the navbar. */
  readonly unread = signal(0);

  mine(): Observable<DataState<AppNotification[]>> {
    return toDataState(this.http.get<AppNotification[]>(`${API_URL}/notifications/mine`), 'de notifications');
  }

  /** Updates the counter. A failure (service stopped) keeps the last known value: the bell must never break the page. */
  refreshUnread(): Observable<{ unread: number }> {
    // a refresh in the background: it must not make the spinner of the page turn
    const context = new HttpContext().set(BACKGROUND_REQUEST, true);
    return this.http.get<{ unread: number }>(`${API_URL}/notifications/mine/unread-count`, { context }).pipe(
      tap((r) => this.unread.set(r.unread)),
      catchError(() => of({ unread: this.unread() })),
    );
  }

  markRead(id: number): Observable<AppNotification> {
    return this.http.post<AppNotification>(`${API_URL}/notifications/${id}/read`, null);
  }
}
