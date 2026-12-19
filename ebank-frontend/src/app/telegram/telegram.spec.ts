import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { API_URL } from '../config';
import { httpTestProviders, plain } from '../testing/http-test-setup';
import { TELEGRAM_POLL_EVERY, TELEGRAM_TICK_MS, Telegram } from './telegram';

const STATUS = `${API_URL}/telegram-link`;
const CODE = `${API_URL}/telegram-link/code`;
const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

describe('Telegram (linking of the Telegram account)', () => {
  let fixture: ComponentFixture<Telegram>;
  let http: HttpTestingController;
  let page: HTMLElement;

  /** The page is created with a fast clock (10 ms per second) and, unless asked, no polling of the status. */
  async function create(pollEvery = 100_000, tickMs = 10) {
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [Telegram],
      providers: [
        ...httpTestProviders(),
        { provide: TELEGRAM_TICK_MS, useValue: tickMs },
        { provide: TELEGRAM_POLL_EVERY, useValue: pollEvery },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Telegram);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  }

  async function settle() {
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const status = (linked: boolean, linkedAt: string | null = null) => ({ linked, linkedAt });
  const answerStatus = (body: { linked: boolean; linkedAt: string | null }) =>
    http.match((r) => r.url === STATUS && r.method === 'GET').forEach((r) => r.flush(body));
  const inTenMinutes = () => new Date(Date.now() + 10 * 60_000).toISOString();
  const button = (label: string) =>
    Array.from(page.querySelectorAll('button')).find((b) => b.textContent?.includes(label)) as HTMLButtonElement;

  afterEach(() => {
    fixture?.destroy();   // stops the countdown
    http?.match(() => true).forEach((r) => r.flush(status(false)));   // late polls, if any
    http?.verify();
  });

  it('offers to generate a code when no Telegram account is linked', async () => {
    await create();
    answerStatus(status(false));
    await settle();

    expect(page.querySelector('#not-linked-card')?.textContent).toContain("Aucun compte Telegram n'est associé");
    expect(page.querySelector('#generate')).not.toBeNull();
    expect(page.querySelector('#just-linked')).toBeNull();
  });

  it('shows since when the account is linked', async () => {
    await create();
    answerStatus(status(true, '2026-12-21T09:30:00Z'));
    await settle();

    expect(plain(page.querySelector('#linked-card')?.textContent)).toContain('Un compte Telegram est associé depuis le 21/12/2026');
    expect(page.querySelector('#just-linked')).toBeNull();   // already linked before: no "just linked" message
    expect(plain(page.querySelector('#credit-hint')?.textContent)).toContain('envoyez /credit à votre bot');
    expect(plain(page.querySelector('#credit-hint')?.textContent)).toContain('envoyez /mes_demandes');
  });

  it('shows the code, the command to send to the bot and the time left', async () => {
    await create();
    answerStatus(status(false));
    await settle();
    (page.querySelector('#generate') as HTMLButtonElement).click();
    http.expectOne({ url: CODE, method: 'POST' }).flush({ code: '123456', expiresAt: inTenMinutes() }, { status: 201, statusText: 'Created' });
    await settle();

    expect(plain(page.querySelector('#code')?.textContent)).toBe('123 456');
    expect(page.querySelector('#command')?.textContent).toBe('/lier 123456');
    expect(page.querySelector('#countdown')?.textContent).toMatch(/^(10:00|9:5\d)$/);
  });

  it('asks for only one code when the button is clicked several times', async () => {
    await create();
    answerStatus(status(false));
    await settle();
    const generate = page.querySelector('#generate') as HTMLButtonElement;
    generate.click();
    generate.click();
    generate.click();

    http.expectOne({ url: CODE, method: 'POST' }).flush({ code: '123456', expiresAt: inTenMinutes() }, { status: 201, statusText: 'Created' });
    await settle();
  });

  it('says the code has expired, and offers a new one', async () => {
    await create();
    answerStatus(status(false));
    await settle();
    (page.querySelector('#generate') as HTMLButtonElement).click();
    http.expectOne({ url: CODE, method: 'POST' })
      .flush({ code: '123456', expiresAt: new Date(Date.now() + 150).toISOString() }, { status: 201, statusText: 'Created' });
    await settle();
    expect(page.querySelector('#code')).not.toBeNull();

    await sleep(400);
    await settle();

    expect(page.querySelector('#expired')?.textContent).toContain('Ce code a expiré');
    expect(page.querySelector('#code')).toBeNull();
    expect(button('Nouveau code')).toBeDefined();
  });

  it('notices that the bot has received the code, and shows the account as linked', async () => {
    await create(1);   // the status is asked at every tick
    answerStatus(status(false));
    await settle();
    (page.querySelector('#generate') as HTMLButtonElement).click();
    http.expectOne({ url: CODE, method: 'POST' }).flush({ code: '123456', expiresAt: inTenMinutes() }, { status: 201, statusText: 'Created' });
    await settle();

    await sleep(60);
    answerStatus(status(false));   // not yet
    await settle();
    expect(page.querySelector('#just-linked')).toBeNull();

    await sleep(60);
    answerStatus(status(true, '2026-12-21T10:05:00Z'));   // the bot linked the account
    await settle();

    expect(page.querySelector('#just-linked')?.textContent).toContain('maintenant associé');
    expect(page.querySelector('#code')).toBeNull();
    expect(page.querySelector('#linked-card')).not.toBeNull();
  });

  it('shows the problem when the code cannot be created', async () => {
    await create();
    answerStatus(status(false));
    await settle();
    (page.querySelector('#generate') as HTMLButtonElement).click();
    http.expectOne({ url: CODE, method: 'POST' }).flush('down', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('momentanément indisponible');
    expect((page.querySelector('#generate') as HTMLButtonElement).disabled).toBe(false);
    expect(page.querySelector('#code')).toBeNull();
  });

  it('shows the problem when the status cannot be loaded', async () => {
    await create();
    http.expectOne({ url: STATUS, method: 'GET' }).flush('down', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('momentanément indisponible');
  });

  it('lets a linked customer link another Telegram account', async () => {
    await create();
    answerStatus(status(true, '2026-12-21T09:30:00Z'));
    await settle();
    button('Associer un autre compte Telegram').click();
    http.expectOne({ url: CODE, method: 'POST' }).flush({ code: '654321', expiresAt: inTenMinutes() }, { status: 201, statusText: 'Created' });
    await settle();

    expect(plain(page.querySelector('#code')?.textContent)).toBe('654 321');
  });

  it('asks for a confirmation before unlinking, then unlinks', async () => {
    await create();
    answerStatus(status(true, '2026-12-21T09:30:00Z'));
    await settle();

    button('Dissocier').click();
    await settle();
    http.expectNone({ url: STATUS, method: 'DELETE' });   // nothing is sent before the confirmation
    expect(page.textContent).toContain('Le bot ne reconnaîtra plus votre compte');

    (page.querySelector('#confirm-unlink') as HTMLButtonElement).click();
    http.expectOne({ url: STATUS, method: 'DELETE' }).flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(page.querySelector('#not-linked-card')).not.toBeNull();
    expect(page.querySelector('#linked-card')).toBeNull();
  });

  it('keeps the link when the unlinking is cancelled', async () => {
    await create();
    answerStatus(status(true, '2026-12-21T09:30:00Z'));
    await settle();
    button('Dissocier').click();
    await settle();
    button('Annuler').click();
    await settle();

    http.expectNone({ url: STATUS, method: 'DELETE' });
    expect(page.querySelector('#linked-card')).not.toBeNull();
  });
});
