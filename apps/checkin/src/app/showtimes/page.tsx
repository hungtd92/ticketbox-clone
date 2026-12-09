"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Field } from "@ticketbox/ui/field";
import { useEffect, useState, type FormEvent } from "react";
import { api, ApiProblem, authorized, LoginRequired } from "../../lib/api";
import { deviceId, selectGate, selection } from "../../lib/db";
import { dateTime } from "../../lib/format";
import { downloadManifest } from "../../lib/sync";
import { CheckinHeader } from "../shell";

export default function Showtimes() {
  useEffect(() => {
    if (!navigator.onLine) {
      void selection().then((station) => {
        if (station) window.location.replace(new URL(`/scan/${station.showtimeId}`, window.location.origin));
      }).catch(() => {});
    }
  }, []);
  const [selected, setSelected] = useState("");
  const [gate, setGate] = useState("A");
  const query = useQuery({
    queryKey: ["checkin", "showtimes"],
    queryFn: async () => {
      const { data, staff } = await authorized(undefined, (headers) => api.GET("/api/v1/checkin/showtimes", { headers }));
      if (!data) throw new ApiProblem();
      return { showtimes: data, staff };
    },
    retry: false,
  });

  const prepare = useMutation({
    mutationFn: async () => {
      const showtime = query.data?.showtimes.find(({ showtimeId }) => showtimeId === selected);
      if (!showtime || !query.data || !gate.trim()) return;
      const { staff } = query.data;
      await downloadManifest(staff.id, showtime);
      await deviceId();
      await selectGate({ gate: gate.trim(), staff, showtimeId: showtime.showtimeId });
      // Navigate through the worker so it can cache the scan document for offline reloads.
      window.location.assign(new URL(`/scan/${showtime.showtimeId}`, window.location.origin));
    },
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    prepare.mutate();
  }

  const error = prepare.error ?? query.error;
  return (
    <>
      <CheckinHeader />
      <main className="mx-auto max-w-md space-y-gutter-lg px-gutter-lg py-gutter-xl">
        <h1 className="text-headline-md font-bold">Chọn suất diễn</h1>
        {error instanceof LoginRequired ? (
          <Button asChild className="text-checkin-button-ink"><a href="/login">Đăng nhập</a></Button>
        ) : error && <p role="alert" className="text-checkin-error">Không tải được dữ liệu. Kiểm tra kết nối và thử lại.</p>}
        {query.isPending && <p role="status" className="text-muted">Đang tải các suất diễn…</p>}
        {query.data && !query.data.showtimes.length && <p className="text-muted">Bạn chưa có suất diễn để soát vé.</p>}
        {Boolean(query.data?.showtimes.length) && (
          <form className="space-y-gutter-lg" onSubmit={submit}>
            <fieldset className="space-y-gutter-sm">
              <legend className="sr-only">Suất diễn</legend>
              {query.data?.showtimes.map(({ showtimeId, eventTitle, startsAt, venueName }) => (
                <Card key={showtimeId}>
                  <label className="flex cursor-pointer items-center gap-gutter-md p-gutter-md">
                    <input type="radio" name="showtime" value={showtimeId} required
                      checked={selected === showtimeId} onChange={() => setSelected(showtimeId)} className="accent-primary" />
                    <span>
                      <span className="block text-title-md font-semibold">{eventTitle}</span>
                      <span className="text-muted">{dateTime(startsAt)} · {venueName}</span>
                    </span>
                  </label>
                </Card>
              ))}
            </fieldset>
            <Field label="Cổng" value={gate} required maxLength={32} onChange={(event) => setGate(event.target.value)} />
            <Button type="submit" className="w-full text-checkin-button-ink" disabled={!selected || !gate.trim() || prepare.isPending}>
              {prepare.isPending ? "Đang tải manifest…" : "Tải manifest và quét vé"}
            </Button>
          </form>
        )}
      </main>
    </>
  );
}
