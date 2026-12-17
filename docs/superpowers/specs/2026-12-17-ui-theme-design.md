# UI theme refresh and dark mode — design

**Date:** 2026-12-17 · **Requested by:** Hamzi (M3) · **Size:** small change (looks only, no behaviour or security change)

## Why
The site looks plain and some parts are hard to read during the live demo: the Admin menu item is vague, the header stacks untidily, the password checklist is shown before anyone types, and the tracking-number example looks like real text. Hamzi wants it neater, more attractive and easier to follow, with dark mode for people who prefer it.

## Goals
1. **Header:** clearer navigation and a tidy account area.
   - Admin gets two items: **Dashboard** (`/admin/dashboard`) and **Assign parcels** (`/admin/parcels`), instead of "Admin".
   - The account items go into one dropdown on the right, showing the email and a role badge (Seller / Rider / Admin), with **Change password** and **Log out** inside it. When logged out, a **Log in** button.
   - A sun/moon button switches light and dark mode.
   - On a narrow screen the menu collapses as before, but arranged in the same order.
2. **Password checklist:** hidden until the field gets its first character. After that it stays visible, even if the field is cleared again, so the user still sees which rules fail. It also shows if the form is submitted while the field is empty.
3. **Tracking box:** the `PT-XXXX-XXXX-XXXX` placeholder is lighter (muted colour, lower opacity), so it reads clearly as an example.
4. **Theme A, "Courier brand":** deep navy header and an orange accent for primary buttons and links. The page has a light grey-blue background, with content in white cards (rounded corners, soft shadow). Headings are clearer, and tables have hover rows.
   - **Status badges have one colour each, on every page:** Registered = grey, Assigned = blue, Out for Delivery = amber, Delivered = green, Failed = red.
   - The home page gets a small hero section with the tracking box.
5. **Dark mode:** uses Bootstrap 5.3.3's built-in colour modes (`data-bs-theme` on `<html>`).
   - The first visit follows the device setting (`prefers-color-scheme`). Clicking the button saves the choice in `localStorage`.
   - A small external script in `<head>` sets the mode before the page draws, so there is no flash.
   - Navy, orange and the status colours have dark-mode variants, all with readable contrast.

## Non-goals
- No changes to controllers, services, routes, security rules, database or text content (apart from the menu labels above).
- No new libraries, web fonts or CDNs. Everything stays local and works offline.

## Anti-goals (a failure even if it looks nice)
- Any inline `<script>` or `th:utext`. All scripts stay external files, ready for a future strict CSP header.
- Hiding a security control, or relying on the menu for access. Links stay convenience only.
- Existing tests or the Playwright e2e flows breaking. All must pass after the change.
- Unreadable text in either mode, especially the status badges and alerts.

## Approaches
1. **Bootstrap's built-in colour modes plus our brand variables (chosen).** It needs the least code, every Bootstrap component switches automatically, and the user can pick the mode. The cost is one small JS file.
2. Hand-written CSS for every colour in both modes. Full control, but much more CSS, and missed spots (white boxes on a dark page) are likely.
3. CSS `prefers-color-scheme` only, with no toggle. No script needed, but users can't choose. Rejected because Hamzi asked for dark mode "when people prefer that".

## Left to the builder (my calls)
- Exact colour values. Navy is around `#0f2547` and orange around `#f97316`; contrast is checked in both modes.
- A small CSS-only icon for the toggle button (no icon font).
- Status colour mapping: a `status-<ENUM>` class on the badge, added with `th:classappend`, plus CSS. The public tracking page currently passes only the label, so it may need the enum name as well, read-only, in the view model.
- The order of items inside the collapsed mobile menu.
