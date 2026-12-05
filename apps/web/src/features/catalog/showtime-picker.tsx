"use client";

import { useState } from "react";
import { Card } from "@ticketbox/ui/card";
import { eventTime, type EventDetailData } from "./model";

export function ShowtimePicker({ event }: { event: EventDetailData }) {
  const [selectedId, setSelectedId] = useState<string>();
  const selected = event.showtimes.find((showtime) => showtime.id === selectedId)
    ?? event.showtimes.find((showtime) => showtime.saleStatus !== "sale_ended")
    ?? event.showtimes[0];
  const venue = selected?.venue ?? event.venue;

  return (
    <>
      <Card className="space-y-4 p-5">
        <h2 className="text-lg font-bold">Chọn suất diễn</h2>
        {selected ? (
          <>
            <div role="group" aria-label="Suất diễn" className="flex flex-wrap gap-2">
              {event.showtimes.map((showtime) => {
                const active = selected.id === showtime.id;
                return (
                  <button
                    type="button"
                    key={showtime.id}
                    aria-pressed={active}
                    className={`min-h-target rounded-control border-2 px-3 py-2 text-left text-ui font-semibold ${active ? "border-primary bg-primary-soft" : "border-border-strong"}`}
                    onClick={() => setSelectedId(showtime.id)}
                  >
                    {eventTime(showtime.startsAt)}
                  </button>
                );
              })}
            </div>
            <p aria-live="polite" className="rounded-control bg-warning-soft p-3 text-ui text-warning-ink">
              Suất này {selected.saleStatus === "sale_ended" ? "đã đóng bán. Đã mở bán lúc " : "mở bán lúc "}
              {eventTime(selected.saleStartsAt)}{selected.queueEnabled ? " và có phòng chờ." : "."}
            </p>
          </>
        ) : <p className="text-muted">Chưa có suất diễn.</p>}
        <h2 className="text-lg font-bold">Hạng vé</h2>
        <p className="rounded-control border border-border p-4 text-muted">Hạng vé sẽ hiển thị khi mở bán</p>
      </Card>
      <Card className="space-y-4 p-5">
        <h2 className="text-lg font-bold">Giới thiệu</h2>
        <p className="whitespace-pre-wrap text-ink-2">{event.description}</p>
        <h2 className="text-lg font-bold">Địa điểm</h2>
        {venue ? (
          <div className="space-y-1 rounded-control bg-bg p-4 text-ink-2">
            <p className="font-semibold">{venue.name}</p>
            <p>{venue.address}, {venue.city}</p>
          </div>
        ) : <p className="text-muted">Chưa có thông tin địa điểm.</p>}
      </Card>
    </>
  );
}
