import { bootstrapApplication } from '@angular/platform-browser';
import { Component } from '@angular/core';
import { provideRouter, RouterOutlet, withInMemoryScrolling } from '@angular/router';
import { provideAnimationsAsync } from '@angular/platform-browser/animations/async';
import { routes } from './app/app.routes';
import { FINANCE_REPOSITORY } from './app/core/finance-repository';
import { MockFinanceRepository } from './app/mocks/mock-finance-repository';

@Component({ selector: 'app-root', imports: [RouterOutlet], template: '<router-outlet />' })
class App {}

bootstrapApplication(App, {
  providers: [
    provideRouter(routes, withInMemoryScrolling({ scrollPositionRestoration: 'top' })),
    provideAnimationsAsync(),
    { provide: FINANCE_REPOSITORY, useClass: MockFinanceRepository },
  ],
}).catch(error => console.error(error));
