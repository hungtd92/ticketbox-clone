"use client";

import { use, useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { notFound, useRouter } from "next/navigation";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { resultState } from "../../../../../features/checkout/model";
import { authorization, useBuyerSession, useShowtimeEvent } from "../../../../../features/checkout/queries";
import { api } from "../../../../../lib/api";
import { ApiProblem } from "../../../../../lib/problem";

function OrderResult({ id, user, token }: { id: string; user: string; token: string }) {
  const router = useRouter();
  const [attempt, setAttempt] = useState(0);
  const [timedOut, setTimedOut] = useState(false);
  useEffect(() => {
    const timer = setTimeout(() => setTimedOut(true), 60_000);
    return () => clearTimeout(timer);
  }, [attempt]);
  const order = useQuery({
    queryKey: ["order-result", user, id, attempt],
    enabled: !timedOut,
    retry: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    queryFn: async ({ signal }) => {
      const { data, error, response } = await api.GET("/api/v1/orders/{id}", {
        headers: authorization(token), params: { path: { id } }, signal,
      });
      if (response.status === 404) return null;
      if (!data) throw new ApiProblem(error);
      return data;
    },
    refetchInterval: (query) => !timedOut && !query.state.error && query.state.data?.status === "pending" ? 2_000 : false,
    refetchIntervalInBackground: true,
  });
  const state = order.data ? resultState(order.data.status, timedOut) : undefined;
  const terminal = state && state !== "poll" && state !== "timeout" && state !== "tickets";
  const event = useShowtimeEvent(terminal ? order.data?.showtimeId : undefined);

  useEffect(() => {
    if (state === "tickets") router.replace(`/me/tickets?paid=1&orderId=${encodeURIComponent(id)}`);
  }, [id, router, state]);

  function retry() {
    setTimedOut(false);
    setAttempt((previous) => previous + 1);
  }
  if (order.data === null) notFound();
  let badge: { variant: "error" | "warning" | "success" | "status"; label: string } = { variant: "status", label: "Đang xử lý" };
  if (order.data?.status === "expired") badge = { variant: "warning", label: "Đã hết hạn" };
  else if (order.isError || terminal) badge = { variant: "error", label: "Thanh toán chưa hoàn tất" };
  else if (state === "tickets") badge = { variant: "success", label: "Thành công" };
  else if (timedOut) badge = { variant: "warning", label: "Hết thời gian chờ" };

  return <Card className="mx-auto max-w-lg space-y-gutter-lg rounded-xl p-gutter-xl text-center sm:p-section">
    <Badge variant={badge.variant}>{badge.label}</Badge>
    <h1 className="text-headline-lg-mobile font-bold md:text-headline-lg">Kết quả thanh toán</h1>
    {order.isError ? <>
      <p role="alert" className="text-danger">{order.error.message}</p>
      <Button onClick={retry}>Thử lại</Button>
    </> : <>
      {terminal ? <>
        <p role="status">{state}</p>
        {order.data?.showtimeId && event.isPending ? <p role="status">Đang tải sự kiện…</p>
          : event.isError ? <Button variant="secondary" onClick={() => event.refetch()}>Thử tải lại sự kiện</Button>
          : <Button asChild><Link href={event.data ? `/events/${encodeURIComponent(event.data.slug)}` : "/"}>Về trang sự kiện</Link></Button>}
      </> : <p role="status">{state === "tickets" ? "Thanh toán thành công. Đang mở Vé của tôi…" : "Đang xử lý thanh toán"}</p>}
      {timedOut && !terminal && state !== "tickets" && <Button onClick={retry}>Thử lại</Button>}
    </>}
  </Card>;
}

export default function ResultPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const session = useBuyerSession(`/orders/${id}/result`);
  if (!/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(id)) notFound();
  if (session.isError) return <p role="alert">Không thể kiểm tra phiên đăng nhập. <button type="button" className="underline" onClick={() => session.refetch()}>Thử lại</button></p>;
  if (!session.data) return <p role="status">Đang kiểm tra phiên đăng nhập…</p>;
  return <OrderResult key={`${session.data.user.id}:${id}`} id={id} user={session.data.user.id} token={session.data.accessToken} />;
}
