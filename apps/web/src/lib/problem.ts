const messages: Record<string, string> = {
  invalid_state_transition: "Mục này đã được xử lý hoặc không còn chờ duyệt.",
  review_note_required: "Nhập ghi chú từ 1 đến 1.000 ký tự.",
  http_404: "Không tìm thấy nội dung yêu cầu.",
  organizer_not_approved: "Ban tổ chức cần được duyệt trước khi tạo sự kiện.",
  event_not_editable: "Chỉ có thể chỉnh sửa sự kiện ở trạng thái Nháp.",
  invalid_schedule: "Giờ kết thúc phải sau giờ bắt đầu. Giờ mở bán phải trước giờ đóng bán, và giờ đóng bán phải trước hoặc đúng giờ bắt đầu suất diễn.",
  upload_invalid: "Chọn ảnh JPEG, PNG hoặc WebP có dung lượng tối đa 5 MB.",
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
