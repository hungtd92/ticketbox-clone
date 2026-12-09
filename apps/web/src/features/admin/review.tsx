"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { ImagePlaceholder } from "@ticketbox/ui/image-placeholder";
import { Field } from "@ticketbox/ui/field";
import { useState } from "react";
import { ApiProblem } from "../../lib/problem";
import type { AdminApi, ReviewTarget } from "./api";
import { useAdmin, useQueues } from "./shell";

type QueueItem = { id: string; name: string; subtitle?: string; submittedAt: string };
const dateTime = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short", timeStyle: "short", timeZone: "Asia/Ho_Chi_Minh",
});

const relativeTime = new Intl.RelativeTimeFormat("vi", { numeric: "always" });

function submittedAgo(submittedAt: string) {
  const minutes = Math.max(0, Math.floor((Date.now() - Date.parse(submittedAt)) / 60_000));
  if (minutes < 1) return "vừa gửi";
  if (minutes < 60) return `gửi ${relativeTime.format(-minutes, "minute")}`;
  if (minutes < 1440) return `gửi ${relativeTime.format(-Math.floor(minutes / 60), "hour")}`;
  return `gửi ${relativeTime.format(-Math.floor(minutes / 1440), "day")}`;
}

export function ReviewPage({ target }: { target: ReviewTarget }) {
  const [selection, setSelection] = useState<string>();
  const { events, organizers } = useQueues();
  const isEvent = target === "events";
  const query = isEvent ? events : organizers;
  const items: QueueItem[] = isEvent
    ? (events.data ?? []).map(({ id, title, organizerName, submittedAt }) => ({ id, name: title, subtitle: organizerName, submittedAt }))
    : organizers.data ?? [];
  const selected = items.find((item) => item.id === selection) ?? items[0];
  return (
    <div className="grid gap-gutter-xl">
      <h1 className="text-headline-lg-mobile font-bold md:text-headline-lg">{isEvent ? "Sự kiện chờ duyệt" : "Ban tổ chức chờ duyệt"}</h1>
      {query.isPending && <p role="status">Đang tải danh sách…</p>}
      {query.isError && <p role="alert">{query.error.message}</p>}
      {query.isSuccess && !selected && <Card className="rounded-xl p-gutter-xl text-muted">Không có mục nào chờ duyệt</Card>}
      {selected && <div className="grid items-start gap-gutter-xl lg:grid-cols-[minmax(0,7fr)_minmax(0,10fr)]">
        <Card className="overflow-hidden rounded-xl">
          <ul className="divide-y divide-border">
            {items.map((item) => (
              <li key={item.id}>
                <button type="button" onClick={() => setSelection(item.id)} aria-pressed={item.id === selected.id}
                  className={`grid min-h-target w-full gap-1 px-4 py-3 text-left focus-visible:outline-primary ${item.id === selected.id ? "bg-primary-soft text-primary" : "hover:bg-surface-container-low"}`}>
                  <span className="break-words text-title-md font-semibold">{item.name}</span>
                  <span className="break-words text-body-sm text-muted">{item.subtitle ?? "BTC"} · <time dateTime={item.submittedAt}>{submittedAgo(item.submittedAt)}</time></span>
                </button>
              </li>
            ))}
          </ul>
        </Card>
        <ReviewPanel key={selected.id} item={selected} target={target} />
      </div>}
    </div>
  );
}

