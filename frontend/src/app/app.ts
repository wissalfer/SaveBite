import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, OnInit, computed, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from './api.service';
import {
  AdminDashboard, AdminUser, AuditEntry, Basket, BasketDraft, Dashboard, Reservation, StoreProfile,
} from './models';

@Component({
  selector: 'app-root',
  imports: [CommonModule, FormsModule],
  templateUrl: './app.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './app.css',
})
export class App implements OnInit {
  get user() {
    return this.api.user;
  }
  readonly isMerchant = computed(() => this.user()?.role === 'MERCHANT');
  readonly isCustomer = computed(() => this.user()?.role === 'CUSTOMER');
  readonly isAdmin = computed(() => this.user()?.role === 'ADMIN');
  readonly baskets = signal<Basket[]>([]);
  readonly merchantBaskets = signal<Basket[]>([]);
  readonly reservations = signal<Reservation[]>([]);
  readonly merchantReservations = signal<Reservation[]>([]);
  readonly adminUsers = signal<AdminUser[]>([]);
  readonly adminDashboard = signal<AdminDashboard | null>(null);
  readonly adminAudit = signal<AuditEntry[]>([]);
  readonly adminStores = signal<StoreProfile[]>([]);
  readonly storeProfile = signal<StoreProfile | null>(null);
  readonly basketHasMore = signal(false);
  readonly dashboard = signal<Dashboard | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');

  authMode: 'login' | 'register' = 'login';
  selectedRole = 'CUSTOMER';
  email = '';
  password = '';
  name = '';
  businessName = '';
  city = '';
  address = '';
  searchCity = '';
  searchCategory = '';
  dashboardFrom = '';
  dashboardTo = '';
  pickupCode = '';
  suggestionText = '';
  editingBasketId: number | null = null;
  editingAdminId: number | null = null;
  adminForm = this.emptyAdminForm();
  private basketPage = 0;
  draft: BasketDraft = this.emptyDraft();

  constructor(private readonly api: ApiService) {}

  ngOnInit(): void {
    this.loadBaskets();
    this.loadRoleData();
  }

  setAuthMode(mode: 'login' | 'register'): void {
    this.authMode = mode;
    this.error.set('');
  }

