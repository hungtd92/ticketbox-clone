import { Suspense } from "react";
import Link from "next/link";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Icon } from "@ticketbox/ui/icon";
import { loadEventDetail, loadEventPage } from "../../features/catalog/catalog-api";
import { CatalogFiltersBar } from "../../features/catalog/catalog-filters";
import { CatalogResults } from "../../features/catalog/catalog-results";
import { EventCover, EventPrice, EventResultsState, SaleBadge } from "../../features/catalog/event-card";
import { catalogFilters, eventTime, type CatalogFilters, type EventPageData } from "../../features/catalog/model";

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

async function FeaturedEvent({ page }: { page: Promise<EventPageData | null> }) {
  const featured = await page;
  if (!featured) return <p role="alert" className="text-danger">Không thể tải sự kiện nổi bật.</p>;
  const event = featured.items[0];
  if (!event) return null;
  const detail = await loadEventDetail(event.slug).catch(() => null);
  const location = [detail?.venue?.name, event.city].filter(Boolean).join(" · ");

  return (
    <section aria-label="Sự kiện nổi bật">
      <Card variant="elevated" className="grid overflow-hidden md:grid-cols-[7fr_5fr]">
        <EventCover url={event.coverUrl} className="aspect-video md:aspect-auto md:min-h-96" />
        <div className="flex min-w-0 flex-col items-start justify-center gap-gutter-lg p-gutter-xl lg:p-section">
          <SaleBadge event={event} detailed />
          <h1 className="break-words text-headline-lg-mobile font-bold md:text-headline-lg">{event.title}</h1>
          <div className="space-y-gutter-xs text-body-md text-muted">
            {location && <p className="flex items-center gap-gutter-sm"><Icon name="location_on" className="text-headline-sm" />{location}</p>}
            {event.nextShowtimeAt && <p className="flex items-center gap-gutter-sm"><Icon name="calendar_today" className="text-headline-sm" />{eventTime(event.nextShowtimeAt)}</p>}
          </div>
          <EventPrice minPrice={event.minPrice} />
          <div className="flex flex-wrap gap-gutter-md">
            <Button asChild><Link href={`/events/${encodeURIComponent(event.slug)}`}>Xem chi tiết</Link></Button>
            <Button disabled variant="secondary" className="gap-gutter-sm"><Icon name="notifications" className="text-headline-sm" />Nhắc tôi · V3</Button>
          </div>
        </div>
      </Card>
    </section>
  );
}

async function Events({ filters, page }: { filters: CatalogFilters; page: Promise<EventPageData | null> }) {
  const initial = await page;
  return <CatalogResults filters={filters} initial={initial} />;
}

export default async function HomePage({ searchParams }: { searchParams: SearchParams }) {
  const { category, city, when, price } = await searchParams;
  const filters = catalogFilters(category, city, when, price);
  const featuredPage = loadEventPage({}).catch(() => null);
  const eventsPage = Object.values(filters).some(Boolean) ? loadEventPage(filters).catch(() => null) : featuredPage;

  return (
    <div className="space-y-section">
      <Suspense fallback={<div role="status" aria-label="Đang tải sự kiện nổi bật" className="aspect-video rounded-xl bg-surface-container-low md:aspect-auto md:h-96" />}>
        <FeaturedEvent page={featuredPage} />
      </Suspense>
      <section aria-labelledby="upcoming-events" className="space-y-gutter-xl">
        <div className="flex flex-wrap items-end justify-between gap-gutter-lg">
          <div className="space-y-gutter-xs">
            <h2 id="upcoming-events" className="text-headline-md font-bold">Sự kiện sắp diễn ra</h2>
            <p className="text-body-sm text-muted">Khám phá những chương trình được yêu thích nhất tuần này</p>
          </div>
          <CatalogFiltersBar filters={filters} />
        </div>
        <Suspense key={JSON.stringify(filters)} fallback={<EventResultsState state="loading" />}>
          <Events filters={filters} page={eventsPage} />
        </Suspense>
      </section>
    </div>
  );
}
