export type CreditStatus = 'PENDING' | 'ACCEPTED' | 'REFUSED';
export type CreditChannel = 'ANGULAR' | 'TELEGRAM';

export interface CreditRequest {
  reference: string;
  requesterUsername: string;
  amount: number;
  durationMonths: number;
  status: CreditStatus;
  channel: CreditChannel;
  submittedAt: string;
  decidedAt: string | null;
  decisionReason: string | null;
  decidedBy: string | null;
}

/** What a customer types in the filing form. */
export interface CreditRequestForm {
  amount: number;
  durationMonths: number;
}

export interface AppNotification {
  id: number;
  reference: string;
  decision: 'ACCEPTED' | 'REFUSED';
  reason: string | null;
  amount: number | null;
  durationMonths: number;
  decidedBy: string | null;
  decidedAt: string | null;
  createdAt: string;
  read: boolean;
}
