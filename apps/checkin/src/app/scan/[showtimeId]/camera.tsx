"use client";

import { Button } from "@ticketbox/ui/button";
import { Icon } from "@ticketbox/ui/icon";
import jsQR from "jsqr";
import { useEffect, useRef, useState } from "react";
import { enableSound } from "../../../lib/feedback";

type Detector = { detect: (source: HTMLVideoElement) => Promise<{ rawValue: string }[]> };
type DetectorConstructor = new (options: { formats: string[] }) => Detector;

export function Camera({ onScan }: { onScan: (qr: string) => Promise<void> }) {
  const video = useRef<HTMLVideoElement>(null);
  const [active, setActive] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (!active || !video.current) return;
    const element = video.current;
    let stream: MediaStream | undefined;
    let stopped = false;
    let timer: number;
    let last: string | undefined;
    let clearFrames = 0;
    let native: Detector | undefined;
    const canvas = document.createElement("canvas");
    const context = canvas.getContext("2d", { willReadFrequently: true });

    function readCanvas() {
      if (!context) return undefined;
      canvas.width = Math.min(640, element.videoWidth);
      canvas.height = Math.round(element.videoHeight * canvas.width / element.videoWidth);
      context.drawImage(element, 0, 0, canvas.width, canvas.height);
      const pixels = context.getImageData(0, 0, canvas.width, canvas.height);
      return jsQR(pixels.data, pixels.width, pixels.height)?.data;
    }

    async function frame() {
      if (stopped) return;
      try {
        if (element.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA && element.videoWidth) {
          let qr: string | undefined;
          if (native) {
            try {
              qr = (await native.detect(element))[0]?.rawValue;
            } catch {
              native = undefined;
            }
          }
          if (!native) qr = readCanvas();
          if (stopped) return;
          if (qr) {
            clearFrames = 0;
            if (qr !== last) {
              last = qr;
              await onScan(qr);
            }
          } else if (++clearFrames >= 3) last = undefined;
        }
        if (!stopped) timer = window.setTimeout(frame, 100);
      } catch {
        if (!stopped) {
          setError("Không đọc được camera. Dùng «Nhập mã thủ công».");
          setActive(false);
        }
      }
    }

    async function start() {
      try {
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: "environment" } }, audio: false });
        if (stopped) {
          stream.getTracks().forEach((track) => track.stop());
          return;
        }
        element.srcObject = stream;
        await element.play();
        const DetectorClass = (window as Window & { BarcodeDetector?: DetectorConstructor }).BarcodeDetector;
        try {
          native = DetectorClass && new DetectorClass({ formats: ["qr_code"] });
        } catch {
          native = undefined;
        }
        await frame();
      } catch {
        if (!stopped) {
          setError("Camera không khả dụng hoặc chưa được cấp quyền. Dùng «Nhập mã thủ công».");
          setActive(false);
        }
      }
    }

    void start();
    return () => {
      stopped = true;
      window.clearTimeout(timer);
      stream?.getTracks().forEach((track) => track.stop());
      element.srcObject = null;
    };
  }, [active, onScan]);

  return (
    <div className="relative flex h-checkin-camera flex-col items-center justify-center gap-gutter-md overflow-hidden rounded-xl border border-border bg-surface">
      <video ref={video} className="absolute inset-0 size-full object-cover" hidden={!active} muted playsInline />
      <div className={`relative grid size-checkin-reticle shrink-0 place-items-center rounded-lg border-2 border-checkin-target text-checkin-target ${active ? "" : "bg-surface-container-low"}`}>
        {!active && (
          <Button variant="secondary" className="border-0 bg-transparent text-checkin-target" aria-label="Bật camera" onClick={() => {
            setError("");
            enableSound();
            setActive(true);
          }}>
            <Icon name="qr_code_scanner" className="text-4xl" />
          </Button>
        )}
      </div>
      {error ? <p role="alert" className="px-gutter-md text-center text-body-sm text-checkin-error">{error}</p> : (
        <p className="relative rounded-sm bg-surface px-gutter-sm text-muted">Đưa mã QR vào khung</p>
      )}
      {active && <Button className="absolute right-gutter-sm top-gutter-sm" variant="secondary" onClick={() => setActive(false)}>Tắt camera</Button>}
    </div>
  );
}
