import { expect, Page, test } from '@playwright/test';

interface TestUser {
  id: number;
  name: string;
  email: string;
  role: 'CUSTOMER' | 'MERCHANT' | 'ADMIN';
  businessName?: string;
  city?: string;
}

// Les appels API sont simulés pour ne pas modifier la base Docker pendant les tests.
async function mockApi(page: Page, responses: Record<string, unknown>): Promise<void> {
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (!Object.prototype.hasOwnProperty.call(responses, path)) {
      await route.fulfill({
        status: 501,
        json: { message: `Point API E2E non simulé : ${path}` },
      });
      return;
    }

    const headers = path === '/api/baskets' ? { 'X-Total-Pages': '1' } : undefined;
    await route.fulfill({ status: 200, json: responses[path], headers });
  });
}

async function openAs(page: Page, user: TestUser, responses: Record<string, unknown>): Promise<void> {
  await page.addInitScript((sessionUser) => {
    localStorage.setItem('savebite-token', 'jeton-e2e-simulé');
    localStorage.setItem('savebite-user', JSON.stringify(sessionUser));
  }, user);
  await mockApi(page, responses);
  await page.goto('/');
}

const noBaskets = { '/api/baskets': [] };

test('l’espace client affiche ses réservations après connexion', async ({ page }) => {
  await mockApi(page, {
    ...noBaskets,
    '/api/auth/login': {
      token: 'jeton-e2e-simulé',
      user: {
        id: 7,
        name: 'Client E2E',
        email: 'client-e2e@example.test',
        role: 'CUSTOMER',
      },
    },
    '/api/reservations/mine': [{
      id: 17,
      pickupCode: 'TEST1234',
      status: 'RESERVED',
      createdAt: '2026-11-25T10:00:00',
      basket: {
        id: 21,
        title: 'Panier client E2E',
        businessName: 'Commerce de test',
        pickupStart: '2026-11-26T17:00:00',
        pickupEnd: '2026-11-26T18:00:00',
      },
    }],
  });
  await page.goto('/');
  await page.getByRole('textbox', { name: 'Adresse e-mail' }).fill('client-e2e@example.test');
  await page.getByLabel('Mot de passe').fill('mot-de-passe-e2e');
  await page.getByRole('button', { name: 'Se connecter' }).click();

  await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Mes réservations' })).toBeVisible();
  await expect(page.getByText('Panier client E2E')).toBeVisible();
  await expect(page.getByText('TEST1234')).toBeVisible();
});

test('l’espace commerçant affiche les outils de gestion', async ({ page }) => {
  await openAs(page, {
    id: 8,
    name: 'Commerçant E2E',
    email: 'merchant-e2e@example.test',
    role: 'MERCHANT',
    businessName: 'Commerce E2E',
    city: 'Tunis',
  }, {
    ...noBaskets,
    '/api/merchant/baskets': [{
      id: 31,
      title: 'Panier commerçant E2E',
      description: 'Offre de test',
      category: 'Boulangerie',
      quantity: 2,
      availableQuantity: 2,
      originalPrice: 10,
      price: 6,
      pickupStart: '2026-11-26T17:00:00',
      pickupEnd: '2026-11-26T18:00:00',
      businessName: 'Commerce E2E',
      city: 'Tunis',
    }],
    '/api/merchant/reservations': [],
    '/api/merchant/store': {
      id: 4, ownerId: 8, businessName: 'Commerce E2E', city: 'Tunis',
    },
    '/api/merchant/dashboard': {
      basketsPublished: 1, basketsReserved: 0, basketsAvailable: 1,
    },
  });

  await expect(page.getByRole('heading', { name: "Votre commerce, en un coup d'œil." })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Coordonnées publiques' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Publier le panier' })).toBeVisible();
  await expect(page.getByText('Panier commerçant E2E')).toBeVisible();
});

test('l’espace administrateur affiche la gestion des comptes', async ({ page }) => {
  await openAs(page, {
    id: 9,
    name: 'Admin E2E',
    email: 'admin-e2e@example.test',
    role: 'ADMIN',
  }, {
    ...noBaskets,
    '/api/admin/users': [{
      id: 41,
      name: 'Compte de test',
      email: 'compte-e2e@example.test',
      role: 'CUSTOMER',
      suspended: false,
    }],
    '/api/admin/dashboard': {
      accounts: 1,
      customers: 1,
      merchants: 0,
      suspendedAccounts: 0,
      stores: 0,
      baskets: 0,
      reservations: 0,
    },
    '/api/admin/audit': [],
    '/api/admin/stores': [],
  });

  await expect(page.getByRole('heading', { name: 'Gestion des comptes' })).toBeVisible();
  await expect(page.getByText('compte-e2e@example.test')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Créer le compte' })).toBeVisible();
});
