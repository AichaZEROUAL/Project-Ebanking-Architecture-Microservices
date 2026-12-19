import { HttpErrorResponse } from '@angular/common/http';
import { Observable, catchError, map, of } from 'rxjs';
import { DataState } from '../model/data-state.model';

/** A message the user can understand for a failed call. {@code service} names what could not be reached. */
export function describeHttpError(error: HttpErrorResponse, service: string): string {
  if (error.status === 0) {
    return `Le serveur est injoignable. Vérifiez que la gateway (port 8888) et le service ${service} sont démarrés.`;
  }
  if (error.status === 403) {
    return "Vous n'avez pas le droit d'effectuer cette action.";
  }
  if (error.status === 400) {
    return 'Les données saisies sont refusées par le serveur. Vérifiez le formulaire.';
  }
  if (error.status >= 500) {
    return `Le service ${service} est momentanément indisponible. Réessayez dans un instant.`;
  }
  return `Le serveur a répondu par une erreur (${error.status} ${error.statusText}).`;
}

/** Turns a call into a DataState that never fails: the data, or the message to show. */
export function toDataState<T>(source: Observable<T>, service: string): Observable<DataState<T>> {
  return source.pipe(
    map((data): DataState<T> => ({ state: 'LOADED', data })),
    catchError((error: HttpErrorResponse) =>
      of<DataState<T>>({ state: 'ERROR', errorMessage: describeHttpError(error, service) }),
    ),
  );
}
