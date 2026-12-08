import { Suspense } from "react";
import Link from "next/link";
import { Button } from "@ticketbox/ui/button";
import BackendHealth from "../../features/catalog/backend-health";
import { loadEventDetail, loadEventPage, loadFeaturedEvent } from "../../features/catalog/catalog-api";
import { CatalogFiltersBar } from "../../features/catalog/catalog-filters";
import { CatalogResults } from "../../features/catalog/catalog-results";
import { EventCover, EventPrice, EventResultsState, SaleBadge } from "../../features/catalog/event-card";
import { catalogFilters, eventTime, type CatalogFilters } from "../../features/catalog/model";

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

async function FeaturedEvent() {
  const [featured] = await Promise.allSettled([loadFeaturedEvent()]);
  if (featured.status === "rejected") return <p role="alert" className="text-danger">Không thể tải sự kiện nổi bật.</p>;
  const event = featured.value;
  if (!event) return null;
  const detail = await loadEventDetail(event.slug).catch(() => null);
  const location = [detail?.venue?.name, event.city].filter(Boolean).join(" · ");

  return (
    <section aria-label="Sự kiện nổi bật" className="grid overflow-hidden rounded-2xl border border-border bg-surface md:grid-cols-2">
      <EventCover url={event.coverUrl} className="min-h-52 md:min-h-[300px]" />
      <div className="flex flex-col items-start justify-center gap-4 p-6 md:p-12">
        <SaleBadge event={event} />
        <h1 className="text-3xl font-bold">{event.title}</h1>
        <p className="text-body-md text-muted">
          {[location, event.nextShowtimeAt && eventTime(event.nextShowtimeAt)].filter(Boolean).join(" · ")}
        </p>
        <EventPrice minPrice={event.minPrice} />
        <div className="flex flex-wrap gap-3">
          <Button asChild><Link href={`/events/${encodeURIComponent(event.slug)}`}>Xem chi tiết</Link></Button>
          <Button disabled variant="secondary">Nhắc tôi khi mở bán</Button>
        </div>
      </div>
    </section>
  );
}

async function Events({ filters }: { filters: CatalogFilters }) {
  const initial = await loadEventPage(filters).catch(() => null);
  return <CatalogResults filters={filters} initial={initial} />;
}

export default async function HomePage({ searchParams }: { searchParams: SearchParams }) {
  const { category, city, when, price } = await searchParams;
  const filters = catalogFilters(category, city, when, price);

  return (
    <div className="space-y-7">
      <Suspense fallback={<div role="status" aria-label="Đang tải sự kiện nổi bật" className="h-52 rounded-2xl bg-border md:h-[300px]" />}>
        <FeaturedEvent />
      </Suspense>
      <section aria-labelledby="upcoming-events" className="space-y-4">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <h2 id="upcoming-events" className="text-2xl font-bold">Sự kiện sắp diễn ra</h2>
          <CatalogFiltersBar filters={filters} />
        </div>
        <Suspense key={JSON.stringify(filters)} fallback={<EventResultsState state="loading" />}>
          <Events filters={filters} />
        </Suspense>
      </section>
      <BackendHealth />
    </div>
  );
}
