import { expect, test, Page } from '@playwright/test';
import { DEMO_ACCOUNTS, loginAs } from './auth';

async function logout(page: Page) {
  // Log out sits in the account menu in the header.
  await page.getByRole('button', { name: 'Account menu' }).click();
  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL(/\/login\?logout/);
}

test('Seller registers, Admin assigns, and Rider updates a parcel', async ({ page }) => {
  await loginAs(page, DEMO_ACCOUNTS.seller);
  await page.goto('/seller/parcels/new');
  await page.getByLabel('Recipient name').fill('Demo Recipient');
  await page.getByLabel('Recipient phone').fill('0123456789');
  await page.getByLabel('Recipient address').fill('Week 3 demo address');
  await page.getByLabel('Weight (kg)').fill('1.50');
  await page.getByRole('button', { name: 'Register parcel' }).click();
  await expect(page).toHaveURL(/\/seller\/parcels\/\d+/);
  await expect(page.getByText('Demo Recipient')).toBeVisible();
  await logout(page);

  await loginAs(page, DEMO_ACCOUNTS.admin);
  await page.goto('/admin/parcels');
  await expect(page.getByRole('heading', { name: 'Assign parcels to Riders' })).toBeVisible();
  const firstRow = page.locator('tbody tr').first();
  await firstRow.getByRole('combobox').selectOption({ label: 'Rider User' });
  await firstRow.getByRole('button', { name: 'Assign' }).click();
  await expect(page).toHaveURL(/\/admin\/parcels/);
  await logout(page);

  await loginAs(page, DEMO_ACCOUNTS.rider);
  await page.goto('/rider/parcels');
  await page.locator('tbody tr').first().getByRole('link').first().click();
  await page.getByLabel('New status').selectOption('OUT_FOR_DELIVERY');
  await page.getByRole('button', { name: 'Save status' }).click();
  await expect(page.locator('dl').getByText('Out for Delivery', { exact: true })).toBeVisible();
});
