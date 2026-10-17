import {
  HttpClient,
  HttpDownloadProgressEvent,
  HttpEventType,
  HttpParams,
  HttpResponse,
} from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, filter, map } from 'rxjs';
import { CHAT_URL } from '../config';

@Injectable({ providedIn: 'root' })
export class ChatService {
  private readonly http = inject(HttpClient);

  /**
   * Asks the agent and emits the answer received so far each time a new piece arrives, then
   * completes. The text emitted is cumulative: every value replaces the previous one.
   * Errors (agent stopped, server error) are emitted as errors of the observable.
   */
  stream(question: string, conversationId: string): Observable<string> {
    const params = new HttpParams().set('question', question).set('conversationId', conversationId);
    return this.http
      .get(`${CHAT_URL}/chat/stream`, {
        params,
        responseType: 'text',
        observe: 'events',
        reportProgress: true, // makes Angular emit the partial text while the response is received
      })
      .pipe(
        filter((e) => e.type === HttpEventType.DownloadProgress || e.type === HttpEventType.Response),
        map((e) =>
          e.type === HttpEventType.DownloadProgress
            ? ((e as HttpDownloadProgressEvent).partialText ?? '')
            : ((e as HttpResponse<string>).body ?? ''),
        ),
      );
  }
}
