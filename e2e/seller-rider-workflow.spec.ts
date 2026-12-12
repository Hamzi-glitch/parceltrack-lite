import { expect, test, Page } from '@playwright/test';

async function loginAndChange(page: Page, email: string, oldPassword: string, newPassword: string) {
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

async function logout(page: Page) {
  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL(/\/login\?logout/);
}

test('Seller registers, Admin assigns, and Rider updates a parcel', async ({ page }) => {
  await loginAndChange(page, 'seller@parceltrack.local', 'Seller12345!', 'Seller12345!');
  await page.goto('/seller/parcels/new');
  await page.getByLabel('Recipient name').fill('Demo Recipient');
  await page.getByLabel('Recipient phone').fill('0123456789');
  await page.getByLabel('Recipient address').fill('Week 3 demo address');
  await page.getByLabel('Weight (kg)').fill('1.50');
  await page.getByRole('button', { name: 'Register parcel' }).click();
  await expect(page).toHaveURL(/\/seller\/parcels\/\d+/);
  await expect(page.getByText('Demo Recipient')).toBeVisible();
  await logout(page);

  await loginAndChange(page, 'admin@parceltrack.local', 'Admin12345!', 'Admin12345!');
  await page.goto('/admin/parcels');
  await expect(page.getByRole('heading', { name: 'Assign parcels to Riders' })).toBeVisible();
  const firstRow = page.locator('tbody tr').first();
  await firstRow.getByRole('combobox').selectOption({ label: 'Rider User' });
  await firstRow.getByRole('button', { name: 'Assign' }).click();
  await expect(page).toHaveURL(/\/admin\/parcels/);
  await logout(page);

  await loginAndChange(page, 'rider@parceltrack.local', 'Rider12345!', 'Rider12345!');
  await page.goto('/rider/parcels');
  await page.locator('tbody tr').first().getByRole('link').first().click();
  await page.getByLabel('New status').selectOption('OUT_FOR_DELIVERY');
  await page.getByRole('button', { name: 'Save status' }).click();
  await expect(page.locator('dl').getByText('Out for Delivery', { exact: true })).toBeVisible();
});
