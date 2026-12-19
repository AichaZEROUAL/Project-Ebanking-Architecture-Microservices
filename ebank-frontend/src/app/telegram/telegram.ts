import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, InjectionToken, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { Subscription, timer } from 'rxjs';
import { TelegramLinkCode } from '../model/credit.model';
import { describeHttpError } from '../services/http-state';
import { TelegramLinkService } from '../services/telegram-link.service';

/** Period of the countdown, in ms (shortened by the tests). */
export const TELEGRAM_TICK_MS = new InjectionToken<number>('TELEGRAM_TICK_MS', { providedIn: 'root', factory: () => 1000 });
/** The link status is asked to the server once every this number of ticks while a code is displayed. */
export const TELEGRAM_POLL_EVERY = new InjectionToken<number>('TELEGRAM_POLL_EVERY', { providedIn: 'root', factory: () => 3 });

/**
 * Linking of the Telegram account of the signed-in customer. The customer gets a one-time code here (where its
 * identity is verified by Keycloak) and sends it to the bot with /lier. The page notices when the link is done.
 */
@Component({
  imports: [DatePipe, NgTemplateOutlet],
  selector: 'app-telegram',
  templateUrl: './telegram.html',
})
export class Telegram implements OnInit, OnDestroy {
  private readonly telegram = inject(TelegramLinkService);
  private readonly tickMs = inject(TELEGRAM_TICK_MS);
  private readonly pollEvery = inject(TELEGRAM_POLL_EVERY);

  protected readonly loaded = signal(false);
  protected readonly linked = signal(false);
  protected readonly linkedAt = signal<string | null>(null);
  protected readonly code = signal<TelegramLinkCode | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly justLinked = signal(false);
  protected readonly confirmUnlink = signal(false);

  private readonly now = signal(Date.now());
  /** Seconds left before the code expires (0 when it has expired). */
  protected readonly secondsLeft = computed(() => {
    const c = this.code();
    return c ? Math.max(0, Math.ceil((new Date(c.expiresAt).getTime() - this.now()) / 1000)) : 0;
  });
  protected readonly expired = computed(() => this.code() !== null && this.secondsLeft() === 0);
  /** "9:41" */
  protected readonly countdown = computed(() => {
    const s = this.secondsLeft();
    return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
  });
  /** "123 456": easier to read and to type. */
  protected readonly spacedCode = computed(() => {
    const c = this.code()?.code ?? '';
    return `${c.slice(0, 3)} ${c.slice(3)}`;
  });

  private ticks?: Subscription;
  private tickCount = 0;

  ngOnInit(): void {
    this.refreshStatus();
  }

  ngOnDestroy(): void {
    this.stopTicking();
  }

  protected generate(): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.justLinked.set(false);
    this.telegram.newCode().subscribe({
      next: (code) => {
        this.code.set(code);
        this.now.set(Date.now());
        this.busy.set(false);
        this.startTicking();
      },
      error: (e: HttpErrorResponse) => {
        this.error.set(describeHttpError(e, 'de crédit'));
        this.busy.set(false);
      },
    });
  }

  protected askUnlink(): void {
    this.confirmUnlink.set(true);
  }

  protected cancelUnlink(): void {
    this.confirmUnlink.set(false);
  }

  protected unlink(): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.telegram.unlink().subscribe({
      next: () => {
        this.busy.set(false);
        this.confirmUnlink.set(false);
        this.linked.set(false);
        this.linkedAt.set(null);
        this.justLinked.set(false);
      },
      error: (e: HttpErrorResponse) => {
        this.error.set(describeHttpError(e, 'de crédit'));
        this.busy.set(false);
      },
    });
  }

  private refreshStatus(): void {
    this.telegram.status().subscribe((result) => {
      if (result.state === 'ERROR') {
        this.error.set(result.errorMessage);
      } else {
        const wasLinked = this.linked();
        const newLink = result.data.linked && (!wasLinked || result.data.linkedAt !== this.linkedAt());
        this.linked.set(result.data.linked);
        this.linkedAt.set(result.data.linkedAt);
        // a code is displayed and the status changed: the bot has just received the code
        if (this.code() && result.data.linked && newLink && this.loaded()) {
          this.justLinked.set(true);
          this.code.set(null);
          this.stopTicking();
        }
      }
      this.loaded.set(true);
    });
  }

  private startTicking(): void {
    this.stopTicking();
    this.tickCount = 0;
    this.ticks = timer(this.tickMs, this.tickMs).subscribe(() => {
      this.now.set(Date.now());
      this.tickCount++;
      if (this.expired()) {
        this.stopTicking();
        return;
      }
      if (this.tickCount % this.pollEvery === 0) {
        this.refreshStatus();
      }
    });
  }

  private stopTicking(): void {
    this.ticks?.unsubscribe();
    this.ticks = undefined;
  }
}
