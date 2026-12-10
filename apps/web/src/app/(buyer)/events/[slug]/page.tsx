import { Suspense } from "react";
import { Button } from "@ticketbox/ui/button";
import { Icon } from "@ticketbox/ui/icon";
import Link from "next/link";
import { notFound } from "next/navigation";
import { loadEventDetail } from "../../../../features/catalog/catalog-api";
import { EventCover } from "../../../../features/catalog/event-card";
import { catalogHref } from "../../../../features/catalog/model";
import { ShowtimePicker } from "../../../../features/catalog/showtime-picker";

export const revalidate = 60;

export function generateStaticParams() {
  return [];
}

export default async function EventPage({ params }: { params: Promise<{ slug: string }> }) {
  const { slug } = await params;
  const event = await loadEventDetail(slug);
  if (!event) notFound();

  return (
    <div className="space-y-6">
      <nav aria-label="Đường dẫn" className="flex flex-wrap items-center gap-2 text-body-md text-muted">
        <Link className="inline-flex min-h-target items-center text-primary-ink" href="/">Trang chủ</Link>
        <span aria-hidden>/</span>
        <Link className="inline-flex min-h-target items-center text-primary-ink" href={catalogHref({ category: event.category })}>{event.category}</Link>
        <span aria-hidden>/</span>
        <span aria-current="page">{event.title}</span>
      </nav>
      <header className="flex flex-wrap items-end justify-between gap-gutter-md">
        <div className="min-w-0 space-y-gutter-sm">
          <p className="text-label-sm font-semibold uppercase text-primary">{event.category}</p>
          <h1 className="break-words text-headline-lg-mobile font-bold md:text-headline-lg">{event.title}</h1>
          <div className="flex flex-wrap items-center gap-x-gutter-lg gap-y-gutter-xs text-body-md text-muted">
            {event.venue && <p className="flex items-center gap-gutter-xs"><Icon name="location_on" className="!text-base" />{event.venue.name} · {event.venue.city}</p>}
            <p>BTC: <span className="font-medium text-ink">{event.organizerName}</span></p>
          </div>
        </div>
        <div className="flex flex-wrap gap-gutter-xs">
          <Button disabled variant="secondary" className="gap-gutter-xs disabled:border-transparent disabled:bg-transparent"><Icon name="ios_share" className="!text-base" />Chia sẻ · V3</Button>
          <Button disabled variant="secondary" className="gap-gutter-xs disabled:border-transparent disabled:bg-transparent"><Icon name="favorite_border" className="!text-base" />Lưu · V3</Button>
        </div>
      </header>
      <EventCover url={event.coverUrl} className="h-[200px] rounded-xl md:h-[320px]" />
      <Suspense><ShowtimePicker event={event} /></Suspense>
    </div>
  );
}
