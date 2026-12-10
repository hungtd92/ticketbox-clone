"use client";

import { useMutation } from "@tanstack/react-query";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Turnstile } from "@ticketbox/ui/turnstile";
import { Field } from "@ticketbox/ui/field";
import { Logo } from "../../../components/header";
import { useRouter } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { requestOtp, useSignIn } from "../../../lib/auth";
import { ApiProblem } from "../../../lib/problem";

const buyerReturnPaths = /^(?:\/me\/tickets|\/events\/[a-z0-9-]+|\/(?:checkout|queue)\/[a-f0-9-]+|\/orders\/[a-f0-9-]+\/result)$/i;

export default function LoginPage() {
  const router = useRouter();
  const [email, setEmail] = useState("");
  const [recipient, setRecipient] = useState("");
  const [code, setCode] = useState("");
  const [turnstile, setTurnstile] = useState("");
  const [challenge, setChallenge] = useState(0);
  const [error, setError] = useState("");
  const [retry, setRetry] = useState({ email: "", until: 0, seconds: 0 });
  const normalized = email.trim().toLowerCase();
  const remaining = retry.email === (recipient || normalized) ? retry.seconds : 0;
  const signIn = useSignIn();

  useEffect(() => {
    if (retry.seconds === 0) return;
    const timer = window.setInterval(() => {
      const seconds = Math.max(0, Math.ceil((retry.until - Date.now()) / 1_000));
      setRetry((current) => current.until === retry.until ? { ...current, seconds } : current);
    }, 250);
    return () => window.clearInterval(timer);
  }, [retry.until, retry.seconds]);

  function cooldown(address: string, seconds: number) {
    setRetry({ email: address, until: Date.now() + seconds * 1_000, seconds });
  }

  function showError(address: string, failure: unknown) {
    const problem = failure instanceof ApiProblem ? failure : new ApiProblem();
    setError(problem.message);
    if (problem.retryAfterSeconds) cooldown(address, problem.retryAfterSeconds);
    if (problem.code === "otp_cooldown") setRecipient(address);
  }

  const send = useMutation({
    mutationFn: requestOtp,
    onSuccess: (_, { address }) => {
      setRecipient(address);
      setCode("");
      cooldown(address, 60);
    },
    onError: (failure, { address }) => showError(address, failure),
    onSettled: () => {
      setTurnstile("");
      setChallenge((value) => value + 1);
    },
  });

  const busy = send.isPending || signIn.isPending;

  function sendCode() {
    if (!turnstile || remaining || busy) return;
    setError("");
    send.mutate({ address: recipient || normalized, turnstile });
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!recipient) {
      sendCode();
      return;
    }
    setError("");
    signIn.mutate({ email: recipient, code }, {
      onSuccess: () => {
        const next = new URLSearchParams(window.location.search).get("next");
        const path = next?.split(/[?#]/, 1)[0];
        router.replace(next && path && buyerReturnPaths.test(path) ? next : "/");
      },
      onError: (failure) => showError(recipient, failure),
    });
  }

  return (
    <>
      <header className="border-b border-border bg-surface">
        <div className="mx-auto max-w-page px-gutter-lg py-gutter-sm lg:px-section"><Logo /></div>
      </header>
      <main className="mx-auto w-full max-w-md px-gutter-lg py-section">
        <Card className="rounded-xl p-gutter-xl">
          <h1 className="mb-5 text-headline-md font-bold">Đăng nhập</h1>
          <form className="grid gap-4" onSubmit={submit}>
            {recipient ? (
              <>
                <p className="break-words text-ink-2">Nhập mã 6 số đã gửi đến <strong>{recipient}</strong>.</p>
                <Field label="Mã xác thực" name="code" type="text" inputMode="numeric" autoComplete="one-time-code"
                  pattern="[0-9]{6}" maxLength={6} required value={code} className="font-mono tabular-nums"
                  onChange={(event) => setCode(event.target.value.replace(/[^0-9]/g, ""))} />
              </>
            ) : (
              <Field label="Email" name="email" type="email" autoComplete="email" required
                value={email} onChange={(event) => { setEmail(event.target.value); setError(""); }} />
            )}
            {(!recipient || remaining === 0) && <Turnstile token={turnstile} onToken={setTurnstile} resetKey={challenge} />}
            {error && <p role="alert" className="text-danger">{error}</p>}
            <Button type="submit" disabled={busy || (!recipient && (remaining > 0 || !turnstile))}>
              {recipient ? "Xác nhận" : remaining > 0 ? `Gửi mã sau ${remaining}s` : "Gửi mã"}
            </Button>
            {recipient && (
              <div className="flex flex-wrap gap-2">
                <Button variant="secondary" className="tabular-nums" disabled={busy || remaining > 0 || !turnstile} onClick={sendCode}>
                  {remaining > 0 ? `Gửi lại sau ${remaining}s` : "Gửi lại"}
                </Button>
                <Button variant="secondary" disabled={busy} onClick={() => {
                  setRecipient("");
                  setCode("");
                  setError("");
                }}>Đổi email</Button>
              </div>
            )}
          </form>
        </Card>
      </main>
    </>
  );
}
