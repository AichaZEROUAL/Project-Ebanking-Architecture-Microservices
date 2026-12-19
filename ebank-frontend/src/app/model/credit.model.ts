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

/** What the advisor sends to accept or refuse a request: the reason is always required. */
export interface DecisionForm {
  decision: 'ACCEPTED' | 'REFUSED';
  reason: string;
}

/** Figures of the advisor's dashboard for the requests filed in a period (both channels together). */
export interface CreditStats {
  from: string | null;
  to: string | null;
  total: number;
  pending: number;
  accepted: number;
  refused: number;
  /** Average time between the filing and the decision of the decided requests; null when none is decided. */
  averageDecisionDelaySeconds: number | null;
  byChannel: Record<CreditChannel, number>;
}

/** The one-time code a customer sends to the Telegram bot to link its Telegram account. */
export interface TelegramLinkCode {
  code: string;
  expiresAt: string;
}

export interface TelegramLinkStatus {
  linked: boolean;
  linkedAt: string | null;
}
