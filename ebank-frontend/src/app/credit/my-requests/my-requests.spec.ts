import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { API_URL } from '../../config';
import { CreditRequest } from '../../model/credit.model';
import { httpTestProviders, plain } from '../../testing/http-test-setup';
import { MyRequests } from './my-requests';

const base: CreditRequest = {
  reference: 'CR-AAAAAAAA', requesterUsername: 'client1', amount: 25000, durationMonths: 24, status: 'PENDING',
  channel: 'ANGULAR', submittedAt: '2026-12-21T10:00:00Z', decidedAt: null, decisionReason: null, decidedBy: null,
};
const accepted: CreditRequest = {
  ...base, reference: 'CR-BBBBBBBB', status: 'ACCEPTED', channel: 'TELEGRAM', decidedAt: '2026-12-21T12:00:00Z',
  decisionReason: 'Revenus suffisants', decidedBy: 'advisor1',
};
const refused: CreditRequest = {
  ...base, reference: 'CR-CCCCCCCC', status: 'REFUSED', decidedAt: '2026-12-21T13:00:00Z',
  decisionReason: 'Taux d\'endettement trop élevé', decidedBy: 'advisor1',
};

describe('MyRequests', () => {
  let fixture: ComponentFixture<MyRequests>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [MyRequests],
      providers: [...httpTestProviders(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MyRequests);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function settle() {
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('shows a spinner while loading, then the requests of the customer with their status', async () => {
    expect(page.querySelector('.spinner-border')).not.toBeNull();
    http.expectOne(`${API_URL}/credit-requests/mine`).flush([base, accepted, refused]);
    await settle();

    expect(page.querySelector('.spinner-border')).toBeNull();
    const rows = Array.from(page.querySelectorAll('tbody tr')).map((r) => plain(r.textContent));
    expect(rows.length).toBe(3);
    expect(rows[0]).toContain('CR-AAAAAAAA');
    expect(rows[0]).toContain('25 000,00 MAD');
    expect(rows[0]).toContain('24 mois');
    expect(rows[0]).toContain('Application web');
    expect(rows[0]).toContain('En attente');
    expect(rows[0]).toContain("En cours d'examen");
    expect(rows[1]).toContain('Telegram');
    expect(rows[1]).toContain('Acceptée');
    expect(rows[1]).toContain('Revenus suffisants');
    expect(rows[2]).toContain('Refusée');
    expect(rows[2]).toContain("Taux d'endettement trop élevé");
  });

  it('uses a different colour for each status', async () => {
    http.expectOne(`${API_URL}/credit-requests/mine`).flush([base, accepted, refused]);
    await settle();

    const badges = Array.from(page.querySelectorAll('tbody .badge'));
    expect(badges[0].classList).toContain('text-bg-warning');
    expect(badges[1].classList).toContain('text-bg-success');
    expect(badges[2].classList).toContain('text-bg-danger');
  });

  it('invites the customer to file a first request when there is none', async () => {
    http.expectOne(`${API_URL}/credit-requests/mine`).flush([]);
    await settle();

    expect(page.querySelector('.alert-info')?.textContent).toContain("pas encore déposé de demande");
    expect(page.querySelector('table')).toBeNull();
  });

  it('shows an explanation when the service is unavailable', async () => {
    http.expectOne(`${API_URL}/credit-requests/mine`).flush('down', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('momentanément indisponible');
  });

  it('loads the list again on "Actualiser"', async () => {
    http.expectOne(`${API_URL}/credit-requests/mine`).flush([]);
    await settle();
    (Array.from(page.querySelectorAll('button')).find((b) => b.textContent?.includes('Actualiser')) as HTMLButtonElement).click();
    http.expectOne(`${API_URL}/credit-requests/mine`).flush([base]);
    await settle();

    expect(page.querySelectorAll('tbody tr').length).toBe(1);
  });
});
