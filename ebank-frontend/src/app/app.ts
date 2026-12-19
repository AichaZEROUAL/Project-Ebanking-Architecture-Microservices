import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { switchMap, timer } from 'rxjs';
import { AuthService } from './auth/auth.service';
import { NotificationsService } from './services/notifications.service';

/** How often the bell of a customer is refreshed (new decisions arrive through Kafka at any moment). */
const UNREAD_REFRESH_MS = 15_000;

@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App implements OnInit {
  protected readonly auth = inject(AuthService);
  protected readonly notifications = inject(NotificationsService);
  private readonly destroyRef = inject(DestroyRef);

  ngOnInit(): void {
    if (this.auth.isClient()) {
      timer(0, UNREAD_REFRESH_MS)
        .pipe(switchMap(() => this.notifications.refreshUnread()), takeUntilDestroyed(this.destroyRef))
        .subscribe();
    }
  }

  protected logout(): void {
    void this.auth.logout();
  }
}
