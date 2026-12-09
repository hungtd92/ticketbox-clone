import type { loadEventDetail, loadEventPage } from "./catalog-api";

export type EventPageData = Awaited<ReturnType<typeof loadEventPage>>;
export type EventCardData = EventPageData["items"][number];
export type EventDetailData = NonNullable<Awaited<ReturnType<typeof loadEventDetail>>>;

export type CatalogFilters = {
  category?: string;
  city?: string;
  price?: PriceRange;
  when?: "weekend" | "month";
};

export const priceRanges = {
  free: "Miễn phí",
  under_500k: "Dưới 500.000 đ",
  "500k_1m": "500.000–1.000.000 đ",
  over_1m: "Trên 1.000.000 đ",
} as const;
type PriceRange = keyof typeof priceRanges;

export function priceRange(value: unknown): PriceRange | undefined {
  return typeof value === "string" && Object.hasOwn(priceRanges, value) ? value as PriceRange : undefined;
}

const vnd = new Intl.NumberFormat("vi-VN");

export function ticketPrice(value: number) {
  return value === 0 ? "Miễn phí" : `${vnd.format(value)} đ`;
}

export function catalogFilters(category: unknown, city: unknown, when: unknown, price?: unknown): CatalogFilters {
  return {
    category: typeof category === "string" && category ? category : undefined,
    city: typeof city === "string" && city ? city : undefined,
    price: priceRange(price),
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
  if (filters.price) params.set("price", filters.price);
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

const shortDate = new Intl.DateTimeFormat("vi-VN", {
  ...vietnam,
  day: "2-digit",
  month: "2-digit",
});

export function eventDate(value: string) {
  const parts = shortDate.formatToParts(new Date(value));
  const day = parts.find((part) => part.type === "day")?.value;
  const month = parts.find((part) => part.type === "month")?.value;
  return `${day}/${month}`;
}

export function eventDateAndTime(value: string) {
  return `${eventDate(value)} · ${localTime.format(new Date(value))}`;
}

export function showtimeClock(value: string) {
  return localTime.format(new Date(value));
}

export function showtimeDate(value: string) {
  const date = new Date(value);
  const parts = Object.fromEntries(localDate.formatToParts(date).map(({ type, value }) => [type, value]));
  const weekday = parts.weekday.replace(/(^|\s)\p{L}/gu, (match) => match.toLocaleUpperCase("vi"));
  return `${weekday}, ${parts.day}/${parts.month}`;
}

export function eventTime(value: string) {
  return `${showtimeDate(value)} · ${showtimeClock(value)}`;
}
