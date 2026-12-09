"use client";

import { useQuery } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Icon } from "@ticketbox/ui/icon";
import { Card } from "@ticketbox/ui/card";
import { Tabs } from "@ticketbox/ui/tabs";
import { useRouter, useSearchParams } from "next/navigation";
import { QRCodeSVG } from "qrcode.react";
import { Suspense, useEffect, useState } from "react";
import { eventTime } from "../../../../features/catalog/model";
import { useShowtimeEvent } from "../../../../features/checkout/queries";
import { api } from "../../../../lib/api";
import { useSession } from "../../../../lib/auth";
import { ApiProblem } from "../../../../lib/problem";

const tabs = [
  { value: "upcoming", label: "Sắp diễn ra" },
  { value: "past", label: "Đã qua" },
] as const;

type Tab = (typeof tabs)[number]["value"];

async function fetchTickets(tab: Tab, accessToken: string, signal: AbortSignal) {
  const { data, error } = await api.GET("/api/v1/me/tickets", {
    params: { query: { tab } },
    headers: { Authorization: `Bearer ${accessToken}` },
    signal,
  });
  if (!data) throw new ApiProblem(error);
  return data;
}

type Ticket = Awaited<ReturnType<typeof fetchTickets>>[number];

const statuses = {
  valid: { label: "Hợp lệ", variant: "success" },
  used: { label: "Đã dùng", variant: "status" },
  transferred: { label: "Đã chuyển", variant: "status" },
  void: { label: "Đã hủy", variant: "error" },
} as const;

function TicketCard({ ticket }: { ticket: Ticket }) {
  const status = statuses[ticket.status];
  const event = useShowtimeEvent(ticket.showtimeId);
  const details = [
    ["Suất diễn", eventTime(ticket.startsAt)],
    ["Hạng vé", ticket.ticketTypeName],
    ["Địa điểm", ticket.venueName],
    ["Mã vé", ticket.code],
  ];
  return (
    <Card className="grid overflow-hidden rounded-xl shadow-subtle md:grid-cols-[2fr_1fr]">
      <div className="min-w-0 p-gutter-lg sm:p-gutter-xl">
        <div className="flex items-center justify-between gap-gutter-sm">
          <Badge variant={status.variant}>{status.label}</Badge>
          {event.data && <span className="text-label-sm text-muted">{event.data.category}</span>}
        </div>
        <h2 className="mt-gutter-lg text-headline-sm font-semibold text-ink">{ticket.eventName}</h2>
        <dl className="my-gutter-lg grid grid-cols-2 gap-gutter-lg">
          {details.map(([label, content]) => (
            <div key={label} className="min-w-0">
              <dt className="text-label-sm text-muted">{label}</dt>
              <dd className={`break-words font-semibold ${label === "Mã vé" ? "font-mono text-mono-md tabular-nums" : "text-body-md"}`}>{content}</dd>
            </div>
          ))}
        </dl>
        <div className="flex flex-wrap gap-gutter-sm">
          <Button variant="secondary" className="gap-gutter-xs px-gutter-md text-body-sm sm:px-gutter-lg" disabled><Icon name="download" className="!text-base" />Tải vé (PDF) · V2</Button>
          <Button variant="secondary" className="gap-gutter-xs px-gutter-md text-body-sm sm:px-gutter-lg" disabled><Icon name="redeem" className="!text-base" />Tặng vé · V3</Button>
        </div>
      </div>
      <div className="flex flex-col items-center justify-center gap-gutter-md border-t border-dashed border-outline-variant bg-surface-container-low p-gutter-xl text-center md:border-l md:border-t-0">
        <div className="rounded-lg border border-border bg-background p-gutter-xs text-ink">
          <QRCodeSVG value={ticket.qrPayload} size={160} marginSize={4} bgColor="transparent" fgColor="currentColor" title="Mã QR vé" />
        </div>
        <p className="text-label-sm text-muted">QR ký số Ed25519 · Đưa staff quét tại cổng</p>
      </div>
    </Card>
  );
}

