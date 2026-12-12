import { expect, test } from '@playwright/test';

test('invalid and SQL-injection-style login attempts fail normally', async ({ page }) => {
  await page.goto('/login');
  await page.getByLabel('Email').fill('locked-demo@parceltrack.local');
  await page.getByLabel('Password').fill('WrongPassword123!');
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page).toHaveURL(/\/login\?error/);
  await expect(page.getByText('Invalid email or password.')).toBeVisible();

  await page.getByLabel('Email').fill("' OR '1'='1");
  await page.getByLabel('Password').fill('anything');
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page).toHaveURL(/\/login\?error/);
});
