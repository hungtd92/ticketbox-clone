const messages: Record<string, string> = {
  otp_invalid: "Mã xác thực không đúng.",
  otp_expired: "Mã đã hết hạn. Vui lòng gửi lại mã.",
  otp_locked: "Bạn đã nhập sai quá nhiều lần. Vui lòng thử lại sau.",
  otp_cooldown: "Vui lòng chờ trước khi gửi lại mã.",
  refresh_invalid: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
};

export class ApiProblem extends Error {
  constructor(problem?: { code?: string; retryAfterSeconds?: number }) {
    super(messages[problem?.code ?? ""] ?? "Có lỗi xảy ra. Vui lòng thử lại.");
    this.code = problem?.code;
    this.retryAfterSeconds = problem?.retryAfterSeconds;
  }

  readonly code?: string;
  readonly retryAfterSeconds?: number;
}
