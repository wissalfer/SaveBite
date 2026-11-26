import { provideHttpClient, withInterceptors, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { ApiService } from './api.service';
import { authInterceptor } from './auth.interceptor';
import { AuthResponse } from './models';

describe('ApiService', () => {
  let api: ApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        ApiService,
        provideHttpClient(withXhr(), withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    api = TestBed.inject(ApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    localStorage.clear();
  });

  it('envoie les identifiants au point de connexion', () => {
    const credentials = { email: 'client@example.test', password: 'mot-de-passe-test' };
    let response: AuthResponse | undefined;

    api.login(credentials.email, credentials.password).subscribe((result) => {
      response = result;
    });

    const request = http.expectOne('/api/auth/login');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual(credentials);
    request.flush({
      token: 'token-de-test',
      user: { id: 7, name: 'Client test', email: credentials.email, role: 'CUSTOMER' },
    } satisfies AuthResponse);
    expect(response?.user.email).toBe(credentials.email);
  });

  it('enregistre puis efface la session locale', () => {
    const session: AuthResponse = {
      token: 'token-de-test',
      user: { id: 7, name: 'Client test', email: 'client@example.test', role: 'CUSTOMER' },
    };

    api.saveSession(session);
    expect(localStorage.getItem('savebite-token')).toBe(session.token);
    expect(api.user()).toEqual(session.user);

    api.logout();
    expect(localStorage.getItem('savebite-token')).toBeNull();
    expect(localStorage.getItem('savebite-user')).toBeNull();
    expect(api.user()).toBeNull();
  });

  it('ajoute le jeton aux requêtes authentifiées', () => {
    localStorage.setItem('savebite-token', 'token-de-test');

    api.myReservations().subscribe();

    const request = http.expectOne('/api/reservations/mine');
    expect(request.request.headers.get('Authorization')).toBe('Bearer token-de-test');
    request.flush([]);
  });
});
