export type AccountType = 'CURRENT_ACCOUNT' | 'SAVINGS_ACCOUNT';

export interface Customer {
  id: number;
  name: string;
  email: string;
}

export interface Account {
  accountId: string;
  balance: number;
  createdAt: string;
  currency: string;
  type: AccountType;
  customerId: number;
  /** null when customer-service does not know the customer. */
  customer: Customer | null;
}
