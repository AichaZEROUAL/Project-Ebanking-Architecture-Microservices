import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { API_URL } from '../../config';
import { CreditStats } from '../../model/credit.model';
import { httpTestProviders, plain } from '../../testing/http-test-setup';
import { Dashboard } from './dashboard';

const stats: CreditStats = {
  from: null, to: null, total: 4, pending: 2, accepted: 1, refused: 1, averageDecisionDelaySeconds: 7200,
  byChannel: { ANGULAR: 2, TELEGRAM: 2 },
};

describe('Dashboard', () => {
  let fixture: ComponentFixture<Dashboard>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [Dashboard], providers: [...httpTestProviders()] }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Dashboard);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function settle() {
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const statsCall = () => http.expectOne((r) => r.url === `${API_URL}/credit-requests/stats`);
  const text = (selector: string) => plain(page.querySelector(selector)?.textContent);

  async function setDate(id: string, value: string) {
    const input = page.querySelector(`#${id}`) as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  const click = (label: string) =>
    (Array.from(page.querySelectorAll('button')).find((b) => b.textContent?.includes(label)) as HTMLButtonElement).click();

  it('asks for every request at first and shows the counters and the average delay', async () => {
    const req = statsCall();
    expect(req.request.params.has('from')).toBe(false);
    expect(req.request.params.has('to')).toBe(false);
    req.flush(stats);
    await settle();

    expect(text('#count-pending')).toBe('2');
    expect(text('#count-accepted')).toBe('1');
    expect(text('#count-refused')).toBe('1');
    expect(text('#count-total')).toBe('4');
    expect(text('#average-delay')).toBe('2 h');
    expect(text('#by-channel')).toContain('Application web : 2');
    expect(text('#by-channel')).toContain('Telegram : 2');
    expect(text('#period-label')).toContain('Toutes les demandes');
  });

  it('says when no request has been decided yet, instead of an average', async () => {
    statsCall().flush({ ...stats, accepted: 0, refused: 0, pending: 4, averageDecisionDelaySeconds: null });
    await settle();

    expect(text('#average-delay')).toContain('Aucune demande traitée');
  });

  it('shows empty counters and no bar for a period without request', async () => {
    statsCall().flush({ ...stats, total: 0, pending: 0, accepted: 0, refused: 0, averageDecisionDelaySeconds: null, byChannel: { ANGULAR: 0, TELEGRAM: 0 } });
    await settle();

    expect(text('#count-total')).toBe('0');
    expect(page.querySelector('.progress')).toBeNull();
  });

  it('asks again with the dates of the period', async () => {
    statsCall().flush(stats);
    await settle();
    await setDate('from', '2026-12-01');
    await setDate('to', '2026-12-15');
    click('Appliquer');
    await settle();

    const req = statsCall();
    expect(req.request.params.get('from')).toBe('2026-12-01');
    expect(req.request.params.get('to')).toBe('2026-12-15');
    req.flush({ ...stats, total: 1, pending: 1, accepted: 0, refused: 0, averageDecisionDelaySeconds: null, from: '2026-12-01T00:00:00Z', to: '2026-12-15T23:59:59Z' });
    await settle();
    expect(text('#count-total')).toBe('1');
    // written from the dates typed by the user, whatever the time zone of the browser
    expect(text('#period-label')).toBe("Demandes déposées du 01/12/2026 jusqu'au 15/12/2026");
  });

  it('names a period with only a start, or only an end', async () => {
    statsCall().flush(stats);
    await settle();
    await setDate('from', '2026-12-01');
    click('Appliquer');
    await settle();
    const first = statsCall();
    expect(first.request.params.get('from')).toBe('2026-12-01');
    expect(first.request.params.has('to')).toBe(false);
    first.flush(stats);
    await settle();
    expect(text('#period-label')).toBe('Demandes déposées du 01/12/2026');
  });

  it('refuses a period that ends before it starts, without asking the server', async () => {
    statsCall().flush(stats);
    await settle();
    await setDate('from', '2026-12-20');
    await setDate('to', '2026-12-01');
    click('Appliquer');
    await settle();

    expect(text('#period-error')).toContain('antérieure ou égale');
    http.expectNone((r) => r.url === `${API_URL}/credit-requests/stats`);
  });

  it('removes the period on "Réinitialiser"', async () => {
    statsCall().flush(stats);
    await settle();
    await setDate('from', '2026-12-01');
    click('Appliquer');
    await settle();
    statsCall().flush(stats);
    await settle();

    click('Réinitialiser');
    await settle();
    const req = statsCall();
    expect(req.request.params.has('from')).toBe(false);
    req.flush(stats);
    await settle();
    expect((page.querySelector('#from') as HTMLInputElement).value).toBe('');
  });

  it('shows an explanation when the service is unavailable', async () => {
    statsCall().flush('down', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('momentanément indisponible');
  });
});
