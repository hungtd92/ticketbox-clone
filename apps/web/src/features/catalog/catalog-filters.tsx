"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Badge } from "@ticketbox/ui/badge";
import { catalogFilters, catalogHref, type CatalogFilters } from "./model";

const categories = [
  { label: "Tất cả", value: undefined },
  { label: "Nhạc sống", value: "Nhạc sống" },
  { label: "Sân khấu & kịch", value: "Kịch nói" },
  { label: "Hội thảo", value: "Hội thảo" },
  { label: "Thể thao", value: "Thể thao" },
  { label: "Khác", value: "Khác" },
];
const cities = ["TP. Hồ Chí Minh", "Hà Nội", "Đà Nẵng", "Đà Lạt"];
const select = "min-h-target w-full rounded-control border border-border-strong bg-surface px-3 text-ui";

export function CategoryChips() {
  const params = useSearchParams();
  const filters = catalogFilters(params.get("category"), params.get("city"), params.get("when"));
  return (
    <nav aria-label="Danh mục sự kiện" className="mx-auto flex max-w-page flex-wrap gap-2 px-6 pb-3">
      {categories.map(({ label, value }) => {
        const active = filters.category === value;
        return (
          <Link
            key={label}
            href={catalogHref({ ...filters, category: value })}
            aria-current={active ? "page" : undefined}
            className={`inline-flex min-h-target items-center rounded-full border px-4 text-ui ${active ? "border-primary bg-primary-soft text-primary-ink" : "border-border bg-surface text-ink-2"}`}
          >
            {label}
          </Link>
        );
      })}
    </nav>
  );
}

export function CatalogFiltersBar({ filters }: { filters: CatalogFilters }) {
  const router = useRouter();
  const availableCities = filters.city && !cities.includes(filters.city) ? [...cities, filters.city] : cities;
  return (
    <div className="grid grid-cols-2 gap-2 sm:grid-cols-3">
      <label className="grid gap-1 text-caption text-muted">
        Thành phố
        <select className={select} value={filters.city ?? ""} onChange={(event) => {
          router.push(catalogHref({ ...filters, city: event.target.value || undefined }));
        }}>
          <option value="">Tất cả</option>
          {availableCities.map((city) => <option key={city}>{city}</option>)}
        </select>
      </label>
      <label className="grid gap-1 text-caption text-muted">
        Thời gian
        <select className={select} value={filters.when ?? "all"} onChange={(event) => {
          const when = event.target.value;
          router.push(catalogHref({ ...filters, when: when === "weekend" || when === "month" ? when : undefined }));
        }}>
          <option value="all">Mọi lúc</option>
          <option value="weekend">Cuối tuần này</option>
          <option value="month">Tháng này</option>
        </select>
      </label>
      <label className="grid gap-1 text-caption text-muted">
        <span>Giá <Badge className="px-2 py-0">M2.1</Badge></span>
        <select disabled className={`${select} bg-disabled-surface text-disabled`}><option>Mọi mức giá</option></select>
      </label>
    </div>
  );
}
