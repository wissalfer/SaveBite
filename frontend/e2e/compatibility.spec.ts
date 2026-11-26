import { expect, test } from '@playwright/test';
// Vérifie l’affichage, la recherche clavier, les erreurs JavaScript et le débordement mobile.
// Chaque scénario tourne dans Chromium et Firefox.
// Ces E2E ne couvrent pas encore tous les écrans après connexion.
test('marketplace renders, filters, and remains keyboard accessible', async ({ page }) => {
  const pageErrors: string[] = [];
  page.on('pageerror', (error) => pageErrors.push(error.message));

  // Vérifie les titres de la vitrine avant de tester la recherche au clavier.
  await page.goto('/');
  await expect(page.getByRole('heading', { name: /bons produits/i })).toBeVisible();
  await expect(page.getByRole('heading', { name: /belles surprises/i })).toBeVisible();

  const city = page.getByRole('textbox', { name: /ville/i });
  await city.fill('Tunis');
  await city.press('Enter');
  // La recherche doit afficher une liste ou un état vide, sans erreur JavaScript.
  await expect(page.locator('.basket-grid, .empty-state')).toBeVisible();
  await expect(page.getByRole('link', { name: /savebite accueil/i })).toBeVisible();
  expect(pageErrors).toEqual([]);
});

test('mobile layout has no horizontal page overflow', async ({ page }) => {
  // Simule un téléphone étroit et vérifie que la page ne déborde pas horizontalement.
  await page.setViewportSize({ width: 375, height: 812 });
  await page.goto('/');
  await expect(page.getByRole('heading', { name: /bons produits/i })).toBeVisible();

  const pageFitsViewport = await page.evaluate(
    () => document.documentElement.scrollWidth <= document.documentElement.clientWidth,
  );
  expect(pageFitsViewport).toBe(true);
});
