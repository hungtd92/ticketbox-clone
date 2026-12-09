import { expect, test } from "@playwright/test";
import { buyCheckinTicket, enterQr, openScanner } from "../checkin-helpers";

test("Ảnh check-in 390×844 có kết quả Hợp lệ", async ({ page, request, browser }) => {
  const { qr } = await buyCheckinTicket(page, request);
  const { page: scanner, context } = await openScanner(browser, request);
  try {
    await enterQr(scanner, qr);
    await expect(scanner.getByRole("status")).toContainText("Hợp lệ");
    await expect(scanner.getByText("1 chờ đồng bộ", { exact: true })).toBeVisible();
    await expect.poll(() => scanner.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
    await scanner.screenshot({ path: "test-results/screens/08-checkin-390.png" });
    await context.setOffline(false);
    await expect(scanner.getByText("0 chờ đồng bộ", { exact: true })).toBeVisible();
  } finally {
    await context.close();
  }
});
