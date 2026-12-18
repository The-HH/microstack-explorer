import { expect, test } from '@playwright/test';
import { appUrls } from './environment';

test('displays the courses assigned to the user', async ({ page }) => {
  await page.route('**/api/auth/session', (route) =>
    route.fulfill({ json: { accessToken: 'test-token' } }),
  );
  await page.route('**/api/users/me/features', (route) => route.fulfill({ json: ['courses'] }));
  await page.route('**/api/courses', (route) => route.fulfill({ json: ['JAVA-101'] }));
  await page.route('**/api/courses/JAVA-101', (route) =>
    route.fulfill({ json: { courseId: 'JAVA-101', message: 'Java algkursus' } }),
  );

  await page.goto(appUrls.courses);

  await expect(page.getByRole('heading', { name: 'Minu kursused' })).toBeVisible();
  await expect(page.getByText('JAVA-101')).toBeVisible();
  await expect(page.getByText('Java algkursus')).toBeVisible();
});
