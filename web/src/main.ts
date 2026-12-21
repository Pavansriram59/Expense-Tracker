import { bootstrapApplication } from '@angular/platform-browser';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { environment } from './environments/environment';
import { captureGmailReturn, GMAIL_RETURN } from './app/core/api/gmail-return';
import { authInterceptor } from './app/core/api/session';
import { Component } from '@angular/core';
import { provideRouter, RouterOutlet, withInMemoryScrolling } from '@angular/router';
import { provideAnimationsAsync } from '@angular/platform-browser/animations/async';
import { routes } from './app/app.routes';
import { FINANCE_REPOSITORY } from './app/core/finance-repository';


@Component({ selector: 'app-root', imports: [RouterOutlet], styleUrl: './main.css', templateUrl: './main.html' })
class App {}

async function start(): Promise<void> {
  let callback = captureGmailReturn();
  const demo = environment.dataMode === 'mock'
    ? [{ provide: FINANCE_REPOSITORY, useClass: (await import('./app/mocks/mock-finance-repository')).MockFinanceRepository }]
    : [];
  await bootstrapApplication(App, {
    providers: [
      provideRouter(routes, withInMemoryScrolling({ scrollPositionRestoration: 'top' })),
      provideAnimationsAsync(),
      provideHttpClient(withInterceptors([authInterceptor])),
      { provide: GMAIL_RETURN, useValue: () => {
        const captured = callback;
        callback = { kind: 'none' };
        return captured;
      } },
      ...demo,
    ],
  });
}

void start();
