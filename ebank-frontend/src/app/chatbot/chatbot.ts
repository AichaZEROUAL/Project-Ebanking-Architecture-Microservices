import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, OnDestroy, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MarkdownComponent } from 'ngx-markdown';
import { Subscription } from 'rxjs';
import { ChatMessage } from '../model/chat.model';
import { ChatService } from '../services/chat.service';
import { LoadingService } from '../services/loading.service';

@Component({
  imports: [FormsModule, MarkdownComponent],
  selector: 'app-chatbot',
  styleUrl: './chatbot.css',
  templateUrl: './chatbot.html',
})
export class Chatbot implements OnDestroy {
  private readonly chatService = inject(ChatService);
  protected readonly loading = inject(LoadingService);

  protected readonly messages = signal<ChatMessage[]>([]);
  protected query = '';
  /** Identifies this conversation: the agent remembers the previous questions of the same id. */
  private conversationId = crypto.randomUUID();
  private answer?: Subscription;

  private readonly history = viewChild<ElementRef<HTMLElement>>('history');

  protected send(): void {
    const question = this.query.trim();
    if (!question || this.loading.isLoading()) {
      return;
    }
    // the bot message starts empty ("thinking") and grows while the answer is received
    this.messages.update((list) => [...list, { role: 'user', text: question }, { role: 'bot', text: '' }]);
    this.query = '';
    this.scrollToEnd();
    this.answer = this.chatService.stream(question, this.conversationId).subscribe({
      next: (text) => this.updateLastMessage({ role: 'bot', text }),
      error: (error: HttpErrorResponse) => this.showError(error),
      complete: () => {
        if (this.messages().at(-1)?.text === '') {
          this.updateLastMessage({ role: 'bot', text: 'L\'assistant a envoyé une réponse vide.', error: true });
        }
      },
    });
  }

  protected newConversation(): void {
    this.answer?.unsubscribe();
    this.messages.set([]);
    this.conversationId = crypto.randomUUID();
  }

  ngOnDestroy(): void {
    this.answer?.unsubscribe();
  }

  private showError(error: HttpErrorResponse): void {
    const reason =
      error.status === 0
        ? 'L\'assistant est injoignable. Vérifiez que ai-agent (port 8060) est démarré.'
        : `L'assistant n'a pas pu répondre (${error.status} ${error.statusText}). Réessayez dans un instant.`;
    const partial = this.messages().at(-1)?.text ?? '';
    // keep what was already received, and add the error after it
    this.updateLastMessage(
      partial ? { role: 'bot', text: partial } : { role: 'bot', text: reason, error: true },
    );
    if (partial) {
      this.messages.update((list) => [...list, { role: 'bot', text: reason, error: true }]);
    }
    this.scrollToEnd();
  }

  private updateLastMessage(message: ChatMessage): void {
    this.messages.update((list) => [...list.slice(0, -1), message]);
    this.scrollToEnd();
  }

  private scrollToEnd(): void {
    setTimeout(() => {
      const el = this.history()?.nativeElement;
      if (el) {
        el.scrollTop = el.scrollHeight;
      }
    });
  }
}
