import { expect, type APIRequestContext, type Browser, type Page } from "@playwright/test";
import { checkinUrl } from "./playwright.config";
import { choose, completePayment, eventPath, login, showtimeId } from "./purchase-helpers";

export async function buyCheckinTicket(page: Page, request: APIRequestContext) {
  await page.goto(`/login?next=${encodeURIComponent(eventPath)}`);
  await login(page, request);
  await choose(page, 1);
  const payment = page.getByRole("button", { name: "Thanh toán", exact: true });
  await expect(payment).toBeEnabled();
  await payment.click();
  const issued = page.waitForResponse(async (response) => {
    if (new URL(response.url()).pathname !== "/api/v1/me/tickets" || !response.ok()) return false;
    return (await response.json()).some((ticket: { qrPayload: string }) => Boolean(ticket.qrPayload));
  });
  await completePayment(page);
  const [ticket] = await (await issued).json() as { id: string; qrPayload: string }[];
  const [, payload] = ticket.qrPayload.split(".");
  const { tid } = JSON.parse(Buffer.from(payload, "base64url").toString("utf8")) as { tid: string };
  return { qr: ticket.qrPayload, ticketId: tid };
}

export async function openScanner(browser: Browser, request: APIRequestContext) {
  const context = await browser.newContext({ baseURL: checkinUrl, viewport: { width: 390, height: 844 } });
  try {
    const page = await context.newPage();
    await page.goto("/login");
    await page.evaluate(() => navigator.serviceWorker.ready.then(() => undefined));
    await expect.poll(() => page.evaluate(() => Boolean(navigator.serviceWorker.controller))).toBe(true);
    await login(page, request, "staff@vehub.local", "/showtimes");
    await page.locator(`input[name="showtime"][value="${showtimeId}"]`).check();
    // Let the scanner finish its initial online sync before interrupting the network.
    const initialSync = page.waitForResponse((response) =>
      new URL(response.url()).pathname === `/api/v1/checkin/showtimes/${showtimeId}/manifest`
        && Boolean(response.request().headers()["if-none-match"])
        && (response.status() === 304 || response.ok()));
    await page.getByRole("button", { name: "Tải manifest và quét vé" }).click();
    await expect(page).toHaveURL(`/scan/${showtimeId}`);
    await expect(page.getByRole("button", { name: "Nhập mã thủ công" })).toBeVisible();
    await expect.poll(() => page.evaluate(async () => Boolean(await caches.match(location.href)))).toBe(true);
    await (await initialSync).finished();
    await context.setOffline(true);
    await page.reload();
    await expect(page.getByText("Ngoại tuyến", { exact: true })).toBeVisible();
    return { page, context };
  } catch (error) {
    await context.close();
    throw error;
  }
}

export async function enterQr(page: Page, qr: string) {
  await page.getByRole("button", { name: "Nhập mã thủ công" }).click();
  await page.getByLabel("Chuỗi QR").fill(qr);
  return page.getByRole("button", { name: "Kiểm tra mã" }).evaluate((button: HTMLButtonElement) => {
    const result = document.querySelector<HTMLElement>("[role=status][aria-atomic=true]")!;
    const previous = result.dataset.scanId;
    return new Promise<number>((resolve, reject) => {
      const timer = window.setTimeout(() => {
        observer.disconnect();
        reject(new Error("Scanner did not show a result"));
      }, 5_000);
      const observer = new MutationObserver(() => {
        if (!result.dataset.scanId || result.dataset.scanId === previous) return;
        observer.disconnect();
        window.clearTimeout(timer);
        requestAnimationFrame(() => resolve(performance.now() - start));
      });
      observer.observe(result, { attributes: true, attributeFilter: ["data-scan-id"] });
      const start = performance.now();
      button.click();
    });
  });
}
