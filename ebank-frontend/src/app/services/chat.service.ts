import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';
import { CHAT_URL } from '../config';
import { ChatMessage } from '../model/chat.model';

@Injectable({ providedIn: 'root' })
export class ChatService {
  private readonly http = inject(HttpClient);

  /** Never fails: an error becomes a bot message flagged as error. */
  ask(question: string, conversationId: string): Observable<ChatMessage> {
    const params = new HttpParams().set('question', question).set('conversationId', conversationId);
    // the agent answers with plain text (markdown), not JSON
    return this.http.get(`${CHAT_URL}/chat`, { params, responseType: 'text' }).pipe(
      map((text): ChatMessage => ({ role: 'bot', text })),
      catchError((error: HttpErrorResponse) => of<ChatMessage>({ role: 'bot', text: describe(error), error: true })),
    );
  }
}

function describe(error: HttpErrorResponse): string {
  if (error.status === 0) {
    return 'The assistant cannot be reached. Check that ai-agent (port 8060) is running.';
  }
  return `The assistant could not answer (${error.status} ${error.statusText}). Try again in a moment.`;
}
