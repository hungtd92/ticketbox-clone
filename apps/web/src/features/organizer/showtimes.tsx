"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Field } from "@ticketbox/ui/field";
import { useState, type FormEvent } from "react";
import type { Event, Showtime, ShowtimeInput } from "./api";
import { TicketTypes } from "./ticket-types";
import { useOrganizer } from "./shell";

const fields = [
  { name: "startsAt", label: "Bắt đầu suất diễn" },
  { name: "endsAt", label: "Kết thúc suất diễn" },
  { name: "saleStartsAt", label: "Mở bán" },
  { name: "saleEndsAt", label: "Đóng bán" },
] as const;

const displayDate = new Intl.DateTimeFormat("vi-VN", { dateStyle: "medium", timeStyle: "short" });

function localInput(iso: string) {
  const date = new Date(iso);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

function ShowtimeForm({ showtime, busy, save, cancel }: {
  showtime?: Showtime; busy: boolean; save: (input: ShowtimeInput) => void; cancel: () => void;
}) {
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const text = (name: string) => String(form.get(name)).trim();
    const instant = (name: string) => {
      const input = text(name);
      return new Date(input).toISOString();
    };
    save({
      venue: { name: text("venueName"), address: text("address"), city: text("city") },
      startsAt: instant("startsAt"),
      endsAt: instant("endsAt"),
      saleStartsAt: instant("saleStartsAt"),
      saleEndsAt: instant("saleEndsAt"),
      queueEnabled: form.has("queue"),
    });
  }
  return (
    <form onSubmit={submit} className="grid gap-4 rounded-lg border border-border p-4">
      <Field name="venueName" label="Tên địa điểm" required maxLength={200} defaultValue={showtime?.venue.name} />
      <Field name="address" label="Địa chỉ" required maxLength={300} defaultValue={showtime?.venue.address} />
      <Field name="city" label="Thành phố" required maxLength={120} defaultValue={showtime?.venue.city} />
      <div className="grid gap-4 sm:grid-cols-2">
        {fields.map(({ name, label }) => <Field key={name} type="datetime-local" name={name}
          label={label} required defaultValue={showtime && localInput(showtime[name])} />)}
      </div>
      <p className="text-body-sm text-muted">Thời gian theo múi giờ của thiết bị.</p>
      <label className="inline-flex min-h-target items-center gap-2">
        <input name="queue" type="checkbox" defaultChecked={showtime?.queueEnabled} /> Bật phòng chờ
      </label>
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={busy}>{busy ? "Đang lưu…" : "Lưu suất diễn"}</Button>
        <Button variant="secondary" onClick={cancel} disabled={busy}>Huỷ</Button>
      </div>
    </form>
  );
}

export function Showtimes({ eventId, editable, status }: { eventId: string; editable: boolean; status: Event["status"] }) {
  const { api, key } = useOrganizer();
  const cache = useQueryClient();
  const queryKey = [...key, "showtimes", eventId];
  const list = useQuery({ queryKey, queryFn: () => api.showtimes(eventId) });
  const [editing, setEditing] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: ({ id, input }: { id: string; input: ShowtimeInput }) => id === "new"
      ? api.createShowtime(eventId, input) : api.updateShowtime(id, input),
    onSuccess: async () => {
      await cache.invalidateQueries({ queryKey });
      setEditing(null);
    },
  });
  const remove = useMutation({
    mutationFn: api.deleteShowtime,
    onSuccess: () => cache.invalidateQueries({ queryKey }),
  });
  const busy = save.isPending || remove.isPending;
  const selected = list.data?.find(({ id }) => id === editing);
  function edit(id: string | null) {
    save.reset();
    remove.reset();
    setEditing(id);
  }
  return (
    <Card className="grid min-w-0 gap-gutter-lg rounded-xl p-gutter-lg md:p-gutter-xl">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-headline-sm font-semibold">Suất diễn</h2>
        {editable && <Button variant="secondary" disabled={busy} onClick={() => edit("new")}>+ Thêm suất diễn</Button>}
      </div>
      {list.isPending ? <p role="status">Đang tải suất diễn…</p>
        : list.isError ? <p role="alert">{list.error.message}</p>
        : list.data.length === 0 ? <p>Chưa có suất diễn.</p>
        : <ul className="divide-y divide-border">
          {list.data.map((showtime) => <li key={showtime.id} className="grid min-w-0 gap-3 py-3">
            <div className="grid gap-1">
              <p className="font-semibold">{showtime.venue.name}</p>
              <p>{showtime.venue.address}, {showtime.venue.city}</p>
              <dl className="grid gap-1 text-body-sm text-muted">
                {fields.map(({ name, label }) => <div key={name} className="flex flex-wrap gap-2">
                  <dt>{label}</dt><dd>{displayDate.format(new Date(showtime[name]))}</dd>
                </div>)}
              </dl>
              <p className="text-body-sm text-muted">{showtime.queueEnabled ? "Đã bật phòng chờ" : "Đã tắt phòng chờ"}</p>
            </div>
            {editable && <div className="flex flex-wrap gap-2">
              <Button variant="secondary" disabled={busy} onClick={() => edit(showtime.id)}>Sửa</Button>
              <Button variant="danger-outline" disabled={busy} onClick={() => {
                if (window.confirm("Xoá suất diễn này?")) {
                  edit(null);
                  remove.mutate(showtime.id);
                }
              }}>Xoá</Button>
            </div>}
            <TicketTypes showtime={showtime} status={status} />
          </li>)}
        </ul>}
      {(save.error || remove.error) && <p role="alert" className="text-danger">{(save.error || remove.error)?.message}</p>}
      {editable && editing && (editing === "new" || selected) && (
        <ShowtimeForm key={editing} showtime={selected} busy={busy}
          save={(input) => save.mutate({ id: editing, input })} cancel={() => edit(null)} />
      )}
    </Card>
  );
}
