import { expect, test } from "@playwright/test";
import { buyCheckinTicket, enterQr, openScanner } from "./checkin-helpers";
import { showtimeId } from "./purchase-helpers";

test("F4, AC4, E9 · quét offline, từ chối mã sửa và đồng bộ khi có mạng", async ({ page, request, browser }, info) => {
  const { qr, ticketId } = await buyCheckinTicket(page, request);
  const { page: scanner, context } = await openScanner(browser, request);
  try {
    const elapsed = await enterQr(scanner, qr);
    console.log(`AC4: ${elapsed.toFixed(1)} ms từ lúc gửi mã đến khung hình có kết quả`);
    await info.attach("AC4", { body: `${elapsed.toFixed(1)} ms`, contentType: "text/plain" });
    await expect(scanner.getByRole("status")).toContainText("Hợp lệ");
    expect(elapsed).toBeLessThan(300);

    await enterQr(scanner, qr);
    await expect(scanner.getByRole("status")).toContainText("Đã dùng");
    const index = qr.lastIndexOf(".") + 1;
    const tampered = qr.slice(0, index) + (qr[index] === "A" ? "B" : "A") + qr.slice(index + 1);
    await enterQr(scanner, tampered);
    await expect(scanner.getByRole("status")).toContainText("Không hợp lệ");
    await expect(scanner.getByRole("status")).toContainText("Chữ ký QR sai");
    await expect(scanner.getByText("3 chờ đồng bộ", { exact: true })).toBeVisible();

    const manifest = scanner.waitForResponse(async (response) => {
      if (new URL(response.url()).pathname !== `/api/v1/checkin/showtimes/${showtimeId}/manifest` || response.status() !== 200) return false;
      const { tickets } = await response.json() as { tickets: { ticketId: string; usedAt?: string }[] };
      return tickets.some((ticket) => ticket.ticketId === ticketId && Boolean(ticket.usedAt));
    });
    await context.setOffline(false);
    await expect(scanner.getByText("Trực tuyến", { exact: true })).toBeVisible();
    await scanner.getByRole("button", { name: "Đồng bộ khi có mạng" }).click();
    await manifest;
    await expect(scanner.getByText("0 chờ đồng bộ", { exact: true })).toBeVisible();
  } finally {
    await context.close();
  }
});
