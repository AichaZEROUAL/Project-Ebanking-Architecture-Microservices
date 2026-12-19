import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { API_URL } from '../../config';
import { CreditRequest } from '../../model/credit.model';
import { httpTestProviders, plain } from '../../testing/http-test-setup';
import { NewRequest } from './new-request';

const created: CreditRequest = {
  reference: 'CR-ABCD2345', requesterUsername: 'client1', amount: 25000, durationMonths: 24, status: 'PENDING',
  channel: 'ANGULAR', submittedAt: '2026-12-21T10:00:00Z', decidedAt: null, decisionReason: null, decidedBy: null,
};

describe('NewRequest (filing a credit request)', () => {
  let fixture: ComponentFixture<NewRequest>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [NewRequest],
      providers: [...httpTestProviders(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(NewRequest);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function settle() {
    await fixture.whenStable();
    fixture.detectChanges();
  }

  async function type(id: string, value: string) {
    const input = page.querySelector(`#${id}`) as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await settle();
  }

  async function fill(amount: string, months: string) {
    await type('amount', amount);
    await type('durationMonths', months);
  }

  async function submitForm() {
    (page.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    await settle();
  }

  const button = (label: string) =>
    Array.from(page.querySelectorAll('button')).find((b) => b.textContent?.includes(label)) as HTMLButtonElement;

  it('asks for the amount and the duration, and nothing is sent when they are missing', async () => {
    await submitForm();

    expect(page.textContent).toContain('Le montant est obligatoire.');
    expect(page.textContent).toContain('La durée est obligatoire.');
    expect(page.querySelector('#confirm')).toBeNull();
  });

  it('refuses an amount or a duration out of range', async () => {
    await fill('0', '12');
    await submitForm();
    expect(page.textContent).toContain("Le montant doit être d'au moins 1 MAD.");

    await fill('10000001', '12');
    await submitForm();
    expect(page.textContent).toContain('Le montant ne peut pas dépasser 10 000 000 MAD.');

    await fill('1000', '361');
    await submitForm();
    expect(page.textContent).toContain('La durée ne peut pas dépasser 360 mois.');

    await fill('1000', '0');
    await submitForm();
    expect(page.textContent).toContain("La durée doit être d'au moins 1 mois.");

    await fill('1000', '12.5');
    await submitForm();
    expect(page.textContent).toContain('La durée doit être un nombre entier de mois.');
    expect(page.querySelector('#confirm')).toBeNull();
  });

  it('shows a summary and sends NOTHING until the customer confirms', async () => {
    await fill('25000', '24');
    await submitForm();

    expect(plain(page.querySelector('#recap-amount')?.textContent)).toBe('25 000,00 MAD');
    expect(plain(page.querySelector('#recap-duration')?.textContent)).toBe('24 mois');
    http.expectNone(`${API_URL}/credit-requests`);   // verified again by afterEach
  });

  it('lets the customer go back and change the values', async () => {
    await fill('25000', '24');
    await submitForm();
    button('Modifier').click();
    await settle();

    expect((page.querySelector('#amount') as HTMLInputElement).value).toBe('25000');
    expect((page.querySelector('#durationMonths') as HTMLInputElement).value).toBe('24');
    http.expectNone(`${API_URL}/credit-requests`);
  });

  it('files the request on confirmation and shows the reference', async () => {
    await fill('25000', '24');
    await submitForm();
    button('Confirmer le dépôt').click();
    await settle();

    const req = http.expectOne(`${API_URL}/credit-requests`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ amount: 25000, durationMonths: 24 });
    req.flush(created, { status: 201, statusText: 'Created' });
    await settle();

    expect(page.querySelector('#reference')?.textContent).toBe('CR-ABCD2345');
    expect(plain(page.textContent)).toContain('Statut : En attente');
    expect(page.textContent).toContain('Votre demande est enregistrée');
  });

  it('files only one request when the confirm button is clicked twice', async () => {
    await fill('25000', '24');
    await submitForm();
    const confirm = button('Confirmer le dépôt');
    confirm.click();
    confirm.click();
    confirm.click();
    await settle();

    const req = http.expectOne(`${API_URL}/credit-requests`);   // exactly one
    expect((page.querySelector('#confirm') as HTMLButtonElement).disabled).toBe(true);
    req.flush(created, { status: 201, statusText: 'Created' });
    await settle();
  });

  it('shows the problem when the server is unavailable, and lets the customer try again', async () => {
    await fill('25000', '24');
    await submitForm();
    button('Confirmer le dépôt').click();
    await settle();
    http.expectOne(`${API_URL}/credit-requests`).flush('down', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('momentanément indisponible');
    expect(page.querySelector('#reference')).toBeNull();
    expect((page.querySelector('#confirm') as HTMLButtonElement).disabled).toBe(false);

    button('Confirmer le dépôt').click();   // second attempt
    await settle();
    http.expectOne(`${API_URL}/credit-requests`).flush(created, { status: 201, statusText: 'Created' });
    await settle();
    expect(page.querySelector('#reference')?.textContent).toBe('CR-ABCD2345');
  });

  it('says when the server cannot be reached', async () => {
    await fill('25000', '24');
    await submitForm();
    button('Confirmer le dépôt').click();
    await settle();
    http.expectOne(`${API_URL}/credit-requests`).error(new ProgressEvent('error'));
    await settle();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('injoignable');
  });

  it('starts again with an empty form for another request', async () => {
    await fill('25000', '24');
    await submitForm();
    button('Confirmer le dépôt').click();
    await settle();
    http.expectOne(`${API_URL}/credit-requests`).flush(created, { status: 201, statusText: 'Created' });
    await settle();

    button('Déposer une autre demande').click();
    await settle();
    expect((page.querySelector('#amount') as HTMLInputElement).value).toBe('');
    expect(page.querySelector('#reference')).toBeNull();
  });
});
