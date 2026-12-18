import { expect, test } from '@playwright/test';

test('shell displays the sign-in view', async ({ page }) => {
  await page.route('**/auth/session', (route) => route.fulfill({ status: 204 }));
  await page.goto('/');

  await expect(page.getByRole('heading', { name: 'Tere tulemast Microstack Labi.' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Logi sisse' })).toBeVisible();
  await expect(page.getByLabel('Kasutajanimi')).toBeVisible();
  await expect(page.getByLabel('Parool')).toBeVisible();
});

test('shows an error when sign-in fails', async ({ page }) => {
  await page.route('**/auth/session', (route) => route.fulfill({ status: 204 }));
  await page.route('**/auth/token', (route) => route.fulfill({ status: 401, body: '{}' }));
  await page.goto('/');
  await page.getByLabel('Kasutajanimi').fill('vale-kasutaja');
  await page.getByLabel('Parool').fill('vale-parool');
  await page.getByRole('button', { name: 'Logi sisse' }).click();

  await expect(page.getByRole('alert')).toHaveText(
    'Sisselogimine ebaõnnestus. Kontrolli andmeid ja proovi uuesti.',
  );
});
