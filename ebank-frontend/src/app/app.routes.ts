import { Routes } from '@angular/router';
import { AccessDenied } from './access-denied/access-denied';
import { Dashboard } from './advisor/dashboard/dashboard';
import { AdvisorRequests } from './advisor/requests/advisor-requests';
import { Accounts } from './accounts/accounts';
import { roleGuard } from './auth/role.guard';
import { Chatbot } from './chatbot/chatbot';
import { MyRequests } from './credit/my-requests/my-requests';
import { NewRequest } from './credit/new-request/new-request';
import { Telegram } from './telegram/telegram';
import { Home } from './home/home';
import { Notifications } from './notifications/notifications';

export const routes: Routes = [
  { path: '', component: Home, pathMatch: 'full' },
  // customer space: filing, follow-up and notifications
  { path: 'nouvelle-demande', component: NewRequest, canActivate: [roleGuard('CLIENT')] },
  { path: 'mes-demandes', component: MyRequests, canActivate: [roleGuard('CLIENT')] },
  { path: 'notifications', component: Notifications, canActivate: [roleGuard('CLIENT')] },
  { path: 'telegram', component: Telegram, canActivate: [roleGuard('CLIENT')] },
  // advisor space: the requests to process and the dashboard
  { path: 'demandes', component: AdvisorRequests, canActivate: [roleGuard('ADVISOR')] },
  { path: 'tableau-de-bord', component: Dashboard, canActivate: [roleGuard('ADVISOR')] },
  // bank accounts and the assistant give access to every customer's data: advisors only
  { path: 'comptes', component: Accounts, canActivate: [roleGuard('ADVISOR')] },
  { path: 'assistant', component: Chatbot, canActivate: [roleGuard('ADVISOR')] },
  { path: 'acces-refuse', component: AccessDenied },
  { path: '**', redirectTo: '' },
];
