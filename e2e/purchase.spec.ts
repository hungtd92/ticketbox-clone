import { randomUUID } from "node:crypto";
import { expect, test, type APIRequestContext, type Page } from "@playwright/test";

const mailpit = "http://127.0.0.1:8025";
const eventPath = "/events/dem-nhac-song";
const showtimeId = "019b76da-a800-7000-8000-000000000041";
const ticketTypeId = "019b76da-a800-7000-8000-000000000051";

async function messageId(request: APIRequestContext, email: string, subject: string) {
  const response = await request.get(`${mailpit}/api/v1/search`, { params: { query: `to:${email}` } });
  expect(response.ok()).toBeTruthy();
  const { messages } = await response.json() as { messages?: { ID: string; Subject: string }[] };
  return messages?.find((message) => message.Subject === subject)?.ID;
}

async function waitForMail(request: APIRequestContext, email: string, subject: string) {
  let id: string | undefined;
  await expect.poll(async () => id = await messageId(request, email, subject)).toBeTruthy();
  return id!;
}

async function login(page: Page, request: APIRequestContext) {
  const email = `e2e-${randomUUID()}@example.com`;
  await page.getByLabel("Email", { exact: true }).fill(email);
  await page.getByRole("button", { name: "Gửi mã", exact: true }).click();
  const id = await waitForMail(request, email, "Mã đăng nhập VéHub");
  const response = await request.get(`${mailpit}/api/v1/message/${id}`);
  expect(response.ok()).toBeTruthy();
  const { Text } = await response.json() as { Text: string };
  const code = /\b\d{6}\b/.exec(Text)?.[0];
  expect(code).toBeTruthy();
  await page.getByLabel("Mã xác thực").fill(code!);
  await page.getByRole("button", { name: "Xác nhận" }).click();
  await expect(page).toHaveURL(new RegExp(`${eventPath}$`));
  return email;
}

async function choose(page: Page, qty: number) {
  await expect(page.getByText(/Tối đa \d+ vé mỗi đơn/)).toBeVisible();
  for (let i = 0; i < qty; i++) {
    await page.getByRole("button", { name: "Tăng số lượng Phổ thông" }).click();
  }
  await page.getByRole("button", { name: "Mua vé" }).click();
}

async function available(request: APIRequestContext) {
  const response = await request.get(`/api/v1/showtimes/${showtimeId}/availability`);
  expect(response.ok()).toBeTruthy();
  const { items } = await response.json() as { items: { ticketTypeId: string; remaining: number }[] };
  return items.find((item) => item.ticketTypeId === ticketTypeId)?.remaining;
}

test("F1, AC1, E5 · mua hai vé, chống bấm đúp và gửi email có QR", async ({ page, request }) => {
  await page.goto("/");
  await page.locator(`a[href="${eventPath}"]`).first().click();
  await expect(page).toHaveURL(new RegExp(`${eventPath}$`));
  await expect(page.getByRole("heading", { name: "Đêm nhạc sống", exact: true, level: 1 })).toBeVisible();
  await choose(page, 1);
  await expect(page).toHaveURL(/\/login\?next=/);
  const email = await login(page, request);
  await choose(page, 2);
  await expect(page).toHaveURL(/\/checkout\//);
  const pay = page.getByRole("button", { name: "Thanh toán", exact: true });
  await expect(pay).toBeEnabled();

  let orderPosts = 0;
  await page.route("**/api/v1/orders", async (route) => {
    if (route.request().method() === "POST") orderPosts++;
    await route.continue();
  });
  const order = page.waitForResponse((response) =>
    new URL(response.url()).pathname === "/api/v1/orders" && response.request().method() === "POST");
  await pay.evaluate((button: HTMLButtonElement) => {
    button.click();
    button.click();
  });
  expect((await order).status()).toBe(201);
  await expect(page).toHaveURL(/:8081\/pay\//);
  expect(orderPosts).toBe(1);

  const result = page.waitForURL(/\/orders\/[^/]+\/result/);
  await page.getByRole("button", { name: "Thanh toán thành công" }).click();
  await result;
  await expect(page).toHaveURL(/\/me\/tickets\?paid=1/);
  await expect(page.getByText("QR ký số Ed25519 · Đưa staff quét tại cổng")).toHaveCount(2);
  const mail = await waitForMail(request, email, "Vé của bạn từ VéHub");
  const raw = await request.get(`${mailpit}/api/v1/message/${mail}/raw`);
  expect(raw.ok()).toBeTruthy();
  expect((await raw.text()).match(/Content-Type: image\/png/gi)).toHaveLength(2);
});

test("F2 · hết giờ giữ vé và trả đủ vé về kho", async ({ page, request }) => {
  await page.goto(`/login?next=${encodeURIComponent(eventPath)}`);
  await login(page, request);
  const before = await available(request);
  expect(before).toBeGreaterThan(0);
  await choose(page, 1);
  await expect(page.getByRole("timer")).toBeVisible();
  expect(await available(request)).toBe(before! - 1);
  await expect(page.getByRole("heading", { name: "Giữ vé đã hết hạn" })).toBeVisible({ timeout: 35_000 });
  await page.getByRole("link", { name: "Chọn lại vé" }).click();
  await expect(page).toHaveURL(new RegExp(`${eventPath}$`));
  await expect.poll(() => available(request), { timeout: 30_000 }).toBe(before);
});
