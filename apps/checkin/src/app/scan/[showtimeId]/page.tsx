"use client";

import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Field } from "@ticketbox/ui/field";
import { Icon } from "@ticketbox/ui/icon";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { LoginRequired } from "../../../lib/api";
import {
  pendingCount, readManifest, recentScans, recordScan, selection, type Manifest, type Scan, type Selection,
} from "../../../lib/db";
import type { Decision, FirstScan } from "../../../lib/decision";
import { enableSound, signal } from "../../../lib/feedback";
import { dateTime, time } from "../../../lib/format";
import { isConflict, sync } from "../../../lib/sync";
import { verifyTicket } from "../../../lib/verify";
import { Camera } from "./camera";

const labels = {
  accepted: "Hợp lệ", already_used: "Đã dùng", wrong_showtime: "Sai suất diễn",
  invalid_signature: "Không hợp lệ", revoked: "Không hợp lệ",
} satisfies Record<Decision["outcome"], string>;

const cards = {
  accepted: "bg-checkin-accepted text-checkin-accepted-ink",
  already_used: "bg-checkin-used text-checkin-accepted-ink",
  wrong_showtime: "bg-checkin-wrong text-checkin-wrong-ink",
  invalid_signature: "bg-checkin-rejected text-checkin-rejected-ink",
  revoked: "bg-checkin-rejected text-checkin-rejected-ink",
};

function firstScan(first: Partial<FirstScan>) {
  return [first.firstScannedAt && dateTime(first.firstScannedAt), first.firstGate && `Cổng ${first.firstGate}`]
    .filter(Boolean).join(" · ");
}

