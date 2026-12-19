import { CreditChannel, CreditStatus } from './model/credit.model';

/** French labels and Bootstrap colours of the credit statuses and channels. */
export const STATUS_LABEL: Record<CreditStatus, string> = {
  PENDING: 'En attente',
  ACCEPTED: 'Acceptée',
  REFUSED: 'Refusée',
};

export const STATUS_BADGE: Record<CreditStatus, string> = {
  PENDING: 'text-bg-warning',
  ACCEPTED: 'text-bg-success',
  REFUSED: 'text-bg-danger',
};

export const CHANNEL_LABEL: Record<CreditChannel, string> = {
  ANGULAR: 'Application web',
  TELEGRAM: 'Telegram',
};