function EventSummary({ detail }: { detail: Awaited<ReturnType<AdminApi["event"]>> }) {
  const { event, organizerName, organizerStatus, showtimes } = detail;
  return <>
    {event.coverUrl ? (
      // The storage endpoint is configured by the backend.
      // eslint-disable-next-line @next/next/no-img-element
      <img src={event.coverUrl} alt={`Ảnh bìa ${event.title}`} className="h-48 w-full rounded-lg object-cover" />
    ) : <ImagePlaceholder className="aspect-auto h-48 w-full rounded-lg" />}
    <h2 className="break-words text-headline-md font-bold">{event.title}</h2>
    <dl className="grid grid-cols-[minmax(0,1fr)_minmax(0,2fr)] gap-gutter-sm border-y border-border py-gutter-sm text-body-md [&>dd]:break-words">
      <dt className="text-muted">Ban tổ chức</dt><dd>{organizerName}{organizerStatus === "approved" && " · Đã duyệt"}</dd>
      <dt className="text-muted">Suất diễn</dt>
      <dd>{showtimes.length ? <ul>{showtimes.map((show) => <li key={show.id}>{dateTime.format(new Date(show.startsAt))} · {show.venue.name}</li>)}</ul> : "Chưa có suất diễn"}</dd>
      <dt className="text-muted">Hạng vé</dt><dd>{detail.ticketTypeCount ?? 0} hạng · tổng {detail.ticketTotalQty ?? 0} vé</dd>
      <dt className="text-muted">Phòng chờ</dt><dd>{showtimes.some((show) => show.queueEnabled) ? "Bật" : "Tắt"}</dd>
    </dl>
    {event.description && <p className="whitespace-pre-wrap break-words text-body-md">{event.description}</p>}
  </>;
}

function ReviewPanel({ item, target }: { item: QueueItem; target: ReviewTarget }) {
  const { api, key } = useAdmin();
  const cache = useQueryClient();
  const [note, setNote] = useState("");
  const [noteError, setNoteError] = useState<string>();
  const isEvent = target === "events";
  const detail = useQuery({ queryKey: [...key, "event", item.id], queryFn: () => api.event(item.id), enabled: isEvent });
  const command = useMutation({
    mutationFn: (value?: string) => api.review(target, item.id, value),
    onSuccess: async () => {
      await cache.invalidateQueries({ queryKey: [...key, target] });
      await cache.invalidateQueries({ queryKey: [...key, "audit"] });
    },
  });

  return (
    <Card className="grid min-w-0 grid-cols-[minmax(0,1fr)] gap-gutter-lg rounded-xl p-gutter-lg md:p-gutter-xl">
      {isEvent && detail.isPending && <p role="status">Đang tải sự kiện…</p>}
      {isEvent && detail.isError && <p role="alert">{detail.error.message}</p>}
      {isEvent && detail.data && <EventSummary detail={detail.data} />}
      {!isEvent && <>
        <ImagePlaceholder className="aspect-auto h-48 w-full rounded-lg" />
        <h2 className="break-words text-headline-md font-bold">{item.name}</h2>
        <dl className="grid grid-cols-2 gap-gutter-sm border-y border-border py-gutter-sm text-body-md"><dt className="text-muted">Thời gian gửi</dt><dd>{dateTime.format(new Date(item.submittedAt))}</dd></dl></>}
      <Field as="textarea" name="note" label="Ghi chú (bắt buộc khi từ chối)" rows={3}
        className="py-2" placeholder="Nhập lý do từ chối hoặc ghi chú kiểm duyệt…" value={note} error={noteError} onChange={(event) => {
          setNote(event.target.value);
          setNoteError(undefined);
        }} />
      <div className="flex flex-wrap gap-2">
        <Button type="button" variant="success" disabled={command.isPending || (isEvent && !detail.isSuccess)}
          onClick={() => { setNoteError(undefined); command.mutate(undefined); }}>
          {isEvent ? "Duyệt và công khai" : "Duyệt ban tổ chức"}
        </Button>
        <Button type="button" variant="danger-outline" disabled={command.isPending || (isEvent && !detail.isSuccess)}
          onClick={() => {
            const trimmed = note.trim();
            if (!trimmed || Array.from(trimmed).length > 1000) {
              setNoteError("Nhập ghi chú từ 1 đến 1.000 ký tự.");
              return;
            }
            command.mutate(trimmed);
          }}>Từ chối</Button>
      </div>
      {command.error && <p role="alert" className="text-danger">{command.error.message}{
        command.error instanceof ApiProblem && command.error.code === "invalid_state_transition" &&
        <button type="button" className="ml-2 underline" onClick={() => void cache.invalidateQueries({ queryKey: [...key, target] })}>Tải lại danh sách</button>
      }</p>}
      <p className="text-label-sm text-muted">Mọi lần duyệt hoặc từ chối được ghi vào audit log.</p>
    </Card>
  );
}
