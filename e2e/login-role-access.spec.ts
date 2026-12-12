import { expect, test } from '@playwright/test';
import { DEMO_ACCOUNTS, loginAs } from './auth';

test('Seller role is isolated and seller login reaches seller parcels', async ({ page }) => {
  await loginAs(page, DEMO_ACCOUNTS.seller);
  await expect(page).toHaveURL(/\/seller\/parcels/);

  const adminResponse = await page.goto('/admin/dashboard');
  expect(adminResponse?.status()).toBe(403);
});
