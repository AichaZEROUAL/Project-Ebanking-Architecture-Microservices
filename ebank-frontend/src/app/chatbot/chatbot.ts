import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MarkdownComponent } from 'ngx-markdown';
import { ChatMessage } from '../model/chat.model';
import { ChatService } from '../services/chat.service';
import { LoadingService } from '../services/loading.service';

@Component({
  imports: [FormsModule, MarkdownComponent],
  selector: 'app-chatbot',
  styleUrl: './chatbot.css',
  templateUrl: './chatbot.html',
})
export class Chatbot {
  private readonly chatService = inject(ChatService);
  protected readonly loading = inject(LoadingService);

  protected readonly messages = signal<ChatMessage[]>([]);
  protected query = '';
  /** Identifies this conversation: the agent remembers the previous questions of the same id. */
  private conversationId = crypto.randomUUID();

  private readonly history = viewChild<ElementRef<HTMLElement>>('history');

  protected send(): void {
    const question = this.query.trim();
    if (!question || this.loading.isLoading()) {
      return;
    }
    this.messages.update((list) => [...list, { role: 'user', text: question }]);
    this.query = '';
    this.scrollToEnd();
    this.chatService.ask(question, this.conversationId).subscribe((answer) => {
      this.messages.update((list) => [...list, answer]);
      this.scrollToEnd();
    });
  }

  protected newConversation(): void {
    this.messages.set([]);
    this.conversationId = crypto.randomUUID();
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