  submitAuth(): void {
    this.error.set('');
    this.busy.set(true);
    const request = this.authMode === 'login'
      ? this.api.login(this.email, this.password)
      : this.api.register({
          name: this.name,
          email: this.email,
          password: this.password,
          role: this.selectedRole,
          businessName: this.businessName,
          city: this.city,
          address: this.address,
        });
    request.subscribe({
      next: (session) => {
        this.api.saveSession(session);
        this.password = '';
        this.busy.set(false);
        this.notice.set('Bienvenue sur SaveBite !');
        this.loadRoleData();
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  logout(): void {
    this.api.logout();
    this.merchantBaskets.set([]);
    this.reservations.set([]);
    this.merchantReservations.set([]);
    this.adminUsers.set([]);
    this.adminDashboard.set(null);
    this.dashboard.set(null);
    this.storeProfile.set(null);
    this.adminAudit.set([]);
    this.adminStores.set([]);
    this.notice.set('Vous êtes déconnecté.');
  }

  search(): void {
    this.loadBaskets();
  }

  loadMoreBaskets(): void {
    if (!this.basketHasMore()) return;
    this.loadBaskets(false);
  }

  reserve(basket: Basket): void {
    this.error.set('');
    this.api.reserve(basket.id).subscribe({
      next: (reservation) => {
        this.reservations.update((items) => [reservation, ...items]);
        this.notice.set(`Panier réservé ! Votre code de retrait est ${reservation.pickupCode}.`);
        this.loadBaskets();
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  cancel(reservation: Reservation): void {
    this.api.cancelReservation(reservation.id).subscribe({
      next: () => {
        this.reservations.update((items) => items.map((item) =>
          item.id === reservation.id ? { ...item, status: 'CANCELLED' } : item));
        this.notice.set('Réservation annulée, le panier est de nouveau disponible.');
        this.loadBaskets();
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  publish(): void {
    this.error.set('');
    const request = this.editingBasketId === null
      ? this.api.publishBasket(this.draft)
      : this.api.updateBasket(this.editingBasketId, this.draft);
    request.subscribe({
      next: (basket) => {
        this.merchantBaskets.update((items) => this.editingBasketId === null
          ? [basket, ...items]
          : items.map((item) => item.id === basket.id ? basket : item));
        this.draft = this.emptyDraft();
        this.editingBasketId = null;
        this.notice.set('Votre panier est enregistré.');
        this.loadBaskets();
        this.loadDashboard();
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  editBasket(basket: Basket): void {
    this.editingBasketId = basket.id;
    this.draft = {
      title: basket.title,
      description: basket.description,
      category: basket.category,
      quantity: basket.quantity,
      originalPrice: basket.originalPrice,
      price: basket.price,
      pickupStart: this.toLocalInput(new Date(basket.pickupStart)),
      pickupEnd: this.toLocalInput(new Date(basket.pickupEnd)),
    };
    this.suggestionText = '';
    document.getElementById('merchant-form')?.scrollIntoView({ behavior: 'smooth' });
  }

  deleteBasket(basket: Basket): void {
    if (!window.confirm(`Supprimer le panier « ${basket.title} » ?`)) return;
    this.api.deleteBasket(basket.id).subscribe({
      next: () => {
        this.merchantBaskets.update((items) => items.filter((item) => item.id !== basket.id));
        this.notice.set('Panier supprimé.');
        this.loadBaskets();
        this.loadDashboard();
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  saveStoreProfile(): void {
    const profile = {
      businessName: this.businessName,
      city: this.city,
      address: this.address,
    };
    const request = this.storeProfile() ? this.api.updateStore(profile) : this.api.createStore(profile);
    request.subscribe({
      next: (profile) => {
        this.storeProfile.set(profile);
        this.notice.set('Fiche commerce mise à jour.');
        this.loadBaskets();
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  deleteStoreProfile(): void {
    if (this.merchantBaskets().length > 0) return;
    if (!window.confirm('Supprimer la fiche de votre commerce ?')) return;
    this.api.deleteStore().subscribe({
      next: () => {
        this.storeProfile.set(null);
        this.notice.set('Fiche commerce supprimée.');
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  applyDashboardFilters(): void {
    if (this.isMerchant()) this.loadDashboard();
    if (this.isAdmin()) this.loadAdminDashboard();
  }

  cancelEdit(): void {
    this.editingBasketId = null;
    this.draft = this.emptyDraft();
    this.suggestionText = '';
  }

  suggestPrice(): void {
    this.error.set('');
    this.api.suggestPrice(
      this.draft.category,
      this.draft.originalPrice,
      this.draft.quantity,
      this.draft.pickupEnd,
    ).subscribe({
      next: (result) => {
        this.draft.price = result.suggestedPrice;
        this.suggestionText = `Suggestion : ${result.minDiscountPercent} à ${result.maxDiscountPercent} % de remise. Prix conseillé : ${result.suggestedPrice.toFixed(2)} TND. Vous pouvez le modifier.`;
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  confirmPickup(): void {
    this.api.confirmPickup(this.pickupCode).subscribe({
      next: (reservation) => {
        this.merchantReservations.update((items) => items.map((item) =>
          item.id === reservation.id ? reservation : item));
        this.pickupCode = '';
        this.notice.set('Retrait confirmé. Merci de lutter contre le gaspillage !');
        this.loadDashboard();
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  toggleSuspension(account: AdminUser): void {
    this.api.setSuspension(account.id, !account.suspended).subscribe({
      next: (updated) => this.adminUsers.update((items) =>
        items.map((item) => item.id === updated.id ? updated : item)),
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  saveAdminUser(): void {
    const request = this.editingAdminId === null
      ? this.api.createAdminUser({
          name: this.adminForm.name,
          email: this.adminForm.email,
          password: this.adminForm.password,
          role: this.adminForm.role,
          businessName: this.adminForm.businessName,
          city: this.adminForm.city,
          address: this.adminForm.address,
        })
      : this.api.updateAdminUser(this.editingAdminId, {
          name: this.adminForm.name,
          businessName: this.adminForm.businessName,
          city: this.adminForm.city,
          address: this.adminForm.address,
        });
    request.subscribe({
      next: (account) => {
        this.adminUsers.update((items) => this.editingAdminId === null
          ? [account, ...items]
          : items.map((item) => item.id === account.id ? account : item));
        this.notice.set(this.editingAdminId === null ? 'Compte créé.' : 'Compte mis à jour.');
        this.cancelAdminEdit();
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  editAdminUser(account: AdminUser): void {
    this.editingAdminId = account.id;
    this.adminForm = {
      ...this.emptyAdminForm(),
      name: account.name,
      role: account.role === 'MERCHANT' ? 'MERCHANT' : 'CUSTOMER',
      businessName: account.businessName ?? '',
      city: account.city ?? '',
    };
  }

  cancelAdminEdit(): void {
    this.editingAdminId = null;
    this.adminForm = this.emptyAdminForm();
  }

  deleteAdminUser(account: AdminUser): void {
    if (account.role === 'ADMIN' || !window.confirm(`Supprimer le compte ${account.email} ?`)) return;
    this.api.deleteAdminUser(account.id).subscribe({
      next: () => {
        this.adminUsers.update((items) => items.filter((item) => item.id !== account.id));
        this.notice.set('Compte supprimé.');
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  canCancel(reservation: Reservation): boolean {
    return reservation.status === 'RESERVED' && new Date(reservation.basket.pickupStart) > new Date();
  }

  private loadBaskets(reset = true): void {
    if (reset) this.basketPage = 0;
    this.api.basketPage(this.searchCity, this.searchCategory, this.basketPage).subscribe({
      next: (response) => {
        const items = response.body ?? [];
        this.baskets.update((current) => reset ? items : [...current, ...items]);
        const totalPages = Number(response.headers.get('X-Total-Pages') ?? 0);
        this.basketPage += 1;
        this.basketHasMore.set(this.basketPage < totalPages);
      },
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  private loadRoleData(): void {
    const role = this.user()?.role;
    if (role === 'CUSTOMER') {
      this.api.myReservations().subscribe({
        next: (items) => this.reservations.set(items),
        error: (error: HttpErrorResponse) => this.fail(error),
      });
    } else if (role === 'MERCHANT') {
      this.api.merchantBaskets().subscribe({
        next: (items) => this.merchantBaskets.set(items),
        error: (error: HttpErrorResponse) => this.fail(error),
      });
      this.api.merchantReservations().subscribe({
        next: (items) => this.merchantReservations.set(items),
        error: (error: HttpErrorResponse) => this.fail(error),
      });
      this.api.store().subscribe({
        next: (profile) => {
          this.storeProfile.set(profile);
          this.businessName = profile.businessName;
          this.city = profile.city;
          this.address = profile.address ?? '';
        },
        error: (error: HttpErrorResponse) => this.fail(error),
      });
      this.loadDashboard();
    } else if (role === 'ADMIN') {
      this.api.adminUsers().subscribe({
        next: (items) => this.adminUsers.set(items),
        error: (error: HttpErrorResponse) => this.fail(error),
      });
      this.loadAdminDashboard();
      this.api.adminAudit().subscribe({
        next: (items) => this.adminAudit.set(items),
        error: (error: HttpErrorResponse) => this.fail(error),
      });
      this.api.adminStores().subscribe({
        next: (items) => this.adminStores.set(items),
        error: (error: HttpErrorResponse) => this.fail(error),
      });
    }
  }

  private loadDashboard(): void {
    this.api.dashboard(this.dashboardFrom, this.dashboardTo).subscribe({
      next: (data) => this.dashboard.set(data),
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  private loadAdminDashboard(): void {
    this.api.adminDashboard(this.dashboardFrom, this.dashboardTo).subscribe({
      next: (data) => this.adminDashboard.set(data),
      error: (error: HttpErrorResponse) => this.fail(error),
    });
  }

  private fail(error: HttpErrorResponse): void {
    this.busy.set(false);
    this.error.set(error.error?.message ?? 'Une erreur est survenue. Vérifiez votre connexion puis réessayez.');
  }

  private emptyDraft(): BasketDraft {
    const start = new Date(Date.now() + 60 * 60 * 1000);
    const end = new Date(Date.now() + 2 * 60 * 60 * 1000);
    return {
      title: '',
      description: '',
      category: 'Boulangerie',
      quantity: 1,
      originalPrice: 10,
      price: 6,
      pickupStart: this.toLocalInput(start),
      pickupEnd: this.toLocalInput(end),
    };
  }

  private emptyAdminForm(): {
    name: string; email: string; password: string; role: 'CUSTOMER' | 'MERCHANT';
    businessName: string; city: string; address: string;
  } {
    return { name: '', email: '', password: '', role: 'CUSTOMER', businessName: '', city: '', address: '' };
  }

  private toLocalInput(date: Date): string {
    const local = new Date(date.getTime() - date.getTimezoneOffset() * 60_000);
    return local.toISOString().slice(0, 16);
  }
}
