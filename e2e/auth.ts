import { expect, Page } from '@playwright/test';

/**
 * Demo accounts start with a temporary password and must change it on first login (#7).
 * The new password has to differ from the temporary one (#22), so each account gets a
 * fixed "changed" password. Once an account has been changed (earlier test or earlier run
 * against the same database), the temporary password is rejected and we log in with the
 * changed one instead. That costs one failed attempt, well under the lockout limit of five.
 */
export const DEMO_ACCOUNTS = {
  seller: { email: 'seller@parceltrack.local', temporary: 'Seller12345!', changed: 'SellerE2e-2026!' },
  rider: { email: 'rider@parceltrack.local', temporary: 'Rider12345!', changed: 'RiderE2e-2026!' },
  admin: { email: 'admin@parceltrack.local', temporary: 'Admin12345!', changed: 'AdminE2e-2026!' },
} as const;

type DemoAccount = (typeof DEMO_ACCOUNTS)[keyof typeof DEMO_ACCOUNTS];

async function submitLogin(page: Page, email: string, password: string) {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await page.waitForLoadState('networkidle');
}

export async function loginAs(page: Page, account: DemoAccount) {
  await submitLogin(page, account.email, account.temporary);

  if (page.url().includes('/login?error')) {
    await submitLogin(page, account.email, account.changed);
    await expect(page).not.toHaveURL(/\/login/);
    return;
  }

  if (page.url().endsWith('/change-password')) {
    await page.getByLabel('Current password').fill(account.temporary);
    await page.getByLabel('New password', { exact: true }).fill(account.changed);
    await page.getByLabel('Confirm new password', { exact: true }).fill(account.changed);
    await page.getByRole('button', { name: 'Change password' }).click();
    await expect(page).not.toHaveURL(/\/change-password/);
  }
}
