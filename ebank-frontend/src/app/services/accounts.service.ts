import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';
import { API_URL } from '../config';
import { Account } from '../model/account.model';
import { DataState } from '../model/data-state.model';

@Injectable({ providedIn: 'root' })
export class AccountsService {
  private readonly http = inject(HttpClient);

  /** Never fails: errors are turned into an ERROR state that the page can display. */
  loadAccounts(): Observable<DataState<Account[]>> {
    return this.http.get<Account[]>(`${API_URL}/accounts`).pipe(
      map((data): DataState<Account[]> => ({ state: 'LOADED', data })),
      catchError((error: HttpErrorResponse) =>
        of<DataState<Account[]>>({ state: 'ERROR', errorMessage: describe(error) }),
      ),
    );
  }
}

function describe(error: HttpErrorResponse): string {
  if (error.status === 0) {
    return 'The server cannot be reached. Check that the gateway (port 8888) is running.';
  }
  return `The server answered with an error (${error.status} ${error.statusText}).`;
}
