"use client";

import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Field } from "@ticketbox/ui/field";
import { ProgressBar } from "@ticketbox/ui/progress-bar";
import { Stat } from "@ticketbox/ui/stat";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { shortId } from "../../lib/short-id";
import type { OrganizerApi } from "./api";
import { useOrganizer } from "./shell";

type Stats = Awaited<ReturnType<OrganizerApi["stats"]>>;

const number = new Intl.NumberFormat("vi-VN");
const money = (value: number) => `${number.format(value)} đ`;
const day = new Intl.DateTimeFormat("vi-VN", {
  weekday: "long", day: "2-digit", month: "2-digit", timeZone: "Asia/Ho_Chi_Minh",
});
const hour = new Intl.DateTimeFormat("vi-VN", {
  hour: "2-digit", minute: "2-digit", timeZone: "Asia/Ho_Chi_Minh",
});
const date = (value: string) => {
  const parsed = new Date(value);
  return `${day.format(parsed)} · ${hour.format(parsed)}`;
};

const saleStatus = {
  draft: "Nháp", review: "Chờ duyệt", upcoming: "Đã duyệt · Sắp mở bán",
  on_sale: "Đã duyệt · Đang mở bán", ended: "Đã duyệt · Đã đóng bán", cancelled: "Đã huỷ",
};
const orderStatus = {
  pending: "Đang chờ thanh toán", paid: "Đã thanh toán", expired: "Hết hạn",
  cancelled: "Đã huỷ", refund_required: "Cần hoàn tiền", refunded: "Đã hoàn tiền",
};
const statusColor = {
  pending: "text-warning", paid: "text-success", expired: "text-muted",
  cancelled: "text-muted", refund_required: "text-danger", refunded: "text-muted",
};

export function StatsKpis({ kpis }: { kpis: Stats["kpis"] }) {
  return <div className="grid grid-cols-2 gap-gutter-lg xl:grid-cols-4">
    <Stat label="Doanh thu" value={money(kpis.revenue)} note={<>
      Đơn đã thanh toán
      {kpis.refundRequiredCount > 0 && <span className="block text-warning">
        {number.format(kpis.refundRequiredCount)} đơn cần hoàn tiền
      </span>}
    </>} />
    <Stat label="Vé đã bán" value={number.format(kpis.ticketsSold)}
      note={`Trên tổng ${number.format(kpis.ticketsSold + kpis.ticketsHeld + kpis.ticketsRemaining)} vé`} />
    <Stat label="Đang giữ chỗ" value={number.format(kpis.ticketsHeld)} note="Giữ chỗ chưa thanh toán" />
    <Stat label="Còn lại" value={number.format(kpis.ticketsRemaining)} note="Có thể bán" />
  </div>;
}

const tableStyle = "w-full min-w-max text-left text-body-md tabular-nums [&_td]:p-3 [&_th]:p-3 [&_tr]:border-b [&_tr]:border-border [&_tbody_tr:last-child]:border-b-0";
const headingStyle = "text-label-sm uppercase text-muted";

export function TierTable({ tiers, locked }: { tiers: Stats["tiers"]; locked: boolean }) {
  return <Card id="ticket-tiers" className="space-y-gutter-lg rounded-xl p-gutter-lg md:p-gutter-xl">
    <div className="flex flex-wrap items-center justify-between gap-2">
      <h2 className="text-headline-sm font-semibold">Bán vé theo hạng</h2>
      {locked && <Badge variant="warning">Đã tới giờ mở bán · Không giảm số lượng dưới số đã bán + đang giữ, không đổi giá</Badge>}
    </div>
    {tiers.length === 0 ? <p className="text-muted">Chưa có hạng vé.</p> :
      <div className="overflow-x-auto" tabIndex={0} role="region" aria-label="Bán vé theo hạng">
        <table className={tableStyle}>
          <thead className={headingStyle}><tr>
            {["Hạng", "Giá", "Tổng", "Đã bán", "Đang giữ", "Còn lại", "Tiến độ"].map(label =>
              <th key={label} scope="col">{label}</th>)}
          </tr></thead>
          <tbody>{tiers.map(tier => <tr key={tier.ticketTypeId}>
            <th scope="row">{tier.name}</th><td>{money(tier.price)}</td>
            <td>{number.format(tier.total)}</td><td>{number.format(tier.sold)}</td>
            <td>{number.format(tier.held)}</td><td>{number.format(tier.remaining)}</td>
            <td className="min-w-32"><ProgressBar label={`Tiến độ ${tier.name}`} value={tier.progressPct} /></td>
          </tr>)}</tbody>
        </table>
      </div>}
  </Card>;
}

