import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { Providers } from "../../../components/providers";
import LoginPage from "./page";

const { post, replace } = vi.hoisted(() => ({ post: vi.fn(), replace: vi.fn() }));
vi.mock("@ticketbox/api-client", () => ({
  createApiClient: () => ({ POST: post }),
}));
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace }) }));

beforeEach(() => {
  post.mockReset();
  replace.mockReset();
});
afterEach(cleanup);

function enterEmail(email: string) {
  render(<Providers><LoginPage /></Providers>);
  fireEvent.change(screen.getByLabelText("Email"), { target: { value: email } });
  const submit = screen.getByRole<HTMLButtonElement>("button", { name: "Gửi mã" });
  expect(submit.disabled).toBe(true);
  fireEvent.click(screen.getByRole("checkbox", { name: "Xác minh (dev)" }));
  expect(submit.disabled).toBe(false);
  fireEvent.click(submit);
}

it("dùng retryAfterSeconds từ 429 để đếm ngược nút gửi lại", async () => {
  post.mockResolvedValue({
    response: { ok: false },
    error: { code: "otp_cooldown", retryAfterSeconds: 23 },
  });
  enterEmail("Buyer@vehub.local");

  expect(screen.getByRole("banner")).toBeTruthy();
  const resend = await screen.findByRole("button", { name: "Gửi lại sau 23s" });
  expect((resend as HTMLButtonElement).disabled).toBe(true);
  expect(screen.getByRole("alert").textContent).toBe("Vui lòng chờ trước khi gửi lại mã.");
  expect(post).toHaveBeenCalledWith("/api/v1/auth/otp/request", expect.objectContaining({
    body: { email: "buyer@vehub.local" },
    params: { header: { "Idempotency-Key": expect.any(String), "X-Turnstile-Token": "dev-pass" } },
  }));
});

it("hiển thị khoá OTP và chặn gửi mã trong thời gian server trả về", async () => {
  post.mockResolvedValue({
    response: { ok: false },
    error: { code: "otp_locked", retryAfterSeconds: 899 },
  });
  enterEmail("buyer@vehub.local");

  const request = await screen.findByRole("button", { name: "Gửi mã sau 899s" });
  expect((request as HTMLButtonElement).disabled).toBe(true);
  expect(screen.getByRole("alert").textContent).toBe("Bạn đã nhập sai quá nhiều lần. Vui lòng thử lại sau.");
});

it.each([
  ["/events/dem-nhac-song?showtime=1", "/events/dem-nhac-song?showtime=1"],
  ["/queue/019b76da-a800-7000-8000-000000000046", "/queue/019b76da-a800-7000-8000-000000000046"],
  ["//example.com/events/dem-nhac-song", "/"],
])("chỉ quay lại đường dẫn người mua hợp lệ %s", async (next, target) => {
  window.history.replaceState(null, "", `/login?next=${encodeURIComponent(next)}`);
  try {
    post.mockResolvedValueOnce({ response: { ok: true } })
      .mockResolvedValueOnce({ data: { accessToken: "access", user: { id: "buyer" } } });
    enterEmail("buyer@vehub.local");
    fireEvent.change(await screen.findByLabelText("Mã xác thực"), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận" }));
    await vi.waitFor(() => expect(replace).toHaveBeenCalledWith(target));
  } finally {
    window.history.replaceState(null, "", "/");
  }
});

it("hiển thị thời gian chờ của rate_limited", async () => {
  post.mockResolvedValue({ response: { ok: false }, error: { code: "rate_limited", retryAfterSeconds: 42 } });
  enterEmail("buyer@vehub.local");
  expect((await screen.findByRole("alert")).textContent).toBe("Bạn thao tác quá nhanh, vui lòng thử lại sau 42 giây");
});
