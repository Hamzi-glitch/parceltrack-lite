import { expect, test, Page } from '@playwright/test';

async function loginAndChangePassword(page: Page, email: string, oldPassword: string, newPassword: string) {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(oldPassword);
  await page.getByRole('button', { name: 'Log in' }).click();

  if (page.url().endsWith('/change-password')) {
    await page.getByLabel('Current password').fill(oldPassword);
    await page.getByLabel('New password', { exact: true }).fill(newPassword);
    await page.getByLabel('Confirm new password', { exact: true }).fill(newPassword);
    await page.getByRole('button', { name: 'Change password' }).click();
  }
}

test('Seller role is isolated and seller login reaches seller parcels', async ({ page }) => {
  await loginAndChangePassword(page, 'seller@parceltrack.local', 'Seller12345!', 'Seller12345!');
  await expect(page).toHaveURL(/\/seller\/parcels/);

  const adminResponse = await page.goto('/admin/dashboard');
  expect(adminResponse?.status()).toBe(403);
});
