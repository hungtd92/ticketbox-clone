---
name: "VéHub — Airbnb-Inspired Event Ticketing"
description: "Hệ thống thiết kế hiện đại, ấm áp và trực quan cho nền tảng đặt vé sự kiện VéHub, lấy cảm hứng từ ngôn ngữ thiết kế của Airbnb."
---

## Overview

VéHub là nền tảng khám phá và đặt vé sự kiện trực tuyến (nhạc sống, sân khấu, hội thảo, thể thao) với trải nghiệm mượt mà, đáng tin cậy cho cả người mua vé, ban tổ chức và đội ngũ vận hành.

Lấy cảm hứng từ **Airbnb**, giao diện chuyển từ phong cách kỹ thuật khô cứng sang **Minimalism ấm áp & lấy nhiếp ảnh làm trung tâm**: nền trắng tinh khiết, các bề mặt trung tính sạch sẽ, khoảng trắng hào phóng, thanh tìm kiếm dạng viên thuốc (pill) đặc trưng, dải danh mục có icon trực quan, và sắc đỏ san hô Rausch làm điểm nhấn duy nhất cho các hành động chính.

## Colors

Bảng màu giữ nền trắng và xám trung tính sạch sẽ để tôn vinh hình ảnh sự kiện, kết hợp với sắc **Rausch Coral-Rose** làm màu chủ đạo cho nút CTA chính, trạng thái đang chọn và điểm nhấn thương hiệu.

- **Primary (`#BA0049` / container `#E31C5F`):** Dùng cho nút đặt vé chính, viền chọn suất diễn, thanh tiến độ và chỉ báo đang kích hoạt. Đảm bảo độ tương phản WCAG AA (>= 4.5:1) với chữ trắng.
- **Brand Coral (`#FF385C`):** Màu nhận diện thương hiệu Airbnb-inspired, dùng cho logo mark và icon trang trí trên nền trắng.
- **Neutral Surfaces:** Nền trắng `#FFFFFF` (`surface-container-lowest`) cho thẻ và header, `#FBF9F9` (`surface`) cho nền trang dịu mắt, `#F5F3F3` (`surface-container-low`) cho khung tìm kiếm và vùng phụ.
- **Semantic Status:** Xanh lá (`tertiary` `#006D03`) cho trạng thái còn vé / hợp lệ; vàng hổ phách (`warning` `#92400E` trên nền `#FEF3C7`) cho sắp hết vé / đếm ngược giữ chỗ; đỏ (`error` `#BA1A1A`) cho hết vé / lỗi.

