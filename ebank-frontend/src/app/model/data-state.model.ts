/**
 * Result of a backend call, as the templates need it: either the data or the error to display.
 * (The "request in progress" state is shown by the loading interceptor.)
 */
export type DataState<T> =
  | { state: 'LOADED'; data: T }
  | { state: 'ERROR'; errorMessage: string };
