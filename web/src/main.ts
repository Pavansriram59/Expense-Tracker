import { bootstrapApplication } from '@angular/platform-browser';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { environment } from './environments/environment';
import { authInterceptor } from './app/core/api/session';
import { Component } from '@angular/core';
import { provideRouter, RouterOutlet, withInMemoryScrolling } from '@angular/router';
import { provideAnimationsAsync } from '@angular/platform-browser/animations/async';
import { routes } from './app/app.routes';
import { FINANCE_REPOSITORY } from './app/core/finance-repository';


@Component({ selector: 'app-root', imports: [RouterOutlet], template: '<router-outlet />' })
class App {}

async function start(): Promise<void> {
  const demo = environment.dataMode === 'mock'
    ? [{ provide: FINANCE_REPOSITORY, useClass: (await import('./app/mocks/mock-finance-repository')).MockFinanceRepository }]
    : [];
  await bootstrapApplication(App, {
    providers: [
      provideRouter(routes, withInMemoryScrolling({ scrollPositionRestoration: 'top' })),
      provideAnimationsAsync(),
      provideHttpClient(withInterceptors([authInterceptor])),
      ...demo,
    ],
  });
}

void start();
