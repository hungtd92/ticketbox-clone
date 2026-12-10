"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { QuantityStepper } from "@ticketbox/ui/quantity-stepper";
import { useSession } from "../../lib/auth";
import { queueEntry } from "../queue/storage";
import { ApiProblem } from "../../lib/problem";
import { api } from "../../lib/api";
import { Card } from "@ticketbox/ui/card";
import { Icon } from "@ticketbox/ui/icon";
import type { components } from "@ticketbox/api-client";
import { eventTime, showtimeDate, showtimeClock, ticketPrice, type EventDetailData } from "./model";

export function ShowtimePicker({ event }: { event: EventDetailData }) {
  const router = useRouter();
  const session = useSession();
  const showtimeFromQueue = useSearchParams().get("showtime");
  const [quantities, setQuantities] = useState<Record<string, number>>({});
  const [problem, setProblem] = useState<ApiProblem>();
  const pending = useRef(false);
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    if (problem?.holdId && !dialog.current?.open) dialog.current?.showModal();
  }, [problem]);
  const [selectedId, setSelectedId] = useState<string>();
  const selected = event.showtimes.find((showtime) => showtime.id === (selectedId ?? showtimeFromQueue))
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
    mutationFn: async ({ key, queueToken }: { key: string; queueToken?: string }) => {
      const { data, error } = await api.POST("/api/v1/holds", {
        headers: { Authorization: `Bearer ${session.data!.accessToken}` },
        params: { header: { "Idempotency-Key": key, "X-Queue-Token": queueToken } },
        body: { showtimeId: selected!.id, items: items.map(({ ticketTypeId, qty }) => ({ ticketTypeId, qty })) },
      });
      if (!data) throw new ApiProblem(error);
      return data;
    },
    onSuccess: (hold) => router.push(`/checkout/${hold.holdId}`),
    onError: (error) => {
      pending.current = false;
      if (error instanceof ApiProblem && error.code === "queue_token_invalid" && selected && session.data) {
        const entry = queueEntry(session.data.user.id, selected.id);
        entry.setAdmission();
        entry.setId();
        enterQueue();
        return;
      }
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
  function enterQueue() {
    const entry = queueEntry(session.data!.user.id, selected!.id);
    entry.setSelection({
      key: crypto.randomUUID(),
      items: items.map(({ ticketTypeId, qty }) => ({ ticketTypeId, qty })),
    });
    router.push(`/queue/${selected!.id}`);
  }

  function purchase() {
    if (pending.current || !selected || (!count && !selected.queueEnabled) || session.isPending) return;
    if (!session.data) {
      router.push(`/login?next=${encodeURIComponent(window.location.pathname + window.location.search)}`);
      return;
    }
    const queueToken = selected.queueEnabled ? queueEntry(session.data.user.id, selected.id).token() : undefined;
    if (selected.queueEnabled && !queueToken) {
      enterQueue();
      return;
    }
    if (!count) return;
    pending.current = true;
    setProblem(undefined);
    buy.mutate({ key: crypto.randomUUID(), queueToken });
  }
  const venue = selected?.venue ?? event.venue;

  return (
    <div className="grid items-start gap-gutter-xl lg:grid-cols-[minmax(0,1fr)_minmax(300px,31%)] lg:gap-section">
      <div className="min-w-0 space-y-gutter-xl">
        <section className="space-y-gutter-lg">
          <h2 className="text-title-lg font-semibold">Chọn suất diễn</h2>
          {selected ? <>
            <div role="group" aria-label="Suất diễn" className="grid gap-gutter-md sm:grid-cols-2">
              {event.showtimes.map((showtime) => {
                const active = selected.id === showtime.id;
                return <button type="button" key={showtime.id} aria-pressed={active}
                  className={`min-h-target rounded-md border-2 p-gutter-lg text-left text-body-md font-semibold ${active ? "border-primary bg-primary-soft" : "border-border"}`}
                  disabled={buy.isPending}
                  onClick={() => {
                    setSelectedId(showtime.id);
                    setQuantities({});
                    setProblem(undefined);
                  }}>
                  {showtimeDate(showtime.startsAt)}
                  <span className="block text-body-sm font-normal text-muted">{showtimeClock(showtime.startsAt)} – {showtimeClock(showtime.endsAt)}</span>
                </button>;
              })}
            </div>
            <p aria-live="polite" className="flex items-start gap-gutter-md rounded-md bg-warning-container p-gutter-lg text-body-md text-warning-ink">
              <Icon name="schedule" className="!text-xl" />
              <span>Suất này {selected.saleStatus === "sale_ended" ? "đã đóng bán. Đã mở bán lúc " : "mở bán lúc "}
                <strong>{eventTime(selected.saleStartsAt)}</strong>{selected.queueEnabled ? " và có phòng chờ." : "."}
                {tickets.length > 0 && <> Tối đa <strong>{maxPerOrder} vé</strong> mỗi đơn.</>}
              </span>
            </p>
          </> : <p className="text-muted">Chưa có suất diễn.</p>}
        </section>
        <section className="space-y-gutter-lg">
          <h2 className="text-title-lg font-semibold">Hạng vé</h2>
          {selected && inventory.isPending ? <p role="status">Đang tải hạng vé…</p>
            : inventory.isError ? <p role="alert" className="text-danger">{inventory.error.message} <button type="button" className="underline" onClick={() => inventory.refetch()}>Thử lại</button></p>
            : tickets.length === 0 ? <p className="text-muted">Chưa có hạng vé.</p>
            : <div className="overflow-x-auto rounded-lg border border-outline-variant">
              <table role="table" className="w-full text-left text-body-md max-sm:block">
                <thead role="rowgroup" className="sr-only"><tr role="row">
                  <th scope="col">Tên hạng</th><th scope="col">Giá</th><th scope="col">Số lượng</th>
                </tr></thead>
                <tbody role="rowgroup" className="divide-y divide-border max-sm:block">
                  {tickets.map((ticket) => {
                    const value = items.find((item) => item.ticketTypeId === ticket.ticketTypeId)?.qty ?? 0;
                    return <TicketTierRow key={ticket.ticketTypeId} ticket={ticket} value={value}
                      max={Math.min(ticket.remaining, ticket.maxPerOrder, maxPerOrder - count + value)}
                      disabled={buy.isPending}
                      onChange={(qty) => setQuantities((previous) => ({ ...previous, [ticket.ticketTypeId]: qty }))} />;
                  })}
                </tbody>
              </table>
            </div>}
        </section>
        <div className="space-y-gutter-xl border-t border-border pt-gutter-xl">
          <section className="space-y-gutter-sm">
            <h2 className="text-title-lg font-semibold">Giới thiệu</h2>
            <p className="whitespace-pre-wrap text-body-md text-muted">{event.description}</p>
          </section>
          <section className="space-y-gutter-sm">
            <h2 className="text-title-lg font-semibold">Địa điểm</h2>
            {venue ? (
              <Card className="space-y-gutter-xs bg-surface-container-low p-gutter-xl text-body-md">
                <p className="font-semibold">{venue.name}</p>
                <p className="text-muted">{venue.address}, {venue.city}</p>
              </Card>
            ) : <p className="text-muted">Chưa có thông tin địa điểm.</p>}
          </section>
          <section className="space-y-gutter-sm">
            <h2 className="text-title-lg font-semibold">Chính sách vé</h2>
            <p className="text-body-md text-muted">Vé điện tử kèm mã QR được gửi qua email và hiển thị trong mục Vé của tôi.</p>
          </section>
        </div>
      </div>
      <BookingSummary items={items} count={count} limit={tickets.length ? maxPerOrder : 0} total={subtotal}
        allowEmpty={selected?.queueEnabled && selected.id !== showtimeFromQueue}
        disabled={session.isPending || buy.isPending || buy.isSuccess} onBuy={purchase}>
        {problem && !problem.holdId && <p role="alert" className="text-danger">{problem.message}</p>}
      </BookingSummary>
      <dialog ref={dialog} aria-labelledby="active-hold-title" className="max-w-sm rounded-md bg-surface p-5 text-ink backdrop:bg-ink/50">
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

type Tier = components["schemas"]["TicketTypeAvailability"];

export function TicketTierRow({ ticket, value, max, disabled, onChange }: {
  ticket: Tier;
  value: number;
  max: number;
  disabled: boolean;
  onChange: (value: number) => void;
}) {
  const soldOut = ticket.remaining === 0;
  const almostGone = ticket.remaining <= Math.max(5, (ticket.totalQty ?? 0) / 10);
  return <tr role="row" className={`max-sm:grid max-sm:grid-cols-[minmax(0,1fr)_auto] max-sm:items-center max-sm:gap-y-gutter-sm max-sm:p-gutter-md ${soldOut ? "bg-surface-container-low text-muted" : ""}`}>
    <th role="rowheader" scope="row" className="max-sm:col-span-2 sm:p-gutter-lg">
      <div className="flex flex-wrap items-center gap-x-gutter-sm gap-y-gutter-xs">
        <span>{ticket.name}</span>
        <Badge variant={soldOut ? "error" : almostGone ? "warning" : "success"}>
          {soldOut ? "Hết vé" : almostGone ? "Sắp hết" : "Còn vé"}
        </Badge>
      </div>
      {ticket.description && <p className="mt-gutter-xs text-body-sm font-normal text-muted">{ticket.description}</p>}
    </th>
    <td role="cell" className="whitespace-nowrap font-semibold tabular-nums sm:px-gutter-sm sm:text-right">{ticketPrice(ticket.price)}</td>
    <td role="cell" className="sm:w-0 sm:px-gutter-lg">
      <QuantityStepper name={ticket.name} value={value} max={max}
        disabled={ticket.saleStatus !== "on_sale" || soldOut || disabled} onChange={onChange} />
    </td>
  </tr>;
}

export function BookingSummary({ items, count, limit, total, disabled, onBuy, children, allowEmpty }: {
  items: ReadonlyArray<{ ticketTypeId: string; name: string; qty: number; price: number }>;
  count: number;
  limit: number;
  total: number;
  disabled: boolean;
  onBuy: () => void;
  allowEmpty?: boolean;
  children?: ReactNode;
}) {
  return <Card variant="elevated" className="space-y-gutter-lg p-gutter-xl lg:sticky lg:top-gutter-xl">
    <div className="flex items-center justify-between gap-gutter-sm border-b border-border pb-gutter-lg">
      <h2 className="text-title-lg font-semibold">Đơn của bạn</h2>
      <p aria-live="polite" className="text-body-sm tabular-nums text-muted">{count} / {limit} vé</p>
    </div>
    <div className="space-y-gutter-sm text-body-md tabular-nums">
      {items.map((item) => <p key={item.ticketTypeId} className="flex justify-between gap-gutter-sm">
        <span>{item.qty} × {item.name}</span><span>{ticketPrice(item.qty * item.price)}</span>
      </p>)}
      <p className="flex justify-between gap-gutter-sm text-muted"><span>Phí dịch vụ</span><span>{ticketPrice(0)}</span></p>
    </div>
    <p className="flex justify-between gap-gutter-sm border-t border-border pt-gutter-lg text-title-lg font-semibold tabular-nums">
      <span>Tổng cộng</span><span>{ticketPrice(total)}</span>
    </p>
    {children}
    <Button className="w-full" disabled={(!count && !allowEmpty) || disabled} onClick={onBuy}>Mua vé</Button>
    <p className="text-center text-body-sm text-muted">Vé được giữ 10 phút sau khi chọn.</p>
  </Card>;
}
