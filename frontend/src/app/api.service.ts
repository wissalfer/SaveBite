import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Injectable, signal } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AdminDashboard, AdminUser, AuditEntry, AuthResponse, Basket, BasketDraft, Dashboard, PriceSuggestion,
  Reservation, StoreProfile, User,
} from './models';

@Injectable({ providedIn: 'root' })
export class ApiService {
  readonly user = signal<User | null>(this.readUser());

  constructor(private readonly http: HttpClient) {}

  login(email: string, password: string): Observable<AuthResponse> {
    return this.http.post<AuthResponse>('/api/auth/login', { email, password });
  }

  register(data: {
    name: string; email: string; password: string; role: string;
    businessName?: string; city?: string; address?: string;
  }): Observable<AuthResponse> {
    return this.http.post<AuthResponse>('/api/auth/register', data);
  }

  saveSession(response: AuthResponse): void {
    localStorage.setItem('savebite-token', response.token);
    localStorage.setItem('savebite-user', JSON.stringify(response.user));
    this.user.set(response.user);
  }

  logout(): void {
    localStorage.removeItem('savebite-token');
    localStorage.removeItem('savebite-user');
    this.user.set(null);
  }

  basketPage(city = '', category = '', page = 0): Observable<HttpResponse<Basket[]>> {
    let params = new HttpParams().set('page', page).set('size', 12);
    if (city.trim()) params = params.set('city', city.trim());
    if (category.trim()) params = params.set('category', category.trim());
    return this.http.get<Basket[]>('/api/baskets', { params, observe: 'response' });
  }

  merchantBaskets(): Observable<Basket[]> {
    return this.http.get<Basket[]>('/api/merchant/baskets');
  }

  publishBasket(draft: BasketDraft): Observable<Basket> {
    return this.http.post<Basket>('/api/baskets', draft);
  }

  updateBasket(id: number, draft: BasketDraft): Observable<Basket> {
    return this.http.put<Basket>(`/api/baskets/${id}`, draft);
  }

  deleteBasket(id: number): Observable<void> {
    return this.http.delete<void>(`/api/baskets/${id}`);
  }

  reserve(basketId: number): Observable<Reservation> {
    return this.http.post<Reservation>(`/api/baskets/${basketId}/reservations`, {});
  }

  myReservations(): Observable<Reservation[]> {
    return this.http.get<Reservation[]>('/api/reservations/mine');
  }

  merchantReservations(): Observable<Reservation[]> {
    return this.http.get<Reservation[]>('/api/merchant/reservations');
  }

  cancelReservation(id: number): Observable<void> {
    return this.http.delete<void>(`/api/reservations/${id}`);
  }

  confirmPickup(code: string): Observable<Reservation> {
    return this.http.post<Reservation>('/api/merchant/reservations/pickup', { code });
  }

  suggestPrice(category: string, originalPrice: number, remainingQuantity: number, closingTime: string): Observable<PriceSuggestion> {
    return this.http.post<PriceSuggestion>('/api/merchant/price-suggestion', {
      category, originalPrice, remainingQuantity, closingTime,
    });
  }

  dashboard(from = '', to = ''): Observable<Dashboard> {
    let params = new HttpParams();
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<Dashboard>('/api/merchant/dashboard', { params });
  }

  store(): Observable<StoreProfile> {
    return this.http.get<StoreProfile>('/api/merchant/store');
  }

  createStore(profile: Pick<StoreProfile, 'businessName' | 'city' | 'address'>): Observable<StoreProfile> {
    return this.http.post<StoreProfile>('/api/merchant/store', profile);
  }

  updateStore(profile: Pick<StoreProfile, 'businessName' | 'city' | 'address'>): Observable<StoreProfile> {
    return this.http.put<StoreProfile>('/api/merchant/store', profile);
  }

  deleteStore(): Observable<void> {
    return this.http.delete<void>('/api/merchant/store');
  }

  adminUsers(): Observable<AdminUser[]> {
    return this.http.get<AdminUser[]>('/api/admin/users');
  }

  createAdminUser(data: {
    name: string; email: string; password: string; role: 'CUSTOMER' | 'MERCHANT';
    businessName?: string; city?: string; address?: string;
  }): Observable<AdminUser> {
    return this.http.post<AdminUser>('/api/admin/users', data);
  }

  updateAdminUser(id: number, data: {
    name: string; businessName?: string; city?: string; address?: string;
  }): Observable<AdminUser> {
    return this.http.put<AdminUser>(`/api/admin/users/${id}`, data);
  }

  deleteAdminUser(id: number): Observable<void> {
    return this.http.delete<void>(`/api/admin/users/${id}`);
  }

  adminDashboard(from = '', to = ''): Observable<AdminDashboard> {
    let params = new HttpParams();
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<AdminDashboard>('/api/admin/dashboard', { params });
  }

  adminAudit(): Observable<AuditEntry[]> {
    return this.http.get<AuditEntry[]>('/api/admin/audit');
  }

  adminStores(): Observable<StoreProfile[]> {
    return this.http.get<StoreProfile[]>('/api/admin/stores');
  }

  setSuspension(id: number, suspended: boolean): Observable<AdminUser> {
    return this.http.put<AdminUser>(`/api/admin/users/${id}/suspension`, null, {
      params: { suspended },
    });
  }

  private readUser(): User | null {
    const saved = localStorage.getItem('savebite-user');
    if (!saved) return null;
    try {
      return JSON.parse(saved) as User;
    } catch {
      localStorage.removeItem('savebite-user');
      localStorage.removeItem('savebite-token');
      return null;
    }
  }
}
