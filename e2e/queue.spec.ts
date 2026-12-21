import { expect, test } from "@playwright/test";
import { login, queuedEventPath, queuedShowtimeId } from "./purchase-helpers";

test("F3 · vào phòng chờ, giữ vị trí khi tải lại và sang checkout", async ({ page, request }) => {
  await page.goto(`/login?next=${encodeURIComponent(queuedEventPath)}`);
  await login(page, request, undefined, queuedEventPath);
  const queueNotice = page.getByText(/và có phòng chờ/);
  await expect(async () => {
    if (!await queueNotice.isVisible()) await page.reload();
    await expect(queueNotice).toBeVisible({ timeout: 1000 });
  }).toPass({ timeout: 30_000 });
  await page.getByRole("button", { name: "Tăng số lượng Hạng A" }).click();
  await page.getByRole("button", { name: "Mua vé" }).click();
  await expect(page).toHaveURL(`/queue/${queuedShowtimeId}`);
  await page.getByRole("checkbox", { name: "Xác minh (dev)" }).check();
  const nextStatus = () => page.waitForResponse((response) =>
    response.request().method() === "GET" && /^\/api\/v1\/queue\/[^/]+$/.test(new URL(response.url()).pathname));
  const [first] = await Promise.all([
    nextStatus(),
    page.getByRole("button", { name: "Vào hàng đợi" }).click(),
  ]);
  expect(first.status()).toBe(200);
  const { state, position: rank } = await first.json();
  expect(state).toBe("waiting");
  expect(rank).toBeGreaterThan(0);
  const position = page.getByText("Vị trí của bạn", { exact: true }).locator("..").getByText(/^#/);
  await expect(position).toBeVisible();
  const original = await position.innerText();

  const [restored] = await Promise.all([nextStatus(), page.reload()]);
  expect(restored.url()).toBe(first.url());
  expect(restored.status()).toBe(200);
  const restoredStatus = await restored.json();
  expect(restoredStatus.state).toBe("waiting");
  expect(restoredStatus.position).toBe(rank);
  await expect(position).toHaveText(original);
  await page.getByRole("button", { name: "Mô phỏng: đến lượt" }).click();
  await expect(page).toHaveURL(/\/checkout\//);
  await expect(page.getByRole("timer")).toBeVisible();
});
