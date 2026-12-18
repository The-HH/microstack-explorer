import { expect, test } from '@playwright/test';
import { appUrls } from './environment';

test('an authorized user can play and pause the Garfield animation', async ({ page }) => {
  await page.route('**/api/auth/session', (route) =>
    route.fulfill({ json: { accessToken: 'test-token' } }),
  );
  await page.route('**/api/users/me/features', (route) => route.fulfill({ json: ['garfield'] }));

  await page.goto(appUrls.garfield);

  const image = page.getByRole('img', { name: 'Garfield mängib trumme' });
  await expect(page.getByRole('heading', { name: 'Drum and bass' })).toBeVisible();
  await expect(image).toHaveAttribute('src', /\.jpg$/);
  await page.getByRole('button', { name: 'Mängi' }).click();
  await expect(image).toHaveAttribute('src', /\.gif$/);
  await page.getByRole('button', { name: 'Puhka' }).click();
  await expect(image).toHaveAttribute('src', /\.jpg$/);
});
