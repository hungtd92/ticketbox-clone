import { expect, test as base, type Locator, type Page } from "@playwright/test";
import { eventPath, login, queuedShowtimeId, showtimeId } from "../purchase-helpers";

import { ensureReviewQueues, signInForScreens, visualDraft } from "./review-fixtures";

const viewports = [{ width: 1280, height: 800 }, { width: 375, height: 812 }];
const screenshotStyle = "nextjs-portal { visibility: hidden; }";
const sessionRefresh = "/api/v1/auth/refresh";

const test = base.extend<{ observedPage: Page }>({
  observedPage: async ({ page }, use) => {
    const errors: string[] = [];
    page.on("response", (response) => {
      if (response.status() === 401 && new URL(response.url()).pathname === sessionRefresh &&
          response.request().method() === "POST") return;
      if (response.status() >= 400) errors.push(`HTTP ${response.status()} ${response.url()}`);
    });
    page.on("console", (message) => {
      if (message.location().url.endsWith(sessionRefresh) &&
          message.text().startsWith("Failed to load resource: the server responded with a status of 401")) return;
      if (message.type() === "error") errors.push(`Console: ${message.text()}`);
    });
    page.on("pageerror", (error) => errors.push(error.message));
    await use(page);
    expect(errors).toEqual([]);
  },
});

async function capture(page: Page, name: string, ready: Locator) {
  await expect(ready).toBeVisible();
  for (const viewport of viewports) {
    await page.setViewportSize(viewport);
    await page.evaluate(() => {
      if (document.activeElement instanceof HTMLElement) document.activeElement.blur();
    });
    await expect(page.locator(":focus")).toHaveCount(0);
    await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(viewport.width);
    await page.screenshot({
      fullPage: true,
      style: screenshotStyle,
      path: `test-results/screens/${name}-${viewport.width}.png`,
    });
  }
  await page.setViewportSize(viewports[0]);
}

