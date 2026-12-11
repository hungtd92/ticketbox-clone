# ADR-011 · Token bucket nguyên tử bằng Redis Lua

**Ngày** 2026-12-11

Spike laptop M4.4 ghi khoảng 10,64 triệu `EVAL` trên 134.164 request, gần 80 `EVAL` mỗi request. Bucket4j-Redis dùng CAS và thử lại khi nhiều VU tranh cùng khoá IP. [PM-009](../postmortems/PM-009-spike-laptop-5xx.md)

`scripts/redis/ratelimit.lua` thay Bucket4j bằng token bucket dùng `TIME` của Redis. Mỗi request gom mọi bucket áp dụng vào một `EVALSHA` và chỉ ghi khi tất cả còn đủ token. Khi Redis chưa có script trong cache, Spring Data Redis nạp và thực thi qua `EVAL`. Khi bị chặn, thời gian retry là thời gian lớn nhất trong các bucket thiếu token, làm tròn lên theo giây. Khoá hết hạn sau thời gian nạp đầy một bucket. Giữ contract 429, metric theo rule và fail-open theo ADR-009.

Bộ lọc chạy sau xác minh Bearer để dùng cùng lúc IP và subject đã xác thực. Request thiếu danh tính hoặc Bearer lỗi dùng bucket IP theo route. Queue join cho phép 300 lượt/phút mỗi IP vì nhiều người dùng mạng di động chia sẻ địa chỉ CGNAT. Bucket của mỗi user tiếp tục ở 5 lượt/phút. Redis hiện chạy một node và script thực thi nguyên tử trên mọi khoá trong request.
