import { expect, test } from '@playwright/test';
import { appUrls } from './environment';

test('loads meter point consumption and allows changing the time range', async ({ page }) => {
  const now = new Date('2026-11-18T10:00:00+02:00');
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  const dayKey = `${year}-${month}-${day}`;

  await page.clock.install({ time: now });
  await page.route('**/api/auth/session', (route) =>
    route.fulfill({ json: { accessToken: 'test-token' } }),
  );
  await page.route('**/api/users/me/features', (route) => route.fulfill({ json: ['electricity'] }));
  await page.route('**/api/electricity', (route) => route.fulfill({ json: ['EE-TEST-EIC'] }));
  await page.route('**/api/electricity/consumption**', (route) =>
    route.fulfill({
      json: {
        measurementPoint: { id: 1, eic: 'EE-TEST-EIC', name: 'Testpunkt', location: 'Tallinn' },
        startDate: `${year}-${month}-01`,
        endDate: dayKey,
        consumptionByYears: {
          [year]: {
            consumptionSum: 4.2,
            consumptionByMonths: {
              [`${year}-${month}`]: {
                consumptionSum: 4.2,
                consumptionByDays: {
                  [dayKey]: {
                    consumptionSum: 4.2,
                    hourConsumptionIntervals: { '10': 4.2 },
                  },
                },
              },
            },
          },
        },
      },
    }),
  );

  await page.goto(appUrls.electricity);

  await expect(page.getByRole('heading', { name: 'Mõõtepunkt' })).toBeVisible();
  await expect(page.getByText('EE-TEST-EIC')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Elektritarbimine ja kulu' })).toBeVisible();

  await page.getByText('Vaata graafiku andmetabelit').click();
  const dataRow = page.getByRole('row').filter({ hasText: '4.200' });
  await expect(dataRow).toContainText('1.89');

  const priceInput = page.getByRole('textbox', {
    name: 'Hind eurosentides kilovatt-tunni kohta',
  });
  await priceInput.fill('50');
  await expect(dataRow).toContainText('2.10');

  await priceInput.fill('1001');
  await expect(priceInput).toHaveValue('50');
  await expect(
    page.getByText('Sisesta täisarv vahemikus 0–1000 senti kilovatt-tunni kohta.', {
      exact: true,
    }),
  ).toBeAttached();

  const weekButton = page.getByRole('button', { name: 'Nädal' });
  await weekButton.click();
  await expect(weekButton).toHaveAttribute('aria-pressed', 'true');
});
