"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { useMutation, useQuery } from "@tanstack/react-query";
import type { components } from "@ticketbox/api-client";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Icon } from "@ticketbox/ui/icon";
import { ProgressBar } from "@ticketbox/ui/progress-bar";
import { Turnstile } from "@ticketbox/ui/turnstile";
import { Stat } from "@ticketbox/ui/stat";
import { eventTime } from "../catalog/model";
import { authorization, useBuyerSession, useShowtimeEvent } from "../checkout/queries";
import { api } from "../../lib/api";
import { ApiProblem } from "../../lib/problem";
import { queueEntry } from "./storage";

const formatter = new Intl.NumberFormat("vi-VN");

export function queueEta(seconds: number) {
  return seconds >= 60 ? `~${formatter.format(Math.ceil(seconds / 60))} phút` : `~${seconds} giây`;
}

export function WaitingRoom({ showtimeId }: { showtimeId: string }) {
  const router = useRouter();
  const session = useBuyerSession(`/queue/${showtimeId}`);
  const user = session.data?.user.id;
  const token = session.data?.accessToken;
  const [turnstile, setTurnstile] = useState("");
  const [challenge, setChallenge] = useState(0);
  const [recovering, setRecovering] = useState(false);
  const [rejoined, setRejoined] = useState(false);
  const retriedRecovery = useRef(false);
  const event = useShowtimeEvent(showtimeId);
  const showtime = event.data?.showtimes.find((item) => item.id === showtimeId);
  const initial = useRef({ id: "", position: 0 });
  const handled = useRef<string | undefined>(undefined);
  const queueId = user && typeof window !== "undefined" ? queueEntry(user, showtimeId).id() : undefined;
  const join = useMutation({
    mutationFn: async (captcha: string) => {
      const { data, error } = await api.POST("/api/v1/showtimes/{showtimeId}/queue/join", {
        headers: authorization(token!),
        params: { path: { showtimeId }, header: { "Idempotency-Key": crypto.randomUUID(), "X-Turnstile-Token": captcha } },
      });
      if (!data) throw new ApiProblem(error);
      return data.queueId;
    },
    onSuccess: (id) => {
      queueEntry(user!, showtimeId).setId(id);
      if (recovering) {
        setRecovering(false);
        setRejoined(true);
      }
    },
    onSettled: () => {
      setTurnstile("");
      setChallenge((value) => value + 1);
    },
  });
  const lastStatus = useRef<{ id: string; status: components["schemas"]["QueueStatus"] }>(undefined);
  const status = useQuery<{ status?: components["schemas"]["QueueStatus"]; start: number; retryAfterMs?: number }>({
    queryKey: ["queue-status", user, queueId],
    enabled: Boolean(queueId && token),
    retry: false,
    refetchInterval: (query) => query.state.data?.status?.state === "admitted" ? false : query.state.data?.retryAfterMs ?? 3000,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    refetchIntervalInBackground: true,
    queryFn: async ({ signal }) => {
      const { data, error, response } = await api.GET("/api/v1/queue/{queueId}", {
        headers: authorization(token!), signal, params: { path: { queueId: queueId! } },
      });
      if (response.status === 429) {
        const seconds = Number(response.headers.get("Retry-After"));
        return {
          status: lastStatus.current?.id === queueId ? lastStatus.current?.status : undefined,
          start: initial.current.position,
          retryAfterMs: Number.isFinite(seconds) && seconds > 0 ? seconds * 1000 : 3000,
        };
      }
      if (response.status === 404 && error?.code !== "queue_not_found") return { status: { state: "expired" as const, position: 0, ahead: 0, etaSeconds: 0 }, start: 0 };
      if (!data) throw new ApiProblem(error);
      if (initial.current.id !== queueId || initial.current.position === 0) {
        initial.current = { id: queueId!, position: data.position };
      }
      lastStatus.current = { id: queueId!, status: data };
      return { status: data, start: initial.current.position };
    },
  });
  const lostEntry = status.error instanceof ApiProblem && status.error.code === "queue_not_found";
  const submitJoin = join.mutate;
  const resetJoin = join.reset;
  const joinError = join.error;
  useEffect(() => {
    if (!lostEntry || !user || !queueId || handled.current === queueId) return;
    handled.current = queueId;
    const entry = queueEntry(user, showtimeId);
    entry.setId();
    entry.setAdmission();
    retriedRecovery.current = false;
    queueMicrotask(() => {
      setRecovering(true);
      setRejoined(false);
      setTurnstile("");
      setChallenge((value) => value + 1);
      resetJoin();
    });
  }, [lostEntry, queueId, resetJoin, showtimeId, user]);

  useEffect(() => {
    if (recovering && !queueId && turnstile && !join.isPending && !joinError) submitJoin(turnstile);
  }, [join.isPending, joinError, queueId, recovering, submitJoin, turnstile]);

  useEffect(() => {
    if (!recovering || retriedRecovery.current ||
        !(joinError instanceof ApiProblem) || joinError.code !== "queue_not_open") return;
    const timer = setTimeout(() => {
      retriedRecovery.current = true;
      resetJoin();
    }, 30_000);
    return () => clearTimeout(timer);
  }, [joinError, recovering, resetJoin]);

  const availability = useQuery({
    queryKey: ["queue-limit", showtimeId],
    queryFn: async ({ signal }) => {
      const { data } = await api.GET("/api/v1/showtimes/{id}/availability", {
        params: { path: { id: showtimeId } }, signal,
      });
      return Math.max(0, ...(data?.items.map((item) => item.maxPerOrder) ?? []));
    },
  });
  function restart() {
    const entry = queueEntry(user!, showtimeId);
    entry.setId();
    entry.setAdmission();
    setChallenge((value) => value + 1);
  }
  const hold = useMutation({
    mutationFn: async (queueToken: string) => {
      const selection = queueEntry(user!, showtimeId).selection()!;
      const { data, error } = await api.POST("/api/v1/holds", {
        headers: authorization(token!),
        params: { header: { "Idempotency-Key": selection.key, "X-Queue-Token": queueToken } },
        body: { showtimeId, items: selection.items },
      });
      if (!data) throw new ApiProblem(error);
      return data;
    },
    onSuccess: ({ holdId }) => {
      queueEntry(user!, showtimeId).setSelection();
      router.replace(`/checkout/${holdId}`);
    },
    onError: (error) => {
      if (error instanceof ApiProblem && error.code === "queue_token_invalid") restart();
    },
  });
  const simulate = useMutation({
    mutationFn: async () => {
      const { response } = await api.POST("/api/v1/dev/queue/{queueId}/admit", {
        headers: authorization(token!),
        params: { path: { queueId: queueId! }, header: { "Idempotency-Key": crypto.randomUUID() } },
      });
      if (!response.ok) throw new ApiProblem();
    },
    onSuccess: () => void status.refetch(),
  });

  const entryStatus = status.isFetchedAfterMount ? status.data?.status : undefined;
  const createHold = hold.mutate;
  useEffect(() => {
    if (!entryStatus || !user || !queueId || handled.current === queueId) return;
    const entry = queueEntry(user, showtimeId);
    if (entryStatus.state === "expired") {
      handled.current = queueId;
      entry.setId();
      entry.setAdmission();
      queueMicrotask(() => setChallenge((value) => value + 1));
    } else if (entryStatus.state === "admitted" && "queueToken" in entryStatus
      && entryStatus.queueToken && entryStatus.tokenExpiresAt) {
      if (!entry.selection()?.items.length && !event.data) return;
      handled.current = queueId;
      entry.setAdmission({ token: entryStatus.queueToken, expiresAt: entryStatus.tokenExpiresAt });
      if (entry.selection()?.items.length) createHold(entryStatus.queueToken);
      else router.replace(`/events/${encodeURIComponent(event.data!.slug)}?showtime=${showtimeId}`);
    }
  }, [createHold, entryStatus, event.data, queueId, router, showtimeId, user]);

  const rejected = hold.error instanceof ApiProblem && hold.error.code === "queue_token_invalid";
  const error = join.error ?? (lostEntry ? null : status.error) ?? session.error ?? event.error
    ?? (rejected && entryStatus?.state !== "admitted" ? null : hold.error)
    ?? simulate.error;
  const saleStart = showtime ? Date.parse(showtime.saleStartsAt) : undefined;
  const queueNotOpen = error instanceof ApiProblem && error.code === "queue_not_open";
  const waiting = entryStatus?.state === "waiting" ? entryStatus : undefined;
  const start = status.data?.start ?? 0;
  return <div data-waiting-room="" className="mx-auto max-w-[720px] space-y-gutter-lg py-gutter-xl">
    <Card variant="elevated" className="space-y-gutter-xl rounded-xl p-gutter-xl text-center sm:p-10">
      <Badge className="items-center gap-gutter-xs"><Icon name="hourglass_top" className="!text-base" />Phòng chờ</Badge>
      <div className="space-y-gutter-sm">
        <h1 className="text-headline-sm font-bold">{waiting ? "Bạn đang trong hàng đợi" : "Phòng chờ mua vé"}</h1>
        <p className="mx-auto max-w-md text-body-md text-muted">Giữ trang này mở. Khi đến lượt, bạn sẽ được chuyển sang bước chọn vé. Tải lại trang không làm mất chỗ của bạn.</p>
      </div>
      {(recovering || rejoined) && <p role="status">
        {rejoined ? "Phòng chờ vừa khởi động lại, bạn đã được xếp lại hàng"
          : "Phòng chờ vừa khởi động lại. Đang xếp lại hàng…"}
      </p>}
      {error && <div role="alert" className="space-y-gutter-sm text-danger">
        <p>{queueNotOpen && saleStart !== undefined && showtime?.saleStatus === "upcoming_sale"
          ? `Phòng chờ mở lúc ${eventTime(new Date(saleStart - 15 * 60_000).toISOString())}`
          : error.message}</p>
        <Button variant="secondary" onClick={() => {
          if (rejected) restart();
          else if (hold.error && entryStatus && "queueToken" in entryStatus && entryStatus.queueToken) createHold(entryStatus.queueToken);
          else if (join.error) join.reset();
          else if (session.error) void session.refetch();
          else if (event.error) void event.refetch();
          else if (simulate.error) simulate.mutate();
          else void status.refetch();
        }}>Thử lại</Button>
      </div>}
      {!queueId && token && user && <div className="grid justify-items-center gap-gutter-sm">
        <Turnstile token={turnstile} onToken={setTurnstile} resetKey={challenge} />
        {!recovering && <Button disabled={!turnstile || join.isPending}
          onClick={() => join.mutate(turnstile)}>Vào hàng đợi</Button>}
      </div>}
      {!!queueId && !waiting && !error && <p role="status">{entryStatus?.state === "admitted" ? "Đã đến lượt bạn. Đang chuyển tiếp…" : "Đang tải vị trí…"}</p>}
      {waiting && <>
        <div className="grid gap-gutter-sm sm:grid-cols-3 [&>*]:border-transparent [&>*]:bg-surface-container-low">
          <Stat label="Vị trí của bạn" value={`#${formatter.format(waiting.position)}`} />
          <Stat label="Người phía trước" value={formatter.format(waiting.ahead)} />
          <Stat label="Chờ ước tính" value={queueEta(waiting.etaSeconds)} />
        </div>
        <div className="space-y-gutter-sm">
          <ProgressBar label="Tiến độ hàng đợi" value={Math.round(100 * (start - waiting.position) / Math.max(1, start))} />
          <p className="text-body-sm text-muted">{status.data?.retryAfterMs ? `Cập nhật lại sau ${status.data.retryAfterMs / 1000} giây` : "Cập nhật mỗi 3 giây"}</p>
        </div>
        {process.env.NODE_ENV !== "production" && <Button variant="secondary" className="border-dashed border-primary text-primary" disabled={simulate.isPending} onClick={() => simulate.mutate()}>
          Mô phỏng: đến lượt
        </Button>}
      </>}
    </Card>
    <div className="grid gap-gutter-lg sm:grid-cols-2">
      <Card className="space-y-gutter-xs rounded-xl p-gutter-xl">
        <h2 className="flex items-center gap-gutter-xs font-semibold"><Icon name="timer" className="text-primary" /> Khi đến lượt</h2>
        <p className="text-body-sm text-muted">Bạn có 10 phút để chọn vé và thanh toán.</p>
      </Card>
      <Card className="space-y-gutter-xs rounded-xl p-gutter-xl">
        <h2 className="flex items-center gap-gutter-xs font-semibold"><Icon name="confirmation_number" className="text-primary" /> Giới hạn mua</h2>
        <p className="text-body-sm text-muted">{!!availability.data && `Tối đa ${availability.data} vé mỗi đơn. `}Mỗi tài khoản giữ một vị trí trong hàng đợi.</p>
      </Card>
    </div>
  </div>;
}
