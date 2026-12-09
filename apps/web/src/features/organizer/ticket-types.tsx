"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Field } from "@ticketbox/ui/field";
import { useState, type FormEvent } from "react";
import { eventTime, ticketPrice } from "../catalog/model";
import type { Event, Showtime, TicketType, TicketTypeInput } from "./api";
import { useOrganizer } from "./shell";

function localInput(value: string) {
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

const lockedReason = "Sự kiện đã công khai. Chỉ được tăng tổng số vé.";

export function TicketTypes({ showtime, status }: { showtime: Showtime; status: Event["status"] }) {
  const { api, key } = useOrganizer();
  const cache = useQueryClient();
  const queryKey = [...key, "ticket-types", showtime.id];
  const list = useQuery({ queryKey, queryFn: () => api.ticketTypes(showtime.id) });
  const [editing, setEditing] = useState<{ item?: TicketType; requestId: string }>();
  const draft = status === "draft";
  const published = status === "published";
  const refresh = () => cache.invalidateQueries({ queryKey });
  const save = useMutation({
    mutationFn: (input: TicketTypeInput | Pick<TicketTypeInput, "totalQty">) => {
      if (editing?.item) return api.updateTicketType(editing.item.id, input);
      if (!editing || !("name" in input)) throw new Error("Thiếu thông tin hạng vé.");
      return api.createTicketType(showtime.id, input, editing.requestId);
    },
    onSuccess: async () => {
      await refresh();
      setEditing(undefined);
    },
  });
  const remove = useMutation({ mutationFn: api.deleteTicketType, onSuccess: refresh });
  const busy = save.isPending || remove.isPending;

  function edit(item?: TicketType) {
    save.reset();
    remove.reset();
    setEditing({ item, requestId: crypto.randomUUID() });
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const totalQty = Number(form.get("totalQty"));
    if (published) {
      save.mutate({ totalQty });
      return;
    }
    const text = (name: string) => String(form.get(name)).trim();
    const instant = (name: string) => new Date(text(name)).toISOString();
    save.mutate({
      name: text("name"), description: text("description"), price: Number(form.get("price")),
      totalQty, maxPerOrder: Number(form.get("maxPerOrder")),
      saleStartsAt: instant("saleStartsAt"), saleEndsAt: instant("saleEndsAt"),
    });
  }

  const item = editing?.item;
  return (
    <Card role="region" aria-label="Hạng vé" className="grid min-w-0 gap-gutter-md p-gutter-lg">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="font-semibold">Hạng vé</h3>
        {draft && <Button variant="secondary" disabled={busy} onClick={() => edit()}>+ Thêm hạng vé</Button>}
      </div>
      {published && <Badge variant="warning">{lockedReason} Tổng số vé phải ít nhất bằng số đã bán và đang giữ.</Badge>}
      {status === "review" && <Badge variant="warning">Hạng vé tạm khóa trong thời gian chờ duyệt.</Badge>}
      {list.isPending ? <p role="status">Đang tải hạng vé…</p>
        : list.isError ? <p role="alert" className="text-danger">{list.error.message}</p>
        : list.data.length === 0 ? <p className="text-muted">Chưa có hạng vé.</p>
        : <div className="overflow-x-auto">
          <table className="w-full text-left text-body-md">
            <thead className="text-muted"><tr>
              {["Tên", "Giá", "Tổng", "Đã bán", "Đang giữ", "Giờ bán", "Tối đa mỗi đơn", "Thao tác"].map((text) =>
                <th key={text} scope="col" className="whitespace-nowrap p-2">{text}</th>)}
            </tr></thead>
            <tbody className="divide-y divide-border">{list.data.map((type) => <tr key={type.id} className="border-t border-border">
              <th scope="row" className="p-2">{type.name}</th>
              <td className="whitespace-nowrap p-2">{ticketPrice(type.price)}</td><td className="p-2">{type.totalQty}</td>
              <td className="p-2">{type.soldQty}</td><td className="p-2">{type.heldQty}</td>
              <td className="whitespace-nowrap p-2">{eventTime(type.saleStartsAt)}<br />{eventTime(type.saleEndsAt)}</td>
              <td className="p-2">{type.maxPerOrder}</td>
              <td className="p-2"><div className="flex flex-wrap gap-2">
                <Button variant="secondary" disabled={busy || (!draft && !published)} onClick={() => edit(type)}>{published ? "Tăng tổng" : "Sửa"}</Button>
                <Button variant="danger-outline" disabled={busy || !draft} title={published ? lockedReason : undefined} onClick={() => {
                  if (window.confirm(`Xoá hạng vé ${type.name}?`)) {
                    setEditing(undefined);
                    remove.mutate(type.id);
                  }
                }}>Xoá</Button>
              </div></td>
            </tr>)}</tbody>
          </table>
        </div>}
      {editing && (draft || published) && <form key={editing.requestId} onSubmit={submit} className="grid gap-3 rounded-md border border-border p-3">
        <div className="grid gap-3 sm:grid-cols-2">
          <Field name="name" label="Tên hạng" defaultValue={item?.name} required disabled={published} />
          <Field name="description" label="Mô tả" defaultValue={item?.description} disabled={published} />
          <Field name="price" type="number" label="Giá (đ)" min={0} defaultValue={item?.price} required disabled={published} />
          <Field name="totalQty" type="number" label="Tổng số vé" min={published ? item?.totalQty : 0}
            defaultValue={item?.totalQty} required />
          <Field name="maxPerOrder" type="number" label="Tối đa vé mỗi đơn" min={1}
            defaultValue={item?.maxPerOrder} required disabled={published} />
          <Field name="saleStartsAt" type="datetime-local" label="Mở bán" required
            defaultValue={localInput(item?.saleStartsAt ?? showtime.saleStartsAt)} disabled={published} />
          <Field name="saleEndsAt" type="datetime-local" label="Đóng bán" required
            defaultValue={localInput(item?.saleEndsAt ?? showtime.saleEndsAt)} disabled={published} />
        </div>
        <div className="flex flex-wrap gap-2">
          <Button type="submit" disabled={busy}>Lưu hạng vé</Button>
          <Button variant="secondary" disabled={busy} onClick={() => setEditing(undefined)}>Huỷ</Button>
        </div>
      </form>}
      {(save.error || remove.error) && <p role="alert" className="text-danger">{(save.error || remove.error)?.message}</p>}
    </Card>
  );
}
