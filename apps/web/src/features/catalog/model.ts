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
  return href("/", filters, new URLSearchParams());
}

export function searchHref(q: string, filters: CatalogFilters, page = 1) {
  const params = new URLSearchParams();
  if (q) params.set("q", q);
  if (page > 1) params.set("page", String(page));
  return href("/search", filters, params);
}

function href(path: string, filters: CatalogFilters, params: URLSearchParams) {
  if (filters.category) params.set("category", filters.category);
  if (filters.city) params.set("city", filters.city);
  if (filters.when) params.set("when", filters.when);
  const query = params.toString();
  return query ? `${path}?${query}` : path;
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
