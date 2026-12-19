import { Routes } from '@angular/router';
import { AccessDenied } from './access-denied/access-denied';
import { Accounts } from './accounts/accounts';
import { roleGuard } from './auth/role.guard';
import { Chatbot } from './chatbot/chatbot';
import { Home } from './home/home';

export const routes: Routes = [
  { path: '', component: Home, pathMatch: 'full' },
  // bank accounts and the assistant give access to every customer's data: advisors only
  { path: 'comptes', component: Accounts, canActivate: [roleGuard('ADVISOR')] },
  { path: 'assistant', component: Chatbot, canActivate: [roleGuard('ADVISOR')] },
  { path: 'acces-refuse', component: AccessDenied },
  { path: '**', redirectTo: '' },
];
