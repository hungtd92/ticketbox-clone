import Link from "next/link";
import { notFound } from "next/navigation";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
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
      <nav aria-label="Đường dẫn" className="flex flex-wrap items-center gap-2 text-ui text-muted">
        <Link className="inline-flex min-h-target items-center text-primary-ink" href="/">Trang chủ</Link>
        <span aria-hidden>/</span>
        <Link className="inline-flex min-h-target items-center text-primary-ink" href={catalogHref({ category: event.category })}>{event.category}</Link>
        <span aria-hidden>/</span>
        <span aria-current="page">{event.title}</span>
      </nav>
      <EventCover url={event.coverUrl} className="h-52 rounded-2xl md:h-[320px]" />
      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(300px,29%)]">
        <div className="min-w-0 space-y-6">
          <header className="space-y-2">
            <p className="text-caption font-semibold uppercase text-primary-ink">{event.category}</p>
            <h1 className="break-words text-3xl font-bold">{event.title}</h1>
            <div className="flex flex-wrap gap-x-6 gap-y-2 text-ui text-ink-2">
              {event.venue && <p>{event.venue.name}, {event.venue.city}</p>}
              <p>Ban tổ chức {event.organizerName}</p>
            </div>
          </header>
          <ShowtimePicker event={event} />
        </div>
        <Card className="space-y-4 p-5 lg:sticky lg:top-6">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-lg font-bold">Đơn của bạn</h2>
            <Badge>M2.6</Badge>
          </div>
          <Button disabled className="w-full">Mua vé</Button>
        </Card>
      </div>
    </div>
  );
}
