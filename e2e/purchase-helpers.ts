import { randomUUID } from "node:crypto";
import { expect, type APIRequestContext, type Page } from "@playwright/test";

export const mailpit = "http://127.0.0.1:8025";
export const eventPath = "/events/dem-nhac-song";
export const showtimeId = "019b76da-a800-7000-8000-000000000041";
export const ticketTypeId = "019b76da-a800-7000-8000-000000000051";

async function matchingMessageIds(request: APIRequestContext, email: string, subject: string) {
  const response = await request.get(`${mailpit}/api/v1/search`, { params: { query: `to:${email}` } });
  expect(response.ok()).toBeTruthy();
  const { messages } = await response.json() as { messages?: { ID: string; Subject: string }[] };
  return messages?.filter((message) => message.Subject === subject).map(({ ID }) => ID) ?? [];
}

export async function waitForMail(request: APIRequestContext, email: string, subject: string, existing: readonly string[] = []) {
  let id: string | undefined;
  await expect.poll(async () => {
    const matches = await matchingMessageIds(request, email, subject);
    id = matches.find((candidate) => !existing.includes(candidate));
    return id;
  }).toBeTruthy();
  return id!;
}

export async function login(
  page: Page,
  request: APIRequestContext,
  email = `e2e-${randomUUID()}@example.com`,
  destination = eventPath,
) {
  const subject = "Mã đăng nhập VéHub";
  const existing = await matchingMessageIds(request, email, subject);
  await page.getByLabel("Email", { exact: true }).fill(email);
  // Fail at the missing challenge instead of leaving an OTP waiter pending until teardown.
  await expect(page.getByRole("checkbox", { name: "Xác minh (dev)" })).toBeVisible();
  const otpRequest = page.waitForResponse((response) =>
    new URL(response.url()).pathname === "/api/v1/auth/otp/request" && response.request().method() === "POST");
  await page.getByRole("checkbox", { name: "Xác minh (dev)" }).check();
  await page.getByRole("button", { name: "Gửi mã", exact: true }).click();
  if ((await otpRequest).status() === 429) {
    // Check-in E2E and screenshots reuse the seeded staff account.
    const resend = page.getByRole("button", { name: "Gửi lại", exact: true });
    await page.getByRole("checkbox", { name: "Xác minh (dev)" }).check({ timeout: 65_000 });
    await expect(resend).toBeEnabled({ timeout: 65_000 });
    await resend.click();
  }
  const id = await waitForMail(request, email, subject, existing);
  const response = await request.get(`${mailpit}/api/v1/message/${id}`);
  expect(response.ok()).toBeTruthy();
  const { Text } = await response.json() as { Text: string };
  const code = /\b\d{6}\b/.exec(Text)?.[0];
  expect(code).toBeTruthy();
  await page.getByLabel("Mã xác thực").fill(code!);
  await page.getByRole("button", { name: "Xác nhận" }).click();
  await expect(page).toHaveURL(destination);
  return email;
}

export async function choose(page: Page, qty: number) {
  await expect(page.getByText(/Tối đa \d+ vé mỗi đơn/)).toBeVisible();
  for (let i = 0; i < qty; i++) {
    await page.getByRole("button", { name: "Tăng số lượng Phổ thông" }).click();
  }
  await page.getByRole("button", { name: "Mua vé" }).click();
}

export async function completePayment(page: Page) {
  const result = page.waitForURL(/\/orders\/[^/]+\/result/);
  await page.getByRole("button", { name: "Thanh toán thành công" }).click();
  await result;
  await expect(page).toHaveURL(/\/me\/tickets\?paid=1/);
}

export const queuedShowtimeId = "019b76da-a800-7000-8000-000000000046";
export const queuedEventPath = `/events/kich-noi-san-khau?showtime=${queuedShowtimeId}`;