test("Đăng nhập và các màn mua vé", async ({ observedPage: page, request }) => {
  await page.goto("/");
  const header = page.getByRole("banner");
  const signIn = header.getByRole("link", { name: "Đăng nhập" });
  await expect(signIn).toBeVisible();
  await expect(page.locator(":focus")).toHaveCount(0);
  const upcoming = page.getByRole("region", { name: "Sự kiện sắp diễn ra" });
  await capture(page, "trang-chu", upcoming.locator(`a[href="${eventPath}"]`).first());

  const search = header.getByRole("searchbox", { name: "Tìm sự kiện" });
  await search.fill("nhac");
  await search.press("Enter");
  await expect(page).toHaveURL(/\/search\?q=nhac$/);
  await expect(signIn).toBeVisible();
  await search.blur();
  await expect(page.locator(":focus")).toHaveCount(0);
  await capture(page, "tim-kiem", page.locator(`main a[href="${eventPath}"]`).first());

  await page.goto("/login");
  await capture(page, "dang-nhap", page.getByRole("heading", { name: "Đăng nhập" }));
  // A fresh buyer keeps repeated captures within the real per-buyer ticket limit.
  await login(page, request, undefined, "/");

  await expect(page.getByRole("link", { name: "Xem chi tiết" })).toBeVisible();
  const account = header.getByRole("button", { name: "Tài khoản" });
  await expect(account).toBeVisible();
  await expect(account).toHaveAttribute("aria-expanded", "false");
  await expect(page.locator(":focus")).toHaveCount(0);
  await header.screenshot({
    style: screenshotStyle,
    path: "test-results/screens/header-logged-in-1280.png",
  });
  await account.press("Enter");
  const signOut = page.getByRole("button", { name: "Đăng xuất" });
  await expect(signOut).toBeVisible();
  await account.press("Tab");
  await page.keyboard.press("Tab");
  await expect(signOut).toBeFocused();
  await page.keyboard.press("Escape");
  await expect(signOut).toBeHidden();
  await expect(account).toBeFocused();
  await page.goto(eventPath);
  const buy = page.getByRole("button", { name: "Mua vé" });
  await page.getByRole("button", { name: "Tăng số lượng Phổ thông" }).click();
  await capture(page, "chi-tiet", buy);

  await buy.click();
  await expect(page).toHaveURL(/\/checkout\//);
  const pay = page.getByRole("button", { name: "Thanh toán", exact: true });
  await expect(pay).toBeEnabled();
  await capture(page, "thanh-toan", page.getByRole("timer"));
  await pay.click();
  await expect(page).toHaveURL(/:8081\/pay\//);
  const orderEndpoint = /\/api\/v1\/orders\/[^/?]+$/;
  // Capture the loading state while the real order response is in flight.
  let resumeOrder!: () => void;
  const canReadOrder = new Promise<void>((resolve) => { resumeOrder = resolve; });
  await page.route(orderEndpoint, async (route) => {
    await canReadOrder;
    await route.continue();
  });
  try {
    await page.getByRole("button", { name: "Thanh toán thành công" }).click();
    await expect(page).toHaveURL(/\/orders\/[^/]+\/result/);
    await capture(page, "ket-qua", page.getByRole("heading", { name: "Kết quả thanh toán" }));
  } finally {
    resumeOrder();
  }
  await expect(page).toHaveURL(/\/me\/tickets\?paid=1/);
  await expect(page.getByText("Bạn có thể xem vé ở bên dưới.", { exact: false })).toBeVisible();
  await capture(page, "ve-cua-toi", page.getByText("QR ký số Ed25519 · Đưa staff quét tại cổng").first());

});

test("Khu BTC và khu Admin", async ({ observedPage: page, request }) => {
  const organizer = await signInForScreens(page, request, "organizer@vehub.local");
  const draft = await visualDraft(request, organizer);
  await page.goto("/org/events");
  await capture(page, "btc-su-kien", page.locator(`main a[href="/org/events/${draft}"]`));
  await page.goto(`/org/events/${draft}`);
  await capture(page, "btc-sua-su-kien", page.getByRole("rowheader", { name: "Phổ thông" }));
  await page.getByRole("button", { name: "+ Thêm suất diễn" }).click();
  await capture(page, "btc-them-suat-dien", page.getByRole("button", { name: "Lưu suất diễn" }));
  await page.getByRole("button", { name: "Huỷ", exact: true }).click();
  await page.getByRole("button", { name: "+ Thêm hạng vé" }).click();
  await capture(page, "btc-them-hang-ve", page.getByRole("button", { name: "Lưu hạng vé" }));
  await page.goto("/org/events/new");
  await capture(page, "btc-tao-su-kien", page.getByRole("button", { name: "Lưu sự kiện" }));
  await page.goto("/org/showtimes");
  await capture(page, "btc-chon-suat-dien", page.getByRole("combobox", { name: "Suất diễn" }).and(page.locator(":enabled")));
  await page.goto(`/org/showtimes/${showtimeId}/stats`);
  await capture(page, "btc-dashboard", page.getByRole("heading", { name: "Bán vé theo hạng" }));
  await page.goto("/org/profile");
  await capture(page, "btc-ho-so", page.getByText("Đã duyệt", { exact: true }));

  const admin = await signInForScreens(page, request, "admin@vehub.local");
  await ensureReviewQueues(page, request, admin, organizer);
  await page.goto("/admin/events");
  await capture(page, "admin", page.getByRole("button", { name: "Duyệt và công khai" }).and(page.locator(":enabled")));
  await page.goto("/admin/organizers");
  await capture(page, "admin-duyet-btc", page.getByRole("button", { name: "Duyệt ban tổ chức" }));
  await page.goto("/admin/audit-logs");
  await capture(page, "admin-audit-log", page.getByRole("table"));
});

test("Phòng chờ", async ({ observedPage: page, request }) => {
  const path = `/queue/${queuedShowtimeId}`;
  await page.goto(`/login?next=${encodeURIComponent(path)}`);
  await login(page, request, undefined, path);
  await capture(page, "phong-cho-xac-minh", page.getByRole("checkbox", { name: "Xác minh (dev)" }));
  await page.getByRole("checkbox", { name: "Xác minh (dev)" }).check();
  await page.getByRole("button", { name: "Vào hàng đợi" }).click();
  await capture(page, "phong-cho", page.getByRole("heading", { name: "Bạn đang trong hàng đợi" }));
});