```yaml
colors:
  brand-coral: "#FF385C"
  warning: "#92400E"
  on-warning: "#FFFFFF"
  warning-container: "#FEF3C7"
  on-warning-container: "#78350F"
  success: "#006D03"
  on-success: "#FFFFFF"
  success-container: "#DCFCE7"
  on-success-container: "#14532D"
  light:
    primary: "#BA0049"
    on-primary: "#FFFFFF"
    primary-container: "#E31C5F"
    on-primary-container: "#FFFEFF"
    secondary: "#A63551"
    on-secondary: "#FFFFFF"
    secondary-container: "#FFECEE"
    on-secondary-container: "#740B2D"
    tertiary: "#006D03"
    on-tertiary: "#FFFFFF"
    tertiary-container: "#DCFCE7"
    on-tertiary-container: "#14532D"
    error: "#BA1A1A"
    on-error: "#FFFFFF"
    error-container: "#FFDAD6"
    on-error-container: "#93000A"
    background: "#FFFFFF"
    on-background: "#1B1C1C"
    surface: "#FFFFFF"
    surface-dim: "#EBEBEB"
    surface-bright: "#FFFFFF"
    surface-container-lowest: "#FFFFFF"
    surface-container-low: "#F7F7F7"
    surface-container: "#EFEFEF"
    surface-container-high: "#E5E5E5"
    surface-container-highest: "#DDDDDD"
    on-surface: "#222222"
    surface-variant: "#FFECEE"
    on-surface-variant: "#6D6D6D"
    outline: "#B0B0B0"
    outline-variant: "#EBEBEB"
    inverse-surface: "#222222"
    inverse-on-surface: "#F7F7F7"
    inverse-primary: "#FFB2BD"
    shadow: "#000000"
    scrim: "#000000"
  dark:
    primary: "#FFB2BD"
    on-primary: "#670025"
    primary-container: "#E31C5F"
    on-primary-container: "#FFFEFF"
    secondary: "#FFB2BD"
    on-secondary: "#670025"
    secondary-container: "#8A1E3C"
    on-secondary-container: "#FF9CAD"
    tertiary: "#6CDF5A"
    on-tertiary: "#003A01"
    tertiary-container: "#008905"
    on-tertiary-container: "#FDFFF6"
    error: "#FFB4AB"
    on-error: "#690005"
    error-container: "#93000A"
    on-error-container: "#FFDAD6"
    background: "#0B1020"
    on-background: "#F3F4F6"
    surface: "#0B1020"
    surface-dim: "#0B1020"
    surface-bright: "#1E293B"
    surface-container-lowest: "#070A14"
    surface-container-low: "#131A2E"
    surface-container: "#1A2238"
    surface-container-high: "#232D47"
    surface-container-highest: "#2E3957"
    on-surface: "#F3F4F6"
    surface-variant: "#334155"
    on-surface-variant: "#9FACBF"
    outline: "#64748B"
    outline-variant: "#1E293B"
    inverse-surface: "#F3F4F6"
    inverse-on-surface: "#111827"
    inverse-primary: "#BA0049"
    shadow: "#000000"
    scrim: "#000000"
```

## Typography

Hệ thống chữ sử dụng **Be Vietnam Pro** cho toàn bộ tiêu đề và nội dung giao diện nhằm tối ưu dấu tiếng Việt hiện đại, tròn trịa và dễ đọc ở mọi kích thước. **Source Code Pro** được dùng cho mã vé, mã đơn hàng và bộ đếm thời gian (`tabular-nums`).

```yaml
typography:
  display-lg:
    fontFamily: "Be Vietnam Pro"
    fontSize: 36px
    fontWeight: 700
    lineHeight: 44px
    letterSpacing: -0.5px
  display-lg-mobile:
    fontFamily: "Be Vietnam Pro"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 34px
    letterSpacing: -0.3px
  headline-lg:
    fontFamily: "Be Vietnam Pro"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 36px
    letterSpacing: -0.3px
  headline-lg-mobile:
    fontFamily: "Be Vietnam Pro"
    fontSize: 22px
    fontWeight: 700
    lineHeight: 28px
    letterSpacing: -0.2px
  headline-md:
    fontFamily: "Be Vietnam Pro"
    fontSize: 22px
    fontWeight: 600
    lineHeight: 28px
    letterSpacing: -0.2px
  headline-sm:
    fontFamily: "Be Vietnam Pro"
    fontSize: 18px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: -0.1px
  title-lg:
    fontFamily: "Be Vietnam Pro"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 22px
    letterSpacing: 0px
  title-md:
    fontFamily: "Be Vietnam Pro"
    fontSize: 15px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0px
  body-lg:
    fontFamily: "Be Vietnam Pro"
    fontSize: 16px
    fontWeight: 400
    lineHeight: 24px
    letterSpacing: 0px
  body-md:
    fontFamily: "Be Vietnam Pro"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  body-sm:
    fontFamily: "Be Vietnam Pro"
    fontSize: 13px
    fontWeight: 400
    lineHeight: 18px
    letterSpacing: 0px
  label-lg:
    fontFamily: "Be Vietnam Pro"
    fontSize: 14px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0px
  label-md:
    fontFamily: "Be Vietnam Pro"
    fontSize: 13px
    fontWeight: 500
    lineHeight: 18px
    letterSpacing: 0px
  label-sm:
    fontFamily: "Be Vietnam Pro"
    fontSize: 12px
    fontWeight: 600
    lineHeight: 16px
    letterSpacing: 0.2px
  mono-md:
    fontFamily: "Source Code Pro"
    fontSize: 14px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0.3px
    fontFeature: "tnum"
  mono-sm:
    fontFamily: "Source Code Pro"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0.2px
    fontFeature: "tnum"
```

