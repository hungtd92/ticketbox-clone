"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { QuantityStepper } from "@ticketbox/ui/quantity-stepper";
import { useSession } from "../../lib/auth";
import { ApiProblem } from "../../lib/problem";
import { api } from "../../lib/api";
import { Card } from "@ticketbox/ui/card";
import { EventPrice } from "./event-card";
import { eventTime, ticketPrice, type EventDetailData } from "./model";

export function ShowtimePicker({ event, children }: { event: EventDetailData; children?: ReactNode }) {
  const router = useRouter();
  const session = useSession();
  const [quantities, setQuantities] = useState<Record<string, number>>({});
  const [problem, setProblem] = useState<ApiProblem>();
  const pending = useRef(false);
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    if (problem?.holdId && !dialog.current?.open) dialog.current?.showModal();
  }, [problem]);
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
  const items = tickets.filter((ticket) => ticket.saleStatus === "on_sale" && ticket.remaining > 0)
    .map((ticket) => ({ ...ticket, qty: Math.min(quantities[ticket.ticketTypeId] ?? 0, ticket.remaining, ticket.maxPerOrder) }))
    .filter((ticket) => ticket.qty > 0);
  const count = items.reduce((sum, item) => sum + item.qty, 0);
  const subtotal = items.reduce((sum, item) => sum + item.qty * item.price, 0);
  const buy = useMutation({
    mutationFn: async (key: string) => {
      // TODO(M4.1): Route queue-enabled showtimes through the waiting room.
      const { data, error } = await api.POST("/api/v1/holds", {
        headers: { Authorization: `Bearer ${session.data!.accessToken}` },
        params: { header: { "Idempotency-Key": key } },
        body: { showtimeId: selected!.id, items: items.map(({ ticketTypeId, qty }) => ({ ticketTypeId, qty })) },
      });
      if (!data) throw new ApiProblem(error);
      return data;
    },
    onSuccess: (hold) => router.push(`/checkout/${hold.holdId}`),
    onError: (error) => {
      pending.current = false;
      setProblem(error instanceof ApiProblem ? error : new ApiProblem());
      void inventory.refetch();
    },
  });
  const release = useMutation({
    mutationFn: async (id: string) => {
      const { error, response } = await api.DELETE("/api/v1/holds/{id}", {
        headers: { Authorization: `Bearer ${session.data!.accessToken}` },
        params: { path: { id } },
      });
      if (!response.ok) throw new ApiProblem(error);
    },
    onSuccess: () => {
      dialog.current?.close();
      setProblem(undefined);
      setQuantities({});
      void inventory.refetch();
    },
  });
  function purchase() {
    if (pending.current || !count || session.isPending) return;
    if (!session.data) {
      router.push(`/login?next=${encodeURIComponent(window.location.pathname + window.location.search)}`);
      return;
    }
    pending.current = true;
    setProblem(undefined);
    buy.mutate(crypto.randomUUID());
  }
  const venue = selected?.venue ?? event.venue;

  return (
    <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(300px,29%)]">
      <div className="min-w-0 space-y-6">
      {children}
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
                    disabled={buy.isPending}
                    onClick={() => {
                      setSelectedId(showtime.id);
                      setQuantities({});
                      setProblem(undefined);
                    }}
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
                <th scope="col" className="p-3">Số lượng</th>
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
                    <td className="p-3"><QuantityStepper
                      name={ticket.name}
                      value={items.find((item) => item.ticketTypeId === ticket.ticketTypeId)?.qty ?? 0}
                      max={Math.min(ticket.remaining, ticket.maxPerOrder,
                        maxPerOrder - count + (items.find((item) => item.ticketTypeId === ticket.ticketTypeId)?.qty ?? 0))}
                      disabled={ticket.saleStatus !== "on_sale" || soldOut || buy.isPending}
                      onChange={(qty) => setQuantities((previous) => ({ ...previous, [ticket.ticketTypeId]: qty }))}
                    /></td>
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
      </div>
      <Card className="space-y-4 p-5 lg:sticky lg:top-6">
        <h2 className="text-lg font-bold">Đơn của bạn</h2>
        {items.map((item) => <div key={item.ticketTypeId} className="flex justify-between gap-2 text-ui">
          <span>{item.qty} × {item.name}</span><span>{ticketPrice(item.qty * item.price)}</span>
        </div>)}
        <p className="flex justify-between gap-2 border-t border-border pt-3 font-semibold">
          <span>Tạm tính</span><span>{ticketPrice(subtotal)}</span>
        </p>
        {problem && !problem.holdId && <p role="alert" className="text-danger">{problem.message}</p>}
        <Button className="w-full" disabled={!count || session.isPending || buy.isPending || buy.isSuccess} onClick={purchase}>Mua vé</Button>
        <p className="text-caption text-muted">Vé được giữ 10 phút sau khi chọn.</p>
      </Card>
      <dialog ref={dialog} aria-labelledby="active-hold-title" className="max-w-sm rounded-control bg-surface p-5 text-ink backdrop:bg-ink/50">
        <h2 id="active-hold-title" className="text-lg font-bold">Bạn đang giữ vé cho suất này</h2>
        <div className="mt-4 flex flex-wrap gap-2">
          <Button disabled={release.isPending} onClick={() => router.push(`/checkout/${problem?.holdId}`)}>Tiếp tục đơn đang giữ</Button>
          <Button variant="secondary" disabled={release.isPending} onClick={() => problem?.holdId && release.mutate(problem.holdId)}>Huỷ đơn đang giữ</Button>
        </div>
        {release.isError && <p role="alert" className="mt-3 text-danger">{release.error.message}</p>}
      </dialog>
    </div>
  );
}
