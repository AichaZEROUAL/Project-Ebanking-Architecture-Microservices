import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { API_URL } from '../../config';
import { CreditRequest } from '../../model/credit.model';
import { httpTestProviders, plain } from '../../testing/http-test-setup';
import { AdvisorRequests } from './advisor-requests';

const pending: CreditRequest = {
  reference: 'CR-PENDING1', requesterUsername: 'client1', amount: 25000, durationMonths: 24, status: 'PENDING',
  channel: 'ANGULAR', submittedAt: '2026-12-21T10:00:00Z', decidedAt: null, decisionReason: null, decidedBy: null,
};
const fromTelegram: CreditRequest = { ...pending, reference: 'CR-TELEGRAM', requesterUsername: 'client2', channel: 'TELEGRAM', amount: 8000, durationMonths: 12 };
const accepted: CreditRequest = {
  ...pending, reference: 'CR-ACCEPTED', status: 'ACCEPTED', decidedAt: '2026-12-21T12:00:00Z',
  decisionReason: 'Revenus suffisants', decidedBy: 'advisor1',
};

describe('AdvisorRequests', () => {
  let fixture: ComponentFixture<AdvisorRequests>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [AdvisorRequests], providers: [...httpTestProviders()] }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AdvisorRequests);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function settle() {
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const list = () => http.expectOne((r) => r.url === `${API_URL}/credit-requests`);
  const rows = () => Array.from(page.querySelectorAll('tbody tr')).map((r) => plain(r.textContent));
  const button = (label: string) =>
    Array.from(page.querySelectorAll('button')).find((b) => b.textContent?.includes(label)) as HTMLButtonElement;

  async function load(data: CreditRequest[] = [pending, fromTelegram, accepted]) {
    list().flush(data);
    await settle();
  }

  async function setReason(text: string) {
    const textarea = page.querySelector('#reason') as HTMLTextAreaElement;
    textarea.value = text;
    textarea.dispatchEvent(new Event('input'));
    await settle();
  }

  it('lists the requests of every channel with the customer, the status and the decision', async () => {
    await load();

    const all = rows();
    expect(all.length).toBe(3);
    expect(all[0]).toContain('CR-PENDING1');
    expect(all[0]).toContain('client1');
    expect(all[0]).toContain('25 000,00 MAD');
    expect(all[0]).toContain('Application web');
    expect(all[0]).toContain('En attente');
    expect(all[1]).toContain('Telegram');   // the two channels are in the same list
    expect(all[2]).toContain('Acceptée');
    expect(all[2]).toContain('Revenus suffisants');
    expect(all[2]).toContain('par advisor1');
  });

  it('offers "Traiter" only on the requests still pending', async () => {
    await load();

    const treat = page.querySelectorAll('tbody button');
    expect(treat.length).toBe(2);   // the pending request and the Telegram one, not the accepted one
    expect(plain(page.querySelectorAll('tbody tr')[2].textContent)).not.toContain('Traiter');
  });

  it('asks the server for one status when the filter changes', async () => {
    await load();
    const select = page.querySelector('#statusFilter') as HTMLSelectElement;
    select.value = 'PENDING';
    select.dispatchEvent(new Event('change'));
    await settle();

    const req = list();
    expect(req.request.params.get('status')).toBe('PENDING');
    req.flush([pending]);
    await settle();
    expect(rows().length).toBe(1);
  });

  it('shows the error when the service is unavailable', async () => {
    list().flush('down', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('momentanément indisponible');
  });

  it('opens the decision panel for the chosen request', async () => {
    await load();
    (page.querySelector('tbody button') as HTMLButtonElement).click();
    await settle();

    const panel = plain(page.querySelector('#decision-panel')?.textContent);
    expect(panel).toContain('Traiter la demande CR-PENDING1');
    expect(panel).toContain('client1 demande 25 000,00 MAD sur 24 mois');
  });

  it('refuses to decide without a reason and sends nothing', async () => {
    await load();
    (page.querySelector('tbody button') as HTMLButtonElement).click();
    await settle();

    button('Enregistrer la décision').click();
    await settle();
    expect(page.querySelector('.invalid-feedback')?.textContent).toContain('Le motif est obligatoire.');

    await setReason('     ');   // spaces only are not a reason
    button('Enregistrer la décision').click();
    await settle();
    http.expectNone((r) => r.url.endsWith('/decision'));
  });

  it('accepts a request with a reason, then reloads the list', async () => {
    await load();
    (page.querySelector('tbody button') as HTMLButtonElement).click();
    await settle();
    await setReason('  Revenus suffisants  ');
    button('Enregistrer la décision').click();
    await settle();

    const post = http.expectOne(`${API_URL}/credit-requests/CR-PENDING1/decision`);
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ decision: 'ACCEPTED', reason: 'Revenus suffisants' });
    post.flush({ ...accepted, reference: 'CR-PENDING1' });
    await settle();

    expect(page.querySelector('#confirmation')?.textContent).toContain('La demande CR-PENDING1 a été acceptée.');
    expect(page.querySelector('#decision-panel')).toBeNull();
    list().flush([{ ...accepted, reference: 'CR-PENDING1' }, fromTelegram]);   // the list is reloaded
    await settle();
    expect(rows()[0]).toContain('Acceptée');
  });

  it('refuses a request when "Refuser" is chosen', async () => {
    await load();
    (page.querySelector('tbody button') as HTMLButtonElement).click();
    await settle();
    (page.querySelector('#decision-refuse') as HTMLInputElement).click();
    await settle();
    await setReason("Taux d'endettement trop élevé");
    button('Enregistrer la décision').click();
    await settle();

    const post = http.expectOne(`${API_URL}/credit-requests/CR-PENDING1/decision`);
    expect(post.request.body).toEqual({ decision: 'REFUSED', reason: "Taux d'endettement trop élevé" });
    post.flush({ ...accepted, reference: 'CR-PENDING1', status: 'REFUSED' });
    await settle();
    expect(page.querySelector('#confirmation')?.textContent).toContain('refusée');
    list().flush([]);
    await settle();
  });

  it('sends only one decision when the save button is clicked several times', async () => {
    await load();
    (page.querySelector('tbody button') as HTMLButtonElement).click();
    await settle();
    await setReason('ok');
    const save = button('Enregistrer la décision');
    save.click();
    save.click();
    save.click();
    await settle();

    const post = http.expectOne(`${API_URL}/credit-requests/CR-PENDING1/decision`);   // exactly one
    post.flush({ ...accepted, reference: 'CR-PENDING1' });
    await settle();
    list().flush([]);
    await settle();
  });

  it('explains that a request already decided by someone else cannot change, and shows its real state', async () => {
    await load();
    (page.querySelector('tbody button') as HTMLButtonElement).click();
    await settle();
    await setReason('ok');
    button('Enregistrer la décision').click();
    await settle();
    http.expectOne(`${API_URL}/credit-requests/CR-PENDING1/decision`)
      .flush({ detail: 'already' }, { status: 409, statusText: 'Conflict' });
    await settle();

    expect(page.querySelector('#decision-panel .alert-danger')?.textContent).toContain('déjà été traitée');
    list().flush([{ ...accepted, reference: 'CR-PENDING1' }]);   // reloaded
    await settle();
    expect(rows()[0]).toContain('Acceptée');
  });

  it('lets the advisor cancel without sending anything', async () => {
    await load();
    (page.querySelector('tbody button') as HTMLButtonElement).click();
    await settle();
    button('Annuler').click();
    await settle();

    expect(page.querySelector('#decision-panel')).toBeNull();
    http.expectNone((r) => r.url.endsWith('/decision'));
  });
});