export function BuyersTable({ buyers }: { buyers: Stats["recentBuyers"] }) {
  return buyers.length === 0 ? <p className="text-muted">Chưa có đơn.</p> :
    <div className="overflow-x-auto" tabIndex={0} role="region" aria-label="Người mua gần đây">
      <table className={tableStyle}>
        <thead className={headingStyle}><tr>
          {["Mã đơn", "Người mua", "Vé", "Tổng", "Trạng thái"].map(label =>
            <th key={label} scope="col">{label}</th>)}
        </tr></thead>
        <tbody>{buyers.map(order => <tr key={order.orderId}>
          <td title={order.orderId} className="whitespace-nowrap font-mono text-mono-sm">
            {shortId("ORD", order.orderId)}
          </td>
          <td>{order.buyerNameMasked} · {order.buyerEmailMasked}</td>
          <td>{order.itemsSummary}</td><td>{money(order.total)}</td>
          <td className={statusColor[order.status]}>{orderStatus[order.status]}</td>
        </tr>)}</tbody>
      </table>
    </div>;
}

export function ShowtimeDashboard({ id }: { id?: string }) {
  const organizer = useOrganizer();
  const router = useRouter();
  const options = useQuery({
    queryKey: [...organizer.key, "dashboard-showtimes"],
    queryFn: async () => {
      const events = await organizer.api.events();
      return Promise.all(events.map(async event => ({
        ...event, showtimes: await organizer.api.showtimes(event.id),
      })));
    },
  });
  const stats = useInfiniteQuery({
    queryKey: [...organizer.key, "showtime-stats", id],
    enabled: !!id,
    initialPageParam: undefined as string | undefined,
    queryFn: ({ pageParam }) => organizer.api.stats(id!, pageParam),
    getNextPageParam: page => page.nextCursor,
    refetchInterval: 30_000,
  });
  const pages = stats.data?.pages ?? [];
  const overview = pages[0];
  const groups = options.data?.filter(event => event.showtimes.length > 0) ?? [];
  const hasSelection = groups.some(event => event.showtimes.some(showtime => showtime.id === id));
  return <div className="mx-auto max-w-page space-y-gutter-xl">
    <header className="flex flex-wrap items-end justify-between gap-4">
      <div className="min-w-0">
        <h1 className="break-words text-headline-lg-mobile font-bold md:text-headline-lg">{overview?.showtime.eventTitle ?? "Dashboard suất diễn"}</h1>
        {overview && <p className="text-body-md text-muted">Trạng thái:{" "}
          <strong className={overview.showtime.saleStatus === "on_sale" ? "text-success" : "text-ink"}>
            {saleStatus[overview.showtime.saleStatus]}
          </strong>
        </p>}
      </div>
      <div className="flex min-w-0 max-w-full flex-wrap items-end gap-gutter-md">
        <div className="min-w-0 max-w-full">
          <Field as="select" label="Suất diễn" hideLabel className="max-w-full border-border text-body-sm"
            value={id ?? ""} disabled={options.isPending || options.isError || !groups.length}
            onChange={event => router.push(`/org/showtimes/${event.target.value}/stats${window.location.hash}`)}>
            <option value="" disabled>Chọn suất diễn</option>
            {id && !hasSelection && <option value={id}>{overview ? date(overview.showtime.startsAt) : "Suất đã chọn"}</option>}
            {groups.map(event => <optgroup key={event.id} label={event.title}>
              {event.showtimes.map(showtime => <option key={showtime.id} value={showtime.id}>{date(showtime.startsAt)}</option>)}
            </optgroup>)}
          </Field>
        </div>
        {id && <Button variant="secondary" disabled={stats.isFetching} onClick={() => void stats.refetch()}>Làm mới</Button>}
        <Button asChild><Link href="/org/events/new">+ Tạo sự kiện</Link></Button>
      </div>
    </header>
    {options.isPending && !id && <p role="status">Đang tải suất diễn…</p>}
    {options.isError && <p role="alert">{options.error.message} <Button onClick={() => void options.refetch()}>Tải lại suất diễn</Button></p>}
    {options.isSuccess && !groups.length && !id && <p>Chưa có suất diễn.</p>}
    {id && stats.isPending && <p role="status">Đang tải số liệu…</p>}
    {stats.isError && <p role="alert">{stats.error.message}</p>}
    {overview && <>
      <StatsKpis kpis={overview.kpis} />
      <TierTable tiers={overview.tiers} locked={overview.showtime.ticketTypesLocked} />
      <Card id="recent-buyers" className="space-y-gutter-lg rounded-xl p-gutter-lg md:p-gutter-xl">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-headline-sm font-semibold">Người mua gần đây</h2>
          <Button variant="secondary" disabled>Xuất CSV · V3</Button>
        </div>
        <BuyersTable buyers={pages.flatMap(page => page.recentBuyers)} />
        {stats.hasNextPage && <Button variant="secondary" disabled={stats.isFetching}
          onClick={() => void stats.fetchNextPage()}>{stats.isFetchingNextPage ? "Đang tải…" : "Xem thêm"}</Button>}
      </Card>
    </>}
  </div>;
}