## Layout & Spacing

Bố cục sử dụng lưới **12 cột linh hoạt** trên desktop (`max-width: 1280px`, padding ngang `24px`–`40px`) và **1–2 cột** trên mobile (`375px`–`390px`, padding ngang `16px`). Mọi khoảng cách tuân theo bội số `4px` để giữ nhịp điệu thẳng hàng. Vùng bấm tương tác tối thiểu `44×44px`.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 12px
  gutter-lg: 16px
  gutter-xl: 24px
  section: 40px
  page-margin: 24px
```

## Elevation & Depth

Phong cách **Airbnb Clean Surface**: phân tách nội dung bằng khoảng trắng, đường kẻ mảnh màu `outline-variant` (`#EBEBEB`), và bóng đổ khuếch tán rất nhẹ (`0 6px 16px rgba(0, 0, 0, 0.08)` hoặc `0 2px 8px rgba(0, 0, 0, 0.04)`) dành riêng cho thanh tìm kiếm pill, thẻ đặt vé sticky (booking widget) và menu nổi. Không dùng glassmorphism (`backdrop-blur`), không dùng bóng đổ gắt.

## Shapes

Bo góc mềm mại, thân thiện theo chuẩn Airbnb: thẻ ảnh sự kiện bo `16px` (`rounded-lg`), nút bấm bo `10px`–`12px` (`rounded-md`), thẻ nổi lớn và banner bo `24px` (`rounded-xl`), thanh tìm kiếm và chip lọc bo tròn hoàn toàn (`9999px`).

```yaml
rounded:
  sm: 8px
  DEFAULT: 10px
  md: 12px
  lg: 16px
  xl: 24px
  full: 9999px
```

## Motion & Micro-interaction

Chuyển động nhanh, tự nhiên và tiết chế. Phản hồi hover/active diễn ra trong `150ms` với `ease-out`; các thẻ ảnh sự kiện phóng nhẹ `scale(1.03)` bên trong khung `overflow-hidden` khi rê chuột. Tuân thủ `prefers-reduced-motion`, chỉ animate `transform`, `opacity` và màu sắc.

```yaml
motion:
  state-change:
    duration: 150ms
    delay: 0ms
    timingFunction: ease-out
  surface-enter:
    duration: 220ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  surface-exit:
    duration: 150ms
    delay: 0ms
    timingFunction: cubic-bezier(0.3, 0, 1, 1)
```

## Voice & Content Strategy

- **Giọng văn:** Gần gũi, rõ ràng, đáng tin cậy. Tập trung vào trải nghiệm sự kiện và hành động cụ thể.
- **Viết hoa:** Sentence case cho tiêu đề, nhãn và nút bấm; chỉ viết hoa chữ cái đầu câu và danh từ riêng.
- **Nhãn hành động:** Dùng động từ cụ thể (`Xem chi tiết`, `Mua vé ngay`, `Nhắc tôi khi mở bán`, `Huỷ giữ chỗ`, `Tải vé (PDF)`).
- **Định dạng số & ngày:** Giá tiền `1.250.000 đ` (dấu chấm phân nghìn, `đ` cuối), `tabular-nums` cho giá, số lượng, đồng hồ đếm ngược và mã vé. Ngày giờ: `Thứ Bảy, 20/12 · 19:30`.

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Badge** → `@components/badge.html` — `badge-numeric`, `badge-dot`
- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Chip** → `@components/chip.html` — `chip-action`, `chip-input`, `chip-with-icon`
- **Stepper** → `@components/stepper.html` — `stepper-standard`, `stepper-invalid`
