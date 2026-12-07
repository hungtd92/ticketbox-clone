"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { api } from "../../lib/api";
import { Card } from "@ticketbox/ui/card";
import { EventPrice } from "./event-card";
import { eventTime, ticketPrice, type EventDetailData } from "./model";

export function ShowtimePicker({ event }: { event: EventDetailData }) {
  const [selectedId, setSelectedId] = useState<string>();
  const selected = event.showtimes.find((showtime) => showtime.id === selectedId)
    ?? event.showtimes.find((showtime) => showtime.saleStatus !== "sale_ended")
    ?? event.showtimes[0];
  const inventory = useQuery({
    queryKey: ["availability", selected?.id],
    enabled: !!selected,
    queryFn: async ({ signal }) => {
      const { data } = await api.GET("/api/v1/showtimes/{id}/availability", {
        params: { path: { id: selected!.id } }, signal,
      });
      if (!data) throw new Error("Không thể tải hạng vé.");
      return data.items;
    },
    refetchInterval: (query) => {
      const now = Date.now();
      const items = query.state.data ?? [];
      if (items.some((item) => item.saleStartsAt && item.saleEndsAt
        && Date.parse(item.saleStartsAt) <= now && now < Date.parse(item.saleEndsAt))) return 5_000;
      const next = Math.min(...items.map((item) => Date.parse(item.saleStartsAt ?? "")).filter((start) => start > now));
      return Number.isFinite(next) ? Math.min(next - now, 2_147_483_647) : false;
    },
  });
  const tickets = inventory.data ?? [];
  const maxPerOrder = Math.max(...tickets.map((item) => item.maxPerOrder));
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
              {tickets.length > 0 && ` Tối đa ${maxPerOrder} vé mỗi đơn.`}
            </p>
          </>
        ) : <p className="text-muted">Chưa có suất diễn.</p>}
        <h2 className="text-lg font-bold">Hạng vé</h2>
        {tickets.length > 0 && <EventPrice minPrice={Math.min(...tickets.map((ticket) => ticket.price))} />}
        {selected && inventory.isPending ? <p role="status">Đang tải hạng vé…</p>
          : inventory.isError ? <p role="alert" className="text-danger">{inventory.error.message}</p>
          : tickets.length === 0 ? <p className="text-muted">Chưa có hạng vé.</p>
          : <div className="overflow-x-auto rounded-control border border-border">
            <table className="w-full text-left text-ui">
              <thead className="border-b border-border text-muted"><tr>
                <th scope="col" className="p-3">Tên hạng</th><th scope="col" className="p-3">Giá</th>
                <th scope="col" className="p-3">Trạng thái</th>
                <th scope="col" className="p-3">Số lượng <Badge>M2.6</Badge></th>
              </tr></thead>
              <tbody className="divide-y divide-border">
                {tickets.map((ticket) => {
                  const soldOut = ticket.remaining === 0;
                  const almostGone = ticket.remaining <= Math.max(5, (ticket.totalQty ?? 0) / 10);
                  return <tr key={ticket.ticketTypeId}>
                    <th scope="row" className="p-3">
                      {ticket.name}
                      {ticket.description && <p className="font-normal text-muted">{ticket.description}</p>}
                    </th>
                    <td className="whitespace-nowrap p-3 font-semibold">{ticketPrice(ticket.price)}</td>
                    <td className="whitespace-nowrap p-3"><Badge variant={soldOut ? "danger" : almostGone ? "warning" : "success"}>
                      {soldOut ? "Hết vé" : almostGone ? "Sắp hết" : "Còn vé"}
                    </Badge></td>
                    <td className="p-3"><div className="flex items-center gap-2">
                      <Button variant="secondary" disabled aria-label={`Giảm số lượng ${ticket.name}`}>−</Button>
                      <span>0</span>
                      <Button variant="secondary" disabled aria-label={`Tăng số lượng ${ticket.name}`}>+</Button>
                    </div></td>
                  </tr>;
                })}
              </tbody>
            </table>
          </div>}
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
