import { HttpEventType, provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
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

  /** The browser hands the text received so far to Angular as a "download progress" event. */
  async function receive(req: TestRequest, partialText: string): Promise<void> {
    req.event({ type: HttpEventType.DownloadProgress, loaded: partialText.length, partialText });
    await settle();
  }

  const streamRequest = () => http.expectOne((r) => r.url === `${CHAT_URL}/chat/stream`);

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Chatbot],
      providers: [
        provideHttpClient(withFetch(), withInterceptors([loadingInterceptor])),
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

  it('sends the question with a conversation id and shows "thinking" until the first piece arrives', async () => {
    await ask('Which accounts does Mohamed have?');

    expect(page.textContent).toContain('Which accounts does Mohamed have?');
    expect(page.textContent).toContain('The assistant is thinking');
    const req = streamRequest();
    expect(req.request.params.get('question')).toBe('Which accounts does Mohamed have?');
    expect(req.request.params.get('conversationId')).toBeTruthy();
    req.flush('done');
    await settle();
  });

  it('displays the answer progressively and renders the final markdown', async () => {
    await ask('accounts?');
    const req = streamRequest();

    await receive(req, 'He has ');
    expect(page.textContent).not.toContain('The assistant is thinking');
    expect(page.querySelector('markdown')?.textContent).toContain('He has');
    expect(page.querySelector('markdown strong')).toBeNull();

    await receive(req, 'He has **two** accounts:\n\n- Cur');
    expect(page.querySelector('markdown strong')?.textContent).toBe('two');
    // the request is still in progress: the user cannot send another question yet
    expect((page.querySelector('input') as HTMLInputElement).disabled).toBe(true);

    req.flush('He has **two** accounts:\n\n- Current\n- Savings');
    await settle();
    expect(page.querySelectorAll('markdown li').length).toBe(2);
    expect((page.querySelector('input') as HTMLInputElement).disabled).toBe(false);
  });

  it('keeps the same conversation id for the next question', async () => {
    await ask('first');
    const first = streamRequest();
    const id = first.request.params.get('conversationId');
    first.flush('ok');
    await settle();

    await ask('second');
    const second = streamRequest();
    expect(second.request.params.get('conversationId')).toBe(id);
    second.flush('ok');
    await settle();
  });

  it('shows an error bubble when the agent cannot be reached', async () => {
    await ask('hello');
    streamRequest().error(new ProgressEvent('error'));
    await settle();

    expect(page.querySelector('.text-bg-danger')?.textContent).toContain('cannot be reached');
    expect(page.textContent).not.toContain('The assistant is thinking');
  });

  it('keeps the part of the answer already received when the stream fails', async () => {
    await ask('hello');
    const req = streamRequest();
    await receive(req, 'Here is the be');
    req.error(new ProgressEvent('error'));
    await settle();

    expect(page.querySelector('markdown')?.textContent).toContain('Here is the be');
    expect(page.querySelector('.text-bg-danger')?.textContent).toContain('cannot be reached');
  });

  it('reports an empty answer', async () => {
    await ask('hello');
    streamRequest().flush('');
    await settle();

    expect(page.querySelector('.text-bg-danger')?.textContent).toContain('empty answer');
  });

  it('does not send an empty question', async () => {
    await ask('   ');
    http.expectNone((r) => r.url === `${CHAT_URL}/chat/stream`);
    expect(page.querySelectorAll('.bubble').length).toBe(0);
  });

  it('starts a new conversation when asked', async () => {
    await ask('hello');
    streamRequest().flush('hi');
    await settle();

    const buttons = Array.from(page.querySelectorAll('button'));
    (buttons.find((b) => b.textContent?.includes('New conversation')) as HTMLButtonElement).click();
    await settle();

    expect(page.querySelectorAll('.bubble').length).toBe(0);
  });
});
