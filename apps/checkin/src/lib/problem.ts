import type { components } from "@ticketbox/api-client";

type Problem = components["schemas"]["Problem"] & { retryAfterSeconds?: number };

export class ApiProblem extends Error {
  readonly code?: string;
  readonly retryAfterSeconds?: number;

  constructor(problem?: Problem) {
    const messages: Record<string, string> = {
      captcha_failed: "Xác minh không thành công, vui lòng thử lại",
      otp_invalid: "Mã xác thực không đúng.",
      otp_expired: "Mã đã hết hạn. Vui lòng gửi lại mã.",
      otp_cooldown: "Vui lòng chờ trước khi gửi lại mã.",
      otp_locked: "Bạn đã nhập sai quá nhiều lần.",
    };
    const retryMessage = problem?.code === "service_unavailable"
      ? "Hệ thống đang bận"
      : problem?.code === "rate_limited"
        ? "Bạn thao tác quá nhanh"
        : undefined;
    super(retryMessage && problem?.retryAfterSeconds
      ? `${retryMessage}, vui lòng thử lại sau ${problem.retryAfterSeconds} giây`
      : messages[problem?.code ?? ""] ?? "Có lỗi xảy ra. Vui lòng thử lại.");
    this.code = problem?.code;
    this.retryAfterSeconds = problem?.retryAfterSeconds;
  }
}
