import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideMarkdown } from 'ngx-markdown';
import { CHAT_URL } from '../config';
import { loadingInterceptor } from '../interceptors/loading.interceptor';
import { Chatbot } from './chatbot';

describe('Chatbot', () => {
  let fixture: ComponentFixture<Chatbot>;
  let http: HttpTestingController;
  let page: HTMLElement;

  async function ask(question: string): Promise<void> {
    const input = page.querySelector('input') as HTMLInputElement;
    input.value = question;
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    fixture.detectChanges();
    (page.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  }

  async function settle(): Promise<void> {
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Chatbot],
      providers: [
        provideHttpClient(withInterceptors([loadingInterceptor])),
        provideHttpClientTesting(),
        provideMarkdown(),
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Chatbot);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('sends the question with a conversation id and renders the markdown answer', async () => {
    await ask('Which accounts does Mohamed have?');

    expect(page.textContent).toContain('Which accounts does Mohamed have?');
    expect(page.textContent).toContain('The assistant is thinking');
    const request = http.expectOne((r) => r.url === `${CHAT_URL}/chat`);
    expect(request.request.params.get('question')).toBe('Which accounts does Mohamed have?');
    expect(request.request.params.get('conversationId')).toBeTruthy();
    request.flush('He has **two** accounts:\n\n- Current\n- Savings');
    await settle();

    expect(page.textContent).not.toContain('The assistant is thinking');
    expect(page.querySelector('markdown strong')?.textContent).toBe('two');
    expect(page.querySelectorAll('markdown li').length).toBe(2);
  });

  it('keeps the same conversation id for the next question', async () => {
    await ask('first');
    const first = http.expectOne((r) => r.url === `${CHAT_URL}/chat`);
    const id = first.request.params.get('conversationId');
    first.flush('ok');
    await settle();

    await ask('second');
    const second = http.expectOne((r) => r.url === `${CHAT_URL}/chat`);
    expect(second.request.params.get('conversationId')).toBe(id);
    second.flush('ok');
    await settle();
  });

  it('shows an error bubble when the agent cannot be reached', async () => {
    await ask('hello');
    http.expectOne((r) => r.url === `${CHAT_URL}/chat`).error(new ProgressEvent('error'));
    await settle();

    expect(page.querySelector('.text-bg-danger')?.textContent).toContain('cannot be reached');
  });

  it('does not send an empty question', async () => {
    await ask('   ');
    http.expectNone((r) => r.url === `${CHAT_URL}/chat`);
    expect(page.querySelectorAll('.bubble').length).toBe(0);
  });

  it('starts a new conversation when asked', async () => {
    await ask('hello');
    http.expectOne((r) => r.url === `${CHAT_URL}/chat`).flush('hi');
    await settle();

    const buttons = Array.from(page.querySelectorAll('button'));
    (buttons.find((b) => b.textContent?.includes('New conversation')) as HTMLButtonElement).click();
    await settle();

    expect(page.querySelectorAll('.bubble').length).toBe(0);
  });
});
