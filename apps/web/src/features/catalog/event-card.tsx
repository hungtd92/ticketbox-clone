import Link from "next/link";
import Image from "next/image";
import type { ReactNode } from "react";
import { Badge } from "@ticketbox/ui/badge";
import { ImagePlaceholder } from "@ticketbox/ui/image-placeholder";
import { eventDate, eventDateAndTime, ticketPrice, type EventCardData } from "./model";

export function EventCover({ url, className, children, zoom }: { url: string | null; className: string; children?: ReactNode; zoom?: boolean }) {
  return (
    <div className={`relative overflow-hidden bg-surface-container-low [&>div]:h-full [&>div]:w-full [&>div]:rounded-none ${className}`}>
      {url ? <Image src={url} alt="" fill unoptimized className={zoom ? "object-cover motion-safe:transition-transform motion-safe:duration-150 motion-safe:ease-out motion-safe:group-hover:scale-[1.03]" : "object-cover"} /> : <ImagePlaceholder />}
      {children}
    </div>
  );
}

export function SaleBadge({ event, detailed }: { event: EventCardData; detailed?: boolean }) {
  if (event.soldOut) return <Badge variant="error">Hết vé</Badge>;
  switch (event.saleStatus) {
    case "upcoming_sale":
      return <Badge variant="warning">Mở bán {event.saleStartsAt ? (detailed ? eventDateAndTime(event.saleStartsAt) : eventDate(event.saleStartsAt)) : "sắp tới"}</Badge>;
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
      className="group block min-w-0 rounded-lg focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary"
    >
      <EventCover url={event.coverUrl} className="aspect-[4/3] rounded-lg" zoom>
        <span className="absolute left-gutter-md top-gutter-md"><SaleBadge event={event} /></span>
      </EventCover>
      <div className="mt-gutter-lg space-y-gutter-xs break-words">
        <p className="text-label-sm font-semibold uppercase text-muted">{event.category}</p>
        <h3 className="text-title-lg font-bold">{event.title}</h3>
        <p className="text-body-sm text-muted">
          {event.nextShowtimeAt ? eventDateAndTime(event.nextShowtimeAt) : "Chưa có suất sắp diễn ra"}
          {event.city && ` · ${event.city}`}
        </p>
        <EventPrice minPrice={event.minPrice} />
      </div>
    </Link>
  );
}

export function EventGrid({ children }: { children: ReactNode }) {
  return <div className="grid grid-cols-1 gap-gutter-xl sm:grid-cols-2 lg:grid-cols-4">{children}</div>;
}

export function EventResultsState({ state }: { state: "empty" | "error" | "loading" }) {
  if (state === "empty") return <p className="py-8 text-muted">Chưa có sự kiện phù hợp</p>;
  if (state === "error") return <p role="alert" className="py-4 text-danger">Không thể tải danh sách sự kiện.</p>;
  return (
    <div role="status" aria-label="Đang tải sự kiện">
      <EventGrid>
        {Array.from({ length: 4 }, (_, index) => (
          <div key={index} aria-hidden className="space-y-gutter-sm">
            <div className="aspect-[4/3] rounded-lg bg-surface-container-low" />
            <div className="h-4 w-2/3 rounded-sm bg-surface-container-low" />
            <div className="h-4 w-1/2 rounded-sm bg-surface-container-low" />
          </div>
        ))}
      </EventGrid>
    </div>
  );
}
