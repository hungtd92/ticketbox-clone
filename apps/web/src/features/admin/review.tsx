"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Field } from "@ticketbox/ui/field";
import { useState } from "react";
import { ApiProblem } from "../../lib/problem";
import type { AdminApi, ReviewTarget } from "./api";
import { useAdmin, useQueues } from "./shell";

type QueueItem = { id: string; name: string; subtitle?: string; submittedAt: string };
const dateTime = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short", timeStyle: "short", timeZone: "Asia/Ho_Chi_Minh",
});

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
    <div className="grid gap-4">
      <h1 className="text-headline-md font-bold">{isEvent ? "Sự kiện chờ duyệt" : "Ban tổ chức chờ duyệt"}</h1>
      {query.isPending && <p role="status">Đang tải danh sách…</p>}
      {query.isError && <p role="alert">{query.error.message}</p>}
      {query.isSuccess && !selected && <p>Danh sách chờ duyệt đang trống.</p>}
      {selected && <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
        <Card className="overflow-hidden">
          <ul className="divide-y divide-border">
            {items.map((item) => (
              <li key={item.id}>
                <button type="button" onClick={() => setSelection(item.id)} aria-pressed={item.id === selected.id}
                  className={`grid min-h-target w-full gap-1 px-4 py-3 text-left focus-visible:outline-primary ${item.id === selected.id ? "bg-primary-soft" : "hover:bg-surface-container-low"}`}>
                  <span className="break-words font-semibold">{item.name}</span>
                  <span className="text-label-sm text-ink-2">{item.subtitle && `${item.subtitle} · `}Gửi {dateTime.format(new Date(item.submittedAt))}</span>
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
      <img src={event.coverUrl} alt={`Ảnh bìa ${event.title}`} className="h-40 w-full rounded-md object-cover" />
    ) : <div className="grid h-40 place-items-center rounded-md bg-surface-container-low text-muted">Ảnh bìa</div>}
    <h2 className="break-words text-xl font-bold">{event.title}</h2>
    <dl className="grid grid-cols-[minmax(0,2fr)_minmax(0,5fr)] gap-2 text-body-md">
      <dt className="text-ink-2">Ban tổ chức</dt><dd>{organizerName}{organizerStatus === "approved" && " · Đã duyệt"}</dd>
      <dt className="text-ink-2">Suất diễn</dt>
      <dd>{showtimes.length ? <ul>{showtimes.map((show) => <li key={show.id}>{dateTime.format(new Date(show.startsAt))} · {show.venue.name}</li>)}</ul> : "Chưa có suất diễn"}</dd>
      <dt className="text-ink-2">Hạng vé</dt><dd>{detail.ticketTypeCount ?? 0} hạng · tổng {detail.ticketTotalQty ?? 0} vé</dd>
      <dt className="text-ink-2">Phòng chờ</dt><dd>{showtimes.some((show) => show.queueEnabled) ? "Bật" : "Tắt"}</dd>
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
    <Card className="grid gap-3 p-5">
      {isEvent && detail.isPending && <p role="status">Đang tải sự kiện…</p>}
      {isEvent && detail.isError && <p role="alert">{detail.error.message}</p>}
      {isEvent && detail.data && <EventSummary detail={detail.data} />}
      {!isEvent && <><h2 className="break-words text-xl font-bold">{item.name}</h2>
        <p>Gửi {dateTime.format(new Date(item.submittedAt))}</p></>}
      <Field as="textarea" name="note" label="Ghi chú (bắt buộc khi từ chối)" rows={3}
        className="py-2" value={note} error={noteError} onChange={(event) => {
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
      <p className="text-label-sm text-ink-2">Mọi lần duyệt hoặc từ chối được ghi vào audit log.</p>
    </Card>
  );
}
