import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { API_URL } from '../config';
import { AppNotification } from '../model/credit.model';
import { NotificationsService } from '../services/notifications.service';
import { httpTestProviders, plain } from '../testing/http-test-setup';
import { Notifications } from './notifications';

const accepted: AppNotification = {
  id: 1, reference: 'CR-AAAAAAAA', decision: 'ACCEPTED', reason: 'Revenus suffisants', amount: 25000,
  durationMonths: 24, decidedBy: 'advisor1', decidedAt: '2026-12-21T12:00:00Z', createdAt: '2026-12-21T12:00:01Z', read: false,
};
const refused: AppNotification = {
  ...accepted, id: 2, reference: 'CR-BBBBBBBB', decision: 'REFUSED', reason: "Taux d'endettement trop élevé", read: true,
};

describe('Notifications', () => {
  let fixture: ComponentFixture<Notifications>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Notifications],
      providers: [...httpTestProviders()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Notifications);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function settle() {
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('tells the customer the decision on each request, with the reason', async () => {
    http.expectOne(`${API_URL}/notifications/mine`).flush([accepted, refused]);
    await settle();

    const items = Array.from(page.querySelectorAll('.list-group-item')).map((i) => plain(i.textContent));
    expect(items.length).toBe(2);
    expect(items[0]).toContain('Votre demande CR-AAAAAAAA de 25 000,00 MAD sur 24 mois a été acceptée.');
    expect(items[0]).toContain('Motif : Revenus suffisants');
    expect(items[0]).toContain('Marquer comme lue');
    expect(items[1]).toContain('a été refusée.');
    expect(items[1]).toContain("Motif : Taux d'endettement trop élevé");
    expect(items[1]).toContain('Lue');
  });

  it('updates the counter of the bell with the number of unread notifications', async () => {
    http.expectOne(`${API_URL}/notifications/mine`).flush([accepted, refused]);
    await settle();

    expect(TestBed.inject(NotificationsService).unread()).toBe(1);
  });

  it('marks a notification as read, then reloads the list', async () => {
    http.expectOne(`${API_URL}/notifications/mine`).flush([accepted]);
    await settle();

    (page.querySelector('.list-group-item button') as HTMLButtonElement).click();
    const post = http.expectOne(`${API_URL}/notifications/1/read`);
    expect(post.request.method).toBe('POST');
    post.flush({ ...accepted, read: true });
    http.expectOne(`${API_URL}/notifications/mine`).flush([{ ...accepted, read: true }]);
    await settle();

    expect(plain(page.querySelector('.list-group-item')?.textContent)).toContain('Lue');
    expect(TestBed.inject(NotificationsService).unread()).toBe(0);
  });

  it('says when there is nothing yet', async () => {
    http.expectOne(`${API_URL}/notifications/mine`).flush([]);
    await settle();

    expect(page.querySelector('.alert-info')?.textContent).toContain('Aucune notification');
  });

  it('shows an explanation when the notification service is unavailable', async () => {
    http.expectOne(`${API_URL}/notifications/mine`).flush('down', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(page.querySelector('.alert-danger')?.textContent).toContain('momentanément indisponible');
  });
});
