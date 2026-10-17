import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { API_URL } from '../config';
import { loadingInterceptor } from '../interceptors/loading.interceptor';
import { Account } from '../model/account.model';
import { Accounts } from './accounts';

const accounts: Account[] = [
  {
    accountId: 'aaaaaaaa-1111', balance: 1234.5, createdAt: '2026-12-10', currency: 'MAD',
    type: 'CURRENT_ACCOUNT', customerId: 1, customer: { id: 1, name: 'Aicha', email: 'aicha@test.com' },
  },
  {
    accountId: 'bbbbbbbb-2222', balance: 50, createdAt: '2026-12-11', currency: 'EUR',
    type: 'SAVINGS_ACCOUNT', customerId: 99, customer: null,
  },
];

describe('Accounts', () => {
  let fixture: ComponentFixture<Accounts>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Accounts],
      providers: [provideHttpClient(withInterceptors([loadingInterceptor])), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Accounts);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('shows a spinner while the request is in progress, then the accounts', async () => {
    expect(page.querySelector('.spinner-border')).not.toBeNull();

    http.expectOne(`${API_URL}/accounts`).flush(accounts);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('.spinner-border')).toBeNull();
    const rows = page.querySelectorAll('tbody tr');
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('Aicha');
    expect(rows[0].textContent).toContain('1,234.50 MAD');
    expect(rows[1].textContent).toContain('Unknown customer (99)');
  });

  it('shows an error message when the server cannot be reached', async () => {
    http.expectOne(`${API_URL}/accounts`).error(new ProgressEvent('error'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('.spinner-border')).toBeNull();
    expect(page.querySelector('.alert-danger')?.textContent).toContain('cannot be reached');
    expect(page.querySelector('table')).toBeNull();
  });

  it('shows the status when the server answers with an error', async () => {
    http.expectOne(`${API_URL}/accounts`).flush('boom', { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('500');
  });

  it('loads the accounts again when Refresh is clicked', async () => {
    http.expectOne(`${API_URL}/accounts`).flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.querySelector('.alert-info')?.textContent).toContain('no bank account');

    (page.querySelector('button') as HTMLButtonElement).click();
    http.expectOne(`${API_URL}/accounts`).flush(accounts);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelectorAll('tbody tr').length).toBe(2);
  });
});
