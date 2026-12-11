const messages: Record<string, string> = {
  queue_not_found: "Vị trí trong phòng chờ không còn tồn tại.",
  queue_not_open: "Phòng chờ hiện đóng.",
  queue_token_invalid: "Vé vào phòng chờ không hợp lệ.",
  sold_out: "Hạng vé bạn chọn đã hết. Vui lòng chọn lại.",
  limit_exceeded: "Số vé vượt quá giới hạn cho phép.",
  sale_not_open: "Hạng vé này hiện ngoài giờ mở bán.",
  hold_expired: "Thời gian giữ vé đã hết. Vui lòng chọn lại vé.",
  hold_not_found: "Không tìm thấy lượt giữ vé.",
  hold_active_exists: "Bạn đang giữ vé cho suất này.",
  invalid_state_transition: "Mục này đã được xử lý hoặc không còn chờ duyệt.",
  review_note_required: "Nhập ghi chú từ 1 đến 1.000 ký tự.",
  http_404: "Không tìm thấy nội dung yêu cầu.",
  organizer_not_approved: "Ban tổ chức cần được duyệt trước khi tạo sự kiện.",
  event_not_editable: "Chỉ có thể chỉnh sửa sự kiện ở trạng thái Nháp.",
  showtime_not_found: "Không tìm thấy suất diễn.",
  invalid_cursor: "Không thể mở trang này. Vui lòng làm mới.",
  ticket_type_not_found: "Không tìm thấy hạng vé hoặc suất diễn.",
  ticket_type_locked: "Chỉ được tăng tổng số vé sau khi sự kiện đã công khai.",
  quantity_below_committed: "Tổng số vé phải ít nhất bằng số vé đã bán và đang giữ.",
  invalid_sale_window: "Giờ mở bán phải trước giờ đóng bán. Giờ đóng bán phải trước hoặc đúng giờ bắt đầu suất diễn.",
  invalid_schedule: "Giờ kết thúc phải sau giờ bắt đầu. Giờ mở bán phải trước giờ đóng bán, và giờ đóng bán phải trước hoặc đúng giờ bắt đầu suất diễn.",
  upload_invalid: "Chọn ảnh JPEG, PNG hoặc WebP có dung lượng tối đa 5 MB.",
  captcha_failed: "Xác minh không thành công, vui lòng thử lại",
  otp_invalid: "Mã xác thực không đúng.",
  otp_expired: "Mã đã hết hạn. Vui lòng gửi lại mã.",
  otp_locked: "Bạn đã nhập sai quá nhiều lần. Vui lòng thử lại sau.",
  otp_cooldown: "Vui lòng chờ trước khi gửi lại mã.",
  refresh_invalid: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
};

export class ApiProblem extends Error {
  constructor(problem?: { code?: string; retryAfterSeconds?: number; holdId?: string }) {
    const retryMessage = problem?.code === "service_unavailable"
      ? "Hệ thống đang bận"
      : problem?.code === "rate_limited"
        ? "Bạn thao tác quá nhanh"
        : undefined;
    super(retryMessage && problem?.retryAfterSeconds
      ? `${retryMessage}, vui lòng thử lại sau ${problem.retryAfterSeconds} giây`
      : messages[problem?.code ?? ""] ?? "Có lỗi xảy ra. Vui lòng thử lại.");
    this.holdId = problem?.holdId;
    this.code = problem?.code;
    this.retryAfterSeconds = problem?.retryAfterSeconds;
  }

  readonly holdId?: string;
  readonly code?: string;
  readonly retryAfterSeconds?: number;
}
