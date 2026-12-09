const timeFormat = new Intl.DateTimeFormat("vi-VN", { hour: "2-digit", minute: "2-digit", hourCycle: "h23", timeZone: "Asia/Ho_Chi_Minh" });
const dateFormat = new Intl.DateTimeFormat("en-GB", { day: "2-digit", month: "2-digit", timeZone: "Asia/Ho_Chi_Minh" });

export function time(value: string) {
  return timeFormat.format(new Date(value));
}

export function dateTime(value: string) {
  return `${dateFormat.format(new Date(value))} · ${time(value)}`;
}
