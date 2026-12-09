"use client";

import { use, useEffect, useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { notFound, useRouter } from "next/navigation";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { CountdownBanner } from "@ticketbox/ui/countdown-banner";
import { Field } from "@ticketbox/ui/field";
import { EventCover } from "../../../../features/catalog/event-card";
import { eventTime, ticketPrice } from "../../../../features/catalog/model";
import { HoldReference, PaymentMethods } from "../../../../features/checkout/checkout-details";
import { remainingSeconds } from "../../../../features/checkout/model";
import { authorization, useBuyerSession, useShowtimeEvent } from "../../../../features/checkout/queries";
import { api } from "../../../../lib/api";
import { ApiProblem } from "../../../../lib/problem";

export default function CheckoutPage({ params }: { params: Promise<{ holdId: string }> }) {
  const { holdId } = use(params);
  const router = useRouter();
  const cache = useQueryClient();
  const session = useBuyerSession(`/checkout/${holdId}`);
  const user = session.data?.user.id;
  const token = session.data?.accessToken;
  const [now, setNow] = useState(() => Date.now());
  const busy = useRef(false);

  const hold = useQuery({
    queryKey: ["hold", user, holdId],
    enabled: Boolean(token),
    staleTime: 0,
    retry: false,
    queryFn: async ({ signal }) => {
      const { data, error, response } = await api.GET("/api/v1/holds/{id}", {
        headers: authorization(token!), params: { path: { id: holdId } }, signal,
      });
      if (response.status === 404) return null;
      if (!data) throw new ApiProblem(error);
      const receivedAt = Date.now();
      const serverTime = Date.parse(response.headers.get("Date") ?? "");
      return { data, receivedAt, offset: Number.isFinite(serverTime) ? serverTime - receivedAt : 0 };
    },
  });
  const event = useShowtimeEvent(hold.data?.data.showtimeId);
  const profile = useQuery({
    queryKey: ["me", user],
    enabled: Boolean(token),
    queryFn: async ({ signal }) => {
      const { data, error } = await api.GET("/api/v1/me", { headers: authorization(token!), signal });
      if (!data) throw new ApiProblem(error);
      return data;
    },
  });

  const detail = hold.data?.data;
  const seconds = hold.data ? remainingSeconds(detail!.expiresAt, hold.data.offset, Math.max(now, hold.data.receivedAt)) : 0;
  useEffect(() => {
    if (detail?.status !== "active" || seconds === 0) return;
    const timer = setInterval(() => setNow(Date.now()), 250);
    return () => clearInterval(timer);
  }, [detail?.status, seconds]);

  const pay = useMutation({
    mutationFn: async () => {
      const { data, error } = await api.POST("/api/v1/orders", {
        headers: authorization(token!),
        params: { header: { "Idempotency-Key": `order-${holdId}` } },
        body: { holdId },
      });
      if (!data) throw new ApiProblem(error);
      window.location.assign(data.paymentUrl);
    },
    onError: () => { busy.current = false; },
  });
  const release = useMutation({
    mutationFn: async (href: string) => {
      const { error, response } = await api.DELETE("/api/v1/holds/{id}", {
        headers: authorization(token!), params: { path: { id: holdId } },
      });
      if (!response.ok) throw new ApiProblem(error);
      await cache.invalidateQueries({ queryKey: ["availability", detail?.showtimeId] });
      router.replace(href);
    },
    onError: () => { busy.current = false; },
  });

  if (!/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(holdId) || (token && hold.data === null)) notFound();
  if (session.isError || hold.isError) return <p role="alert">{hold.error?.message ?? "Không thể kiểm tra phiên đăng nhập."} <button type="button" className="underline" onClick={() => token ? hold.refetch() : session.refetch()}>Thử lại</button></p>;
  if (!token || !detail) return <p role="status">Đang tải thông tin giữ vé…</p>;
  const href = event.data ? `/events/${encodeURIComponent(event.data.slug)}` : "/";
  const showtime = event.data?.showtimes.find((item) => item.id === detail.showtimeId);
  const expired = detail.status !== "active" || seconds === 0
    || (pay.error instanceof ApiProblem && pay.error.code === "hold_expired");
  if (expired) return <Card className="space-y-4 p-5">
    <h1 className="text-xl font-bold">Giữ vé đã hết hạn</h1>
    <p role="alert">{new ApiProblem({ code: "hold_expired" }).message}</p>
    {event.isPending ? <p role="status">Đang tải sự kiện…</p>
      : event.isError ? <Button variant="secondary" onClick={() => event.refetch()}>Thử tải lại sự kiện</Button>
      : <Button asChild><Link href={href}>Chọn lại vé</Link></Button>}
  </Card>;

  const total = detail.items.reduce((sum, item) => sum + item.qty * item.unitPrice, 0);
  const locked = pay.isPending || pay.isSuccess || release.isPending || release.isSuccess;
  return <div data-checkout="">
    <div className="sticky top-0 z-10 md:static"><CountdownBanner seconds={seconds} /></div>
    <div className="mx-auto grid max-w-page items-start gap-gutter-xl px-gutter-lg py-gutter-xl lg:grid-cols-[minmax(0,1fr)_minmax(0,40%)] lg:gap-8 lg:px-section lg:py-8">
      <div className="min-w-0 space-y-gutter-xl">
        <Card className="space-y-gutter-lg rounded-xl p-gutter-xl lg:p-8">
          <h1 className="text-headline-sm font-semibold">Thông tin người nhận vé</h1>
          {profile.isPending ? <p role="status">Đang tải thông tin tài khoản…</p>
            : profile.isError ? <p role="alert">{profile.error.message} <button type="button" className="underline" onClick={() => profile.refetch()}>Thử lại</button></p>
            : <>
              <div className={`grid gap-gutter-lg ${profile.data.phone ? "sm:grid-cols-2" : ""}`}>
                <Field label="Họ và tên" value={profile.data.name ?? ""} readOnly />
                {profile.data.phone && <Field label="Số điện thoại" value={profile.data.phone} readOnly />}
              </div>
              <Field label="Email nhận vé" value={profile.data.email} readOnly />
            </>}
        </Card>
        <PaymentMethods />
      </div>
      <Card variant="elevated" className="min-w-0 space-y-gutter-lg p-gutter-xl">
        <h2 className="text-headline-sm font-semibold">Tóm tắt đơn</h2>
        {event.data && <div className="flex gap-3 border-b border-border pb-4 text-body-md">
          <EventCover url={event.data.coverUrl} className="size-20 shrink-0 rounded-md" />
          <div>
            <p className="font-semibold">{event.data.title}</p>
            {showtime && <><p className="text-muted">{eventTime(showtime.startsAt)}</p><p className="text-muted">{showtime.venue.name}</p></>}
          </div>
        </div>}
        {event.isPending && <p role="status">Đang tải sự kiện…</p>}
        {event.isError && <p role="alert">{event.error.message} <button type="button" className="underline" onClick={() => event.refetch()}>Thử lại</button></p>}
        {detail.items.map((item) => <p key={item.ticketTypeId} className="flex justify-between gap-gutter-sm text-body-md tabular-nums">
          <span>{item.qty} × {item.name}</span><span>{ticketPrice(item.qty * item.unitPrice)}</span>
        </p>)}
        <p className="flex justify-between gap-gutter-sm text-body-md text-muted tabular-nums"><span>Phí dịch vụ</span><span>{ticketPrice(0)}</span></p>
        <p className="flex justify-between gap-gutter-sm border-t border-border pt-gutter-lg text-title-lg font-semibold tabular-nums"><span>Tổng thanh toán</span><span>{ticketPrice(total)}</span></p>
        {(pay.error || release.error) && <p role="alert" className="text-danger">{(pay.error ?? release.error)?.message}</p>}
        <div className="grid gap-gutter-sm">
          <Button className="w-full" disabled={locked || !profile.isSuccess} onClick={() => {
            if (busy.current) return;
            busy.current = true;
            release.reset();
            pay.mutate();
          }}>{pay.isPending || pay.isSuccess ? "Đang xử lý…" : "Thanh toán"}</Button>
          <Button variant="secondary" className="w-full" disabled={locked || event.isPending || event.isError} onClick={() => {
            if (busy.current) return;
            busy.current = true;
            pay.reset();
            release.mutate(href);
          }}>Huỷ giữ chỗ</Button>
        </div>
        <HoldReference holdId={holdId} />
      </Card>
    </div>
  </div>;
}