export default function ScanPage() {
  const { showtimeId } = useParams<{ showtimeId: string }>();
  const [manifest, setManifest] = useState<Manifest>();
  const [station, setStation] = useState<Selection>();
  const [ready, setReady] = useState(false);
  const [online, setOnline] = useState(true);
  const [scans, setScans] = useState<Scan[]>([]);
  const [pending, setPending] = useState(0);
  const [showManual, setShowManual] = useState(false);
  const [qrText, setQrText] = useState("");
  const [result, setResult] = useState<{ outcome: Decision["outcome"]; detail: string; scanId: string }>();
  const [error, setError] = useState("");
  const [loginRequired, setLoginRequired] = useState(false);
  const [busy, setBusy] = useState(false);
  const [syncing, setSyncing] = useState(false);
  const inFlight = useRef(false);
  const syncInFlight = useRef(false);
  const currentManifest = useRef<Manifest | undefined>(undefined);

  const updateScans = useCallback(async (staffId: string) => {
    const [recent, queued] = await Promise.all([recentScans(staffId, showtimeId), pendingCount(staffId)]);
    setScans(recent);
    setPending(queued);
  }, [showtimeId]);

  useEffect(() => {
    let cancelled = false;
    void (async () => {
      try {
        const saved = await selection();
        if (!saved || saved.showtimeId !== showtimeId || cancelled) return;
        const downloaded = await readManifest(saved.staff.id, showtimeId);
        if (cancelled) return;
        currentManifest.current = downloaded;
        setStation(saved);
        setManifest(downloaded);
        await updateScans(saved.staff.id);
      } catch {
        if (!cancelled) setError("Không mở được bộ nhớ ngoại tuyến.");
      } finally {
        if (!cancelled) setReady(true);
      }
    })();
    return () => { cancelled = true; };
  }, [showtimeId, updateScans]);

  const synchronize = useCallback(async (manual = false) => {
    if (!navigator.onLine || !station || !currentManifest.current || syncInFlight.current) return;
    syncInFlight.current = true;
    setSyncing(true);
    try {
      const downloaded = await sync(station.staff.id, currentManifest.current);
      currentManifest.current = downloaded;
      setManifest(downloaded);
      setLoginRequired(false);
      if (manual) setError("");
    } catch (failure) {
      if (failure instanceof LoginRequired) setLoginRequired(true);
      else if (manual) setError("Đồng bộ gián đoạn. Lượt quét vẫn được lưu trên thiết bị.");
    } finally {
      try {
        await updateScans(station.staff.id);
      } catch {
        if (manual) setError("Không đọc được lượt quét đã lưu.");
      }
      syncInFlight.current = false;
      setSyncing(false);
    }
  }, [station, updateScans]);

  useEffect(() => {
    const onOnline = () => { setOnline(true); void synchronize(); };
    const onOffline = () => setOnline(false);
    const initial = window.setTimeout(() => {
      if (navigator.onLine) onOnline();
      else onOffline();
    }, 0);
    window.addEventListener("online", onOnline);
    window.addEventListener("offline", onOffline);
    const interval = window.setInterval(() => void synchronize(), 15_000);
    return () => {
      window.clearTimeout(initial);
      window.clearInterval(interval);
      window.removeEventListener("online", onOnline);
      window.removeEventListener("offline", onOffline);
    };
  }, [synchronize]);

  const scan = useCallback(async (qr: string) => {
    const stored = currentManifest.current;
    if (!stored || !station || inFlight.current) return;
    inFlight.current = true;
    setBusy(true);
    setError("");
    const scannedAt = new Date().toISOString();
    try {
      const claims = await verifyTicket(qr, stored.qrKey);
      const { decision, ticket, scan } = await recordScan(stored, station, qr, claims, scannedAt);
      let detail = "";
      switch (decision.outcome) {
        case "accepted":
          detail = decision.missing
            ? `${claims?.tid} · Mời vào · chưa có trong manifest`
            : `${ticket?.ticketTypeName} · ${ticket?.code} · Mời vào`;
          break;
        case "already_used": detail = firstScan(decision.first); break;
        case "wrong_showtime": detail = "Vé thuộc suất diễn khác"; break;
        case "invalid_signature": detail = "Chữ ký QR sai"; break;
        case "revoked": detail = "Vé đã bị thu hồi hoặc sai phiên bản QR"; break;
      }
      setResult({ outcome: decision.outcome, detail, scanId: scan.scanId });
      signal(decision.outcome === "accepted");
      await updateScans(station.staff.id);
    } catch {
      setError("Không lưu được lượt quét. Vui lòng thử lại.");
    } finally {
      setBusy(false);
      inFlight.current = false;
    }
  }, [station, updateScans]);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!qrText.trim()) return;
    enableSound();
    void scan(qrText.trim());
    setQrText("");
    setShowManual(false);
  }

  if (!manifest || !station) return (
    <main className="mx-auto max-w-md space-y-gutter-md p-gutter-lg">
      <p role="status">{error || (ready ? "Chưa tải manifest cho suất diễn này." : "Đang mở manifest…")}</p>
      {ready && <Button asChild className="text-checkin-button-ink"><a href="/showtimes">Chọn suất diễn</a></Button>}
    </main>
  );

  return (
    <main className="mx-auto flex min-h-dvh max-w-md flex-col gap-gutter-lg p-gutter-lg">
      <header className="grid grid-cols-[minmax(0,1fr)_auto] items-start gap-x-gutter-sm">
        <h1 className="text-headline-sm font-bold">
          <a href="/showtimes" aria-label={`${manifest.eventTitle} · Chọn suất diễn`}>{manifest.eventTitle}</a>
        </h1>
        <Badge variant={online ? "success" : "warning"}>{online ? "Trực tuyến" : "Ngoại tuyến"}</Badge>
        <p className="col-span-2 text-muted">
          {dateTime(manifest.startsAt)} · Cổng {station.gate}{station.staff.name && ` · ${station.staff.name}`}
        </p>
      </header>
      <Card className="flex flex-wrap items-center justify-between gap-x-gutter-sm px-gutter-md py-gutter-sm">
        <p className="text-muted">Manifest: {Object.keys(manifest.tickets).length.toLocaleString("vi-VN")} vé · {time(manifest.downloadedAt)}</p>
        <p className="font-semibold">{pending} chờ đồng bộ</p>
      </Card>
      <section className="space-y-gutter-xs">
        <Camera onScan={scan} />
        <Button variant="secondary" className="w-full border-0 bg-transparent text-checkin-target"
          aria-expanded={showManual} onClick={() => setShowManual(!showManual)}>
          Nhập mã thủ công
        </Button>
        {showManual && (
          <form className="space-y-gutter-sm" onSubmit={submit}>
            <Field as="textarea" label="Chuỗi QR" value={qrText} required maxLength={4096} rows={2}
              className="py-gutter-sm font-mono" onChange={(event) => setQrText(event.target.value)} />
            <Button type="submit" className="w-full text-checkin-button-ink" disabled={busy}>Kiểm tra mã</Button>
          </form>
        )}
      </section>
      <div role="status" aria-atomic="true" data-scan-id={result?.scanId}
        className={result ? `rounded-xl p-gutter-lg ${cards[result.outcome]}` : undefined}>
        {result && (
          <>
            <p className="flex items-center gap-gutter-sm text-headline-md font-bold">
              <Icon name={result.outcome === "accepted" ? "check_circle" : "error"} />
              {labels[result.outcome]}
            </p>
            <p className="break-words">{result.detail}</p>
          </>
        )}
      </div>
      {scans.length > 0 && (
        <section aria-label="Lượt quét gần đây">
          <h2 className="mb-gutter-sm text-label-lg font-semibold uppercase text-muted">Lượt quét gần đây</h2>
          <ul className="space-y-gutter-sm">
            {scans.map((item) => {
              const conflict = isConflict(item);
              return (
                <li key={item.scanId} className="flex flex-wrap items-center justify-between gap-x-gutter-md rounded-lg border border-border bg-surface px-gutter-md py-gutter-sm">
                  <span className="break-all font-mono text-mono-sm">{item.code ?? item.ticketId ?? "—"}</span>
                  <span className={`text-label-md font-semibold ${item.localOutcome === "accepted" && !conflict ? "text-checkin-success" : "text-checkin-used-ink"}`}>
                    {conflict ? "Xung đột" : labels[item.localOutcome]}
                  </span>
                  {(conflict || item.localOutcome === "already_used") && <span className="w-full text-body-sm text-muted">{firstScan(item)}</span>}
                </li>
              );
            })}
          </ul>
        </section>
      )}
      {error && <p role="alert" className="text-checkin-error">{error}</p>}
      {loginRequired && <a href="/login" className="text-checkin-target underline">Đăng nhập lại để đồng bộ</a>}
      <footer className="sticky bottom-0 mt-auto bg-checkin-bg pt-gutter-xs">
        <Button className="h-checkin-sync w-full text-checkin-button-ink" aria-disabled={!online || syncing}
          onClick={() => void synchronize(true)}>
          {syncing ? "Đang đồng bộ…" : "Đồng bộ khi có mạng"}
        </Button>
      </footer>
    </main>
  );
}
