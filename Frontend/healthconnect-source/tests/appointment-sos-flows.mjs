import { chromium } from 'playwright';
import assert from 'node:assert/strict';

const base = 'http://127.0.0.1:4173';
const browser = await chromium.launch({ executablePath: process.env.TEST_BROWSER_PATH || undefined });
const context = await browser.newContext({ timezoneId: 'Asia/Kolkata', viewport: { width: 1280, height: 900 }, geolocation: { latitude: 18.5204, longitude: 73.8567, accuracy: 30 }, permissions: ['geolocation'] });
const page = await context.newPage();
const errors = [];
page.on('pageerror', e => errors.push(e.message));
await (await import('node:fs/promises')).mkdir('test-results', { recursive: true });
try {
  await page.goto(base + '/login');
  await page.getByRole('button', { name: 'Sign In', exact: true }).click();
  await page.waitForURL('**/app/dashboard');

  // 1. Book, see it under Upcoming.
  await page.goto(base + '/app/doctors?search=Evelyn');
  await page.getByRole('button', { name: 'Book', exact: true }).click();
  const slot = page.getByLabel('Available Time Slot', { exact: true });
  const options = await slot.locator('option').evaluateAll(o => o.map(x => x.value).filter(Boolean));
  await slot.selectOption(options[0]);
  await page.getByRole('button', { name: 'Confirm & Schedule' }).click();
  await page.waitForURL('**/app/appointments');
  await page.getByRole('button', { name: 'Cancel', exact: true }).first().waitFor();
  const upcomingBefore = await page.getByRole('button', { name: 'Cancel', exact: true }).count();
  assert.ok(upcomingBefore > 0, 'new booking should be under Upcoming');

  // 2. Booking notification has a Cancel appointment button.
  await page.goto(base + '/app/notifications');
  const cancelBtn = page.getByRole('button', { name: 'Cancel appointment', exact: true }).first();
  await cancelBtn.waitFor();
  await cancelBtn.click();
  await page.getByRole('button', { name: 'Yes, cancel it', exact: true }).click();
  await page.getByText('Appointment cancelled. It now shows under Appointments > Cancelled.').waitFor();
  await page.screenshot({ path: 'test-results/shot-notification.png', fullPage: false });

  // 3. Cancelled tab shows it; Upcoming lost one.
  await page.goto(base + '/app/appointments');
  await page.getByRole('heading').first().waitFor();
  await page.waitForTimeout(500);
  const upcomingAfter = await page.getByRole('button', { name: 'Cancel', exact: true }).count();
  assert.equal(upcomingAfter, upcomingBefore - 1, 'Upcoming should drop the cancelled booking');
  await page.getByRole('button', { name: /^Cancelled/ }).click();
  await page.getByText(/cancelled/i).first().waitFor();
  const cancelledCards = await page.locator('main').getByText('Evelyn', { exact: false }).count();
  assert.ok(cancelledCards > 0, 'Cancelled tab should list the Evelyn booking');
  await page.mouse.move(5,5); await page.waitForTimeout(600); await page.screenshot({ path: 'test-results/shot-cancelled.png' });

  // 4. SOS: device location shows a Google map; manual address shows a Google map.
  await page.goto(base + '/app/emergency');
  await page.getByRole('button', { name: 'Create demo SOS', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Use device location', exact: true }).click();
  await dialog.getByRole('status').filter({ hasText: 'Device location captured' }).waitFor();
  const gpsSrc = await dialog.locator('iframe').first().getAttribute('src');
  assert.match(gpsSrc, /google\.com\/maps.*18\.52/);
  assert.match(await dialog.getByLabel('Location or landmark', { exact: true }).inputValue(), /18\.52/);
  await page.mouse.move(5,5); await page.waitForTimeout(600); await page.screenshot({ path: 'test-results/shot-sos-gps.png' });
  await dialog.getByRole('button', { name: /enter address|manual/i }).first().click();
  await dialog.getByLabel('Location or landmark', { exact: true }).fill('Shivajinagar Bus Stand, Pune');
  await page.waitForTimeout(1200);
  const manualSrc = await dialog.locator('iframe').first().getAttribute('src');
  assert.match(manualSrc, /Shivajinagar/);
  await page.screenshot({ path: 'test-results/shot-sos-manual.png' });

  assert.deepEqual(errors, []);
  console.log('PASS: booking -> Upcoming, notification cancel button, Cancelled tab, SOS GPS map, SOS manual map');
} finally {
  await browser.close();
}
