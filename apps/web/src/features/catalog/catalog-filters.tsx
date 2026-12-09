"use client";

import Link from "next/link";
import { Icon } from "@ticketbox/ui/icon";
import { useRouter, useSearchParams } from "next/navigation";
import { catalogFilters, catalogHref, priceRange, priceRanges, searchHref, type CatalogFilters } from "./model";

const categories = [
  { label: "Tất cả", icon: "apps", value: undefined },
  { label: "Nhạc sống", icon: "music_note", value: "Nhạc sống" },
  { label: "Sân khấu & kịch", icon: "theater_comedy", value: "Kịch nói" },
  { label: "Hội thảo", icon: "co_present", value: "Hội thảo" },
  { label: "Thể thao", icon: "directions_run", value: "Thể thao" },
  { label: "Khác", icon: "palette", value: "Khác" },
];
const cities = ["TP. Hồ Chí Minh", "Hà Nội", "Đà Nẵng", "Đà Lạt"];
const select = "min-h-target max-w-full rounded-full border border-border bg-surface px-gutter-lg text-body-sm text-ink focus-visible:outline-primary";

export function CityOptions({ city, emptyLabel }: { city?: string; emptyLabel: string }) {
  const availableCities = city && !cities.includes(city) ? [...cities, city] : cities;
  return (
    <>
      <option value="">{emptyLabel}</option>
      {availableCities.map((value) => <option key={value}>{value}</option>)}
    </>
  );
}

export function CategoryChips() {
  const params = useSearchParams();
  const filters = catalogFilters(params.get("category"), params.get("city"), params.get("when"), params.get("price"));
  return (
    <nav aria-label="Danh mục" className="mx-auto flex max-w-page gap-gutter-xl overflow-x-auto whitespace-nowrap px-gutter-lg lg:gap-8 lg:px-section">
      {categories.map(({ label, value, icon }) => {
        const active = filters.category === value;
        return (
          <Link
            key={label}
            href={catalogHref({ ...filters, category: value })}
            aria-current={active ? "page" : undefined}
            className={`inline-flex shrink-0 flex-col items-center gap-gutter-xs border-b-2 py-gutter-md text-label-md font-semibold focus-visible:outline-primary ${active ? "border-ink text-ink" : "border-transparent text-muted hover:text-ink"}`}
          >
            <Icon name={icon} className="text-headline-md" />
            {label}
          </Link>
        );
      })}
    </nav>
  );
}

export function CatalogFiltersBar({ filters, searchTerm }: { filters: CatalogFilters; searchTerm?: string }) {
  const router = useRouter();
  const availableCategories = categories.some(({ value }) => value === filters.category)
    ? categories
    : [...categories, { label: filters.category ?? "", value: filters.category }];
  function update(next: CatalogFilters) {
    router.push(searchTerm === undefined ? catalogHref(next) : searchHref(searchTerm, next));
  }

  return (
    <div className="flex flex-wrap gap-gutter-sm">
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
          <CityOptions city={filters.city} emptyLabel="Tất cả thành phố" />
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
