import Link from "next/link";
import Image from "next/image";
import { Badge } from "@ticketbox/ui/badge";
import { ImagePlaceholder } from "@ticketbox/ui/image-placeholder";
import { eventTime, ticketPrice, type EventCardData } from "./model";

export function EventCover({ url, className }: { url: string | null; className: string }) {
  return (
    <div className={`relative overflow-hidden bg-surface-container-low [&>div]:h-full [&>div]:rounded-none ${className}`}>
      {url ? <Image src={url} alt="" fill unoptimized className="object-cover" /> : <ImagePlaceholder />}
    </div>
  );
}

export function SaleBadge({ event }: { event: EventCardData }) {
  if (event.soldOut) return <Badge variant="error">Hết vé</Badge>;
  switch (event.saleStatus) {
    case "upcoming_sale":
      return <Badge variant="warning">Mở bán {event.saleStartsAt ? eventTime(event.saleStartsAt) : "sắp tới"}</Badge>;
    case "on_sale":
      return <Badge variant="success">Đang mở bán</Badge>;
    case "sale_ended":
      return <Badge>Đã đóng bán</Badge>;
  }
}

export function EventPrice({ minPrice }: { minPrice?: number | null }) {
  if (minPrice == null) return null;
  return <p className="text-body-md">{minPrice > 0 && "Từ "}<strong>{ticketPrice(minPrice)}</strong></p>;
}

export function EventCard({ event }: { event: EventCardData }) {
  return (
    <Link
      href={`/events/${encodeURIComponent(event.slug)}`}
      className="block overflow-hidden rounded-lg border border-border bg-surface focus-visible:outline focus-visible:outline-2 focus-visible:outline-primary"
    >
      <EventCover url={event.coverUrl} className="h-[150px]" />
      <div className="space-y-2 p-4">
        <p className="text-body-sm font-semibold uppercase text-primary-ink">{event.category}</p>
        <h3 className="text-base font-bold">{event.title}</h3>
        <p className="text-body-md text-muted">
          {event.nextShowtimeAt ? eventTime(event.nextShowtimeAt) : "Chưa có suất sắp diễn ra"}
          {event.city && ` · ${event.city}`}
        </p>
        <EventPrice minPrice={event.minPrice} />
        <SaleBadge event={event} />
      </div>
    </Link>
  );
}

export function EventResultsState({ state }: { state: "empty" | "error" | "loading" }) {
  if (state === "empty") return <p className="py-8 text-muted">Chưa có sự kiện phù hợp</p>;
  if (state === "error") return <p role="alert" className="py-4 text-danger">Không thể tải danh sách sự kiện.</p>;
  return (
    <div role="status" aria-label="Đang tải sự kiện" className="grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
      {Array.from({ length: 4 }, (_, index) => (
        <div key={index} aria-hidden className="h-60 rounded-lg border border-border bg-surface">
          <div className="h-[150px] rounded-t-lg bg-border" />
        </div>
      ))}
    </div>
  );
}
