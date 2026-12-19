import { AsyncPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { BehaviorSubject, switchMap, tap } from 'rxjs';
import { AppNotification } from '../model/credit.model';
import { NotificationsService } from '../services/notifications.service';
import { LoadingService } from '../services/loading.service';

/** The decisions of the advisor on the requests of the signed-in customer. */
@Component({
  imports: [AsyncPipe, DatePipe, DecimalPipe],
  selector: 'app-notifications',
  templateUrl: './notifications.html',
})
export class Notifications {
  private readonly notifications = inject(NotificationsService);
  protected readonly loading = inject(LoadingService);

  private readonly refresh$ = new BehaviorSubject<void>(undefined);
  protected readonly result$ = this.refresh$.pipe(
    switchMap(() => this.notifications.mine()),
    // the bell of the navbar follows what the page just loaded
    tap((result) => {
      if (result.state === 'LOADED') {
        this.notifications.unread.set(result.data.filter((n) => !n.read).length);
      }
    }),
  );

  protected reload(): void {
    this.refresh$.next();
  }

  protected markRead(notification: AppNotification): void {
    if (notification.read) {
      return;
    }
    this.notifications.markRead(notification.id).subscribe({
      next: () => this.refresh$.next(),
      error: () => undefined, // the notification stays unread; the next refresh shows the real state
    });
  }
}
