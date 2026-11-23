export type UserRole = 'CUSTOMER' | 'MERCHANT' | 'ADMIN';

export interface User {
  id: number;
  name: string;
  email: string;
  role: UserRole;
  businessName?: string;
  city?: string;
  address?: string;
}

export interface AuthResponse {
  token: string;
  user: User;
}

export interface Basket {
  id: number;
  title: string;
  description: string;
  category: string;
  quantity: number;
  availableQuantity: number;
  originalPrice: number;
  price: number;
  pickupStart: string;
  pickupEnd: string;
  businessName: string;
  city: string;
  address?: string;
}

export interface BasketDraft {
  title: string;
  description: string;
  category: string;
  quantity: number;
  originalPrice: number;
  price: number;
  pickupStart: string;
  pickupEnd: string;
}

export interface Reservation {
  id: number;
  basket: Basket;
  pickupCode: string;
  status: 'RESERVED' | 'PICKED_UP' | 'CANCELLED';
  createdAt: string;
}

export interface PriceSuggestion {
  minDiscountPercent: number;
  maxDiscountPercent: number;
  suggestedPrice: number;
}

export interface Dashboard {
  basketsPublished: number;
  basketsReserved: number;
  basketsAvailable: number;
  from?: string;
  to?: string;
}

export interface AdminUser extends User {
  suspended: boolean;
}

export interface AdminDashboard {
  accounts: number;
  customers: number;
  merchants: number;
  suspendedAccounts: number;
  stores: number;
  baskets: number;
  reservations: number;
  from?: string;
  to?: string;
}

export interface StoreProfile {
  id: number;
  ownerId: number;
  businessName: string;
  city: string;
  address?: string;
}

export interface AuditEntry {
  id: number;
  actorEmail: string;
  action: string;
  entityType: string;
  entityId?: number;
  details?: string;
  createdAt: string;
}
