"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { catalogFilters, catalogHref, priceRange, priceRanges, searchHref, type CatalogFilters } from "./model";

const categories = [
  { label: "Tất cả", value: undefined },
  { label: "Nhạc sống", value: "Nhạc sống" },
  { label: "Sân khấu & kịch", value: "Kịch nói" },
  { label: "Hội thảo", value: "Hội thảo" },
  { label: "Thể thao", value: "Thể thao" },
  { label: "Khác", value: "Khác" },
];
const cities = ["TP. Hồ Chí Minh", "Hà Nội", "Đà Nẵng", "Đà Lạt"];
const select = "min-h-target w-full rounded-md border border-border-strong bg-surface px-3 text-body-md";

export function CategoryChips() {
  const params = useSearchParams();
  const filters = catalogFilters(params.get("category"), params.get("city"), params.get("when"), params.get("price"));
  return (
    <nav aria-label="Danh mục sự kiện" className="mx-auto flex max-w-page flex-wrap gap-2 px-6 pb-3">
      {categories.map(({ label, value }) => {
        const active = filters.category === value;
        return (
          <Link
            key={label}
            href={catalogHref({ ...filters, category: value })}
            aria-current={active ? "page" : undefined}
            className={`inline-flex min-h-target items-center rounded-full border px-4 text-body-md ${active ? "border-primary bg-primary-soft text-primary-ink" : "border-border bg-surface text-ink-2"}`}
          >
            {label}
          </Link>
        );
      })}
    </nav>
  );
}

export function CatalogFiltersBar({ filters, searchTerm }: { filters: CatalogFilters; searchTerm?: string }) {
  const router = useRouter();
  const availableCities = filters.city && !cities.includes(filters.city) ? [...cities, filters.city] : cities;
  const availableCategories = categories.some(({ value }) => value === filters.category)
    ? categories
    : [...categories, { label: filters.category ?? "", value: filters.category }];
  function update(next: CatalogFilters) {
    router.push(searchTerm === undefined ? catalogHref(next) : searchHref(searchTerm, next));
  }

  return (
    <div className={`grid grid-cols-2 gap-2 ${searchTerm === undefined ? "sm:grid-cols-3" : "sm:grid-cols-4"}`}>
      {searchTerm !== undefined && (
        <label className="grid gap-1 text-body-sm text-muted">
          Danh mục
          <select className={select} value={filters.category ?? ""} onChange={(event) => {
            update({ ...filters, category: event.target.value || undefined });
          }}>
            {availableCategories.map(({ label, value }) => <option key={label} value={value ?? ""}>{label}</option>)}
          </select>
        </label>
      )}
      <label className="grid gap-1 text-body-sm text-muted">
        Thành phố
        <select className={select} value={filters.city ?? ""} onChange={(event) => {
          update({ ...filters, city: event.target.value || undefined });
        }}>
          <option value="">Tất cả</option>
          {availableCities.map((city) => <option key={city}>{city}</option>)}
        </select>
      </label>
      <label className="grid gap-1 text-body-sm text-muted">
        Thời gian
        <select className={select} value={filters.when ?? "all"} onChange={(event) => {
          const when = event.target.value;
          update({ ...filters, when: when === "weekend" || when === "month" ? when : undefined });
        }}>
          <option value="all">Mọi lúc</option>
          <option value="weekend">Cuối tuần này</option>
          <option value="month">Tháng này</option>
        </select>
      </label>
      <label className="grid gap-1 text-body-sm text-muted">
        Giá
        <select className={select} value={filters.price ?? ""} onChange={(event) => {
          update({ ...filters, price: priceRange(event.target.value) });
        }}>
          <option value="">Mọi mức giá</option>
          {Object.entries(priceRanges).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select>
      </label>
    </div>
  );
}
