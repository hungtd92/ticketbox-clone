"use client";

import { createContext, useContext, useEffect, useRef } from "react";

export const TurnstileConfig = createContext<{ mode?: string; siteKey?: string }>({
  mode: process.env.NODE_ENV === "production" ? undefined : "fake",
});

type Widget = {
  render(element: HTMLElement, options: {
    sitekey: string;
    size: "compact";
    callback(token: string): void;
    "expired-callback"(): void;
    "error-callback"(): void;
  }): string;
  remove(id: string): void;
};

let scriptPromise: Promise<Widget> | undefined;

function loadWidget() {
  const host = window as Window & { turnstile?: Widget };
  if (host.turnstile) return Promise.resolve(host.turnstile);
  return scriptPromise ??= new Promise<Widget>((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit";
    script.async = true;
    script.onload = () => host.turnstile ? resolve(host.turnstile) : reject();
    script.onerror = () => reject();
    document.head.append(script);
  });
}

export function Turnstile({ token, onToken, resetKey }: {
  token: string;
  onToken: (token: string) => void;
  resetKey: number;
}) {
  const container = useRef<HTMLDivElement>(null);
  const { mode, siteKey } = useContext(TurnstileConfig);

  useEffect(() => {
    const element = container.current;
    if (mode !== "cloudflare" || !siteKey || !element) return;
    let active = true;
    let remove: (() => void) | undefined;
    const clear = () => { if (active) onToken(""); };
    void loadWidget().then((widget) => {
      if (!active) return;
      const id = widget.render(element, {
        sitekey: siteKey,
        size: "compact",
        callback: (value) => { if (active) onToken(value); },
        "expired-callback": clear,
        "error-callback": clear,
      });
      remove = () => widget.remove(id);
    }).catch(clear);
    return () => {
      active = false;
      remove?.();
    };
  }, [mode, onToken, resetKey, siteKey]);

  return mode === "fake"
    ? <label className="inline-flex items-center gap-gutter-sm"><input type="checkbox" checked={Boolean(token)}
        onChange={(event) => onToken(event.target.checked ? "dev-pass" : "")} />Xác minh (dev)</label>
    : <div ref={container} className="flex justify-center" />;
}