function TicketList({ accessToken, userId, paid, orderId }: {
  accessToken: string;
  userId: string;
  paid: boolean;
  orderId: string | null;
}) {
  const [tab, setTab] = useState<Tab>("upcoming");
  const [deadline] = useState(() => Date.now() + 30_000);
  const [expired, setExpired] = useState(false);
  const [received, setReceived] = useState(false);

  useEffect(() => {
    if (!paid) return;
    const timeout = window.setTimeout(() => setExpired(true), Math.max(0, deadline - Date.now()));
    return () => window.clearTimeout(timeout);
  }, [deadline, paid]);

  const waiting = paid && !expired && !received;
  const tickets = useQuery({
    queryKey: ["my-tickets", userId, tab, paid, orderId],
    queryFn: async ({ signal }) => {
      if (!waiting) return fetchTickets(tab, accessToken, signal);
      const [upcoming, past] = await Promise.all([
        fetchTickets("upcoming", accessToken, signal),
        fetchTickets("past", accessToken, signal),
      ]);
      if ([...upcoming, ...past].some((ticket) => !orderId || ticket.orderId === orderId) && !signal.aborted) {
        setReceived(true);
      }
      return tab === "upcoming" ? upcoming : past;
    },
    retry: false,
    refetchInterval: waiting ? () => Date.now() < deadline ? 2_000 : false : false,
    refetchIntervalInBackground: true,
  });

  return (
    <section className="mx-auto max-w-tickets lg:px-7">
      {paid && (
        <div role="status" className="mb-gutter-xl flex items-start gap-gutter-md rounded-lg bg-success-container p-gutter-lg text-body-md font-semibold text-success-ink">
          <Icon name="check_circle" className="!text-xl" />
          <span>Thanh toán thành công. {waiting ? "Đang phát hành vé…" : received ? "Bạn có thể xem vé ở bên dưới." : "Vui lòng tải lại trang để kiểm tra vé."}</span>
        </div>
      )}
      <div className="flex flex-wrap items-center justify-between gap-gutter-xl">
        <h1 className="text-headline-lg-mobile font-bold md:text-headline-lg text-ink">Vé của tôi</h1>
        <Tabs variant="pill" label="Vé của tôi" options={tabs} value={tab} onChange={setTab}>
          {tickets.isPending && !waiting && <p role="status">Đang tải vé…</p>}
          {tickets.isError && !waiting && <p role="alert" className="text-danger">Không thể tải vé. <button type="button" className="underline" onClick={() => tickets.refetch()}>Thử lại</button></p>}
          {tickets.data?.length === 0 && !waiting && <p className="text-muted">Bạn chưa có vé trong mục này.</p>}
          <div className="grid gap-gutter-xl">
            {tickets.data?.map((ticket) => <TicketCard key={ticket.id} ticket={ticket} />)}
          </div>
        </Tabs>
      </div>
    </section>
  );
}

function MyTickets() {
  const session = useSession();
  const router = useRouter();
  const search = useSearchParams();
  const paid = search.get("paid") === "1";
  const orderId = search.get("orderId");

  useEffect(() => {
    if (session.data === null) {
      const parameters = search.toString();
      router.replace(`/login?next=${encodeURIComponent(parameters ? `/me/tickets?${parameters}` : "/me/tickets")}`);
    }
  }, [router, search, session.data]);

  if (session.isError) return <p role="alert">Không thể kiểm tra phiên đăng nhập. <button type="button" className="underline" onClick={() => session.refetch()}>Thử lại</button></p>;
  if (!session.data) return <p role="status">Đang kiểm tra phiên đăng nhập…</p>;
  return <TicketList key={`${session.data.user.id}:${paid}:${orderId}`} userId={session.data.user.id}
    accessToken={session.data.accessToken} paid={paid} orderId={orderId} />;
}

export default function MyTicketsPage() {
  return <Suspense fallback={<p role="status">Đang tải vé…</p>}><MyTickets /></Suspense>;
}
