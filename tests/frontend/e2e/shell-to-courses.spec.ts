import { expect, test } from '@playwright/test';
import { appUrls } from './environment';

test('a signed-in user opens an assigned course from the shell', async ({ page }) => {
  let coursesMfeLoaded = false;

  await page.route('**/api/auth/session', (route) =>
    route.fulfill(
      coursesMfeLoaded ? { json: { accessToken: 'course-access-token' } } : { status: 204 },
    ),
  );
  await page.route('**/api/auth/token', (route) =>
    route.fulfill({ json: { accessToken: 'shell-access-token' } }),
  );
  await page.route('**/api/auth/logout', (route) => route.fulfill({ status: 204 }));
  await page.route('**/api/users/me/features', (route) => route.fulfill({ json: ['courses'] }));
  await page.route('**/api/users/me', (route) => route.fulfill({ json: { role: 'USER' } }));
  await page.route('**/api/courses', (route) => route.fulfill({ json: ['JAVA-101'] }));
  await page.route('**/api/courses/JAVA-101', (route) =>
    route.fulfill({ json: { courseId: 'JAVA-101', message: 'Java algkursus' } }),
  );

  await page.goto(appUrls.shell);
  await page.getByLabel('Kasutajanimi').fill('student');
  await page.getByLabel('Parool').fill('test-password');
  await page.getByRole('button', { name: 'Logi sisse' }).click();

  const coursesLink = page.getByRole('link', { name: 'Kursused', exact: true });
  await expect(coursesLink).toBeVisible();
  coursesMfeLoaded = true;
  await coursesLink.click();

  await expect(page).toHaveURL(appUrls.courses);
  await expect(page.getByRole('heading', { name: 'Minu kursused' })).toBeVisible();
  await expect(page.getByText('JAVA-101')).toBeVisible();
  await expect(page.getByText('Java algkursus')).toBeVisible();

  await page.getByRole('button', { name: /Logi/ }).click();
  await expect(page).toHaveURL(appUrls.shell);
  await expect(page.getByRole('heading', { name: 'Logi sisse' })).toBeVisible();
});
