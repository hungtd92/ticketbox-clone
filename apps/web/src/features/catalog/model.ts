import type { loadEventDetail, loadEventPage } from "./catalog-api";

export type EventPageData = Awaited<ReturnType<typeof loadEventPage>>;
export type EventCardData = EventPageData["items"][number];
export type EventDetailData = NonNullable<Awaited<ReturnType<typeof loadEventDetail>>>;

export type CatalogFilters = {
  category?: string;
  city?: string;
  when?: "weekend" | "month";
};

export function catalogFilters(category: unknown, city: unknown, when: unknown): CatalogFilters {
  return {
    category: typeof category === "string" && category ? category : undefined,
    city: typeof city === "string" && city ? city : undefined,
    when: when === "weekend" || when === "month" ? when : undefined,
  };
}

export function catalogHref(filters: CatalogFilters) {
  const params = new URLSearchParams();
  if (filters.category) params.set("category", filters.category);
  if (filters.city) params.set("city", filters.city);
  if (filters.when) params.set("when", filters.when);
  const query = params.toString();
  return query ? `/?${query}` : "/";
}

const vietnam = { timeZone: "Asia/Ho_Chi_Minh" };
const localDate = new Intl.DateTimeFormat("vi-VN", {
  ...vietnam,
  weekday: "long",
  day: "2-digit",
  month: "2-digit",
});
const localTime = new Intl.DateTimeFormat("vi-VN", {
  ...vietnam,
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

export function eventTime(value: string) {
  const date = new Date(value);
  const parts = Object.fromEntries(localDate.formatToParts(date).map(({ type, value }) => [type, value]));
  const weekday = parts.weekday.replace(/(^|\s)\p{L}/gu, (match) => match.toLocaleUpperCase("vi"));
  return `${weekday}, ${parts.day}/${parts.month} · ${localTime.format(date)}`;
}
