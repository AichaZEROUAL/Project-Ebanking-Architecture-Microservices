import { Routes } from '@angular/router';
import { Accounts } from './accounts/accounts';
import { Chatbot } from './chatbot/chatbot';

export const routes: Routes = [
  { path: 'accounts', component: Accounts },
  { path: 'chatbot', component: Chatbot },
  { path: '', redirectTo: '/accounts', pathMatch: 'full' },
];
