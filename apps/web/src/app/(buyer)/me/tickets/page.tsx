"use client";

import { useQuery } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Tabs } from "@ticketbox/ui/tabs";
import { useRouter, useSearchParams } from "next/navigation";
import { QRCodeSVG } from "qrcode.react";
import { Suspense, useEffect, useState } from "react";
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

const showtime = new Intl.DateTimeFormat("vi-VN", {
  weekday: "long", day: "numeric", month: "numeric",
  hour: "2-digit", minute: "2-digit", timeZone: "Asia/Ho_Chi_Minh",
});
const statuses = {
  valid: { label: "Hợp lệ", variant: "success" },
  used: { label: "Đã dùng", variant: "status" },
  transferred: { label: "Đã chuyển", variant: "status" },
  void: { label: "Đã hủy", variant: "error" },
} as const;

function TicketCard({ ticket }: { ticket: Ticket }) {
  const status = statuses[ticket.status];
  const details = [
    ["Suất diễn", showtime.format(new Date(ticket.startsAt))],
    ["Hạng vé", ticket.ticketTypeName],
    ["Địa điểm", ticket.venueName],
    ["Mã vé", ticket.code],
  ];
  return (
    <Card className="grid overflow-hidden md:grid-cols-[5fr_2fr]">
      <div className="p-6">
        <Badge variant={status.variant}>{status.label}</Badge>
        <h2 className="mt-2 text-xl font-bold text-ink">{ticket.eventName}</h2>
        <dl className="my-4 grid grid-cols-2 gap-3">
          {details.map(([label, content]) => (
            <div key={label}>
              <dt className="text-label-sm text-muted">{label}</dt>
              <dd className="break-words text-body-md font-semibold">{content}</dd>
            </div>
          ))}
        </dl>
        <div className="flex flex-wrap gap-2">
          <Button variant="secondary" disabled>Tải vé (PDF) · V2</Button>
          <Button variant="secondary" disabled>Tặng vé · V3</Button>
        </div>
      </div>
      <div className="flex flex-col items-center justify-center gap-2 border-t border-dashed border-border bg-disabled-surface p-6 text-center md:border-l md:border-t-0">
        <div className="size-ticket-qr rounded-md bg-surface text-ink">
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
    <section className="mx-auto max-w-tickets">
      {paid && (
        <div role="status" className="mb-5 rounded-md bg-success-soft px-5 py-3 text-success-ink">
          Thanh toán thành công. {waiting ? "Đang phát hành vé…" : received ? "Bạn có thể xem vé ở bên dưới." : "Vui lòng tải lại trang để kiểm tra vé."}
        </div>
      )}
      <div className="flex flex-wrap items-center justify-between gap-5">
        <h1 className="text-3xl font-bold text-ink">Vé của tôi</h1>
        <Tabs label="Vé của tôi" options={tabs} value={tab} onChange={setTab}>
          {tickets.isPending && !waiting && <p role="status">Đang tải vé…</p>}
          {tickets.isError && !waiting && <p role="alert" className="text-danger">Không thể tải vé. <button type="button" className="underline" onClick={() => tickets.refetch()}>Thử lại</button></p>}
          {tickets.data?.length === 0 && !waiting && <p className="text-muted">Bạn chưa có vé trong mục này.</p>}
          <div className="grid gap-5">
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
