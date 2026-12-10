"use client";

import { useMutation } from "@tanstack/react-query";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Turnstile } from "@ticketbox/ui/turnstile";
import { Field } from "@ticketbox/ui/field";
import { CheckinHeader } from "../shell";
import { useRouter } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { api, ApiProblem, command, setSession } from "../../lib/api";
import { clearSelectionForNewStaff } from "../../lib/db";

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
  const signIn = useMutation({
    mutationFn: async ({ email, code }: { email: string; code: string }) => {
      async function verify() {
        const { data, error } = await api.POST("/api/v1/auth/otp/verify", {
          body: { email, code }, params: command(),
        });
        if (!data) throw new ApiProblem(error);
        await clearSelectionForNewStaff(data.user.id);
        setSession(data);
      }
      await (navigator.locks ? navigator.locks.request("vehub-auth", verify) : verify());
    },
  });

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
    mutationFn: async ({ address, turnstile }: { address: string; turnstile: string }) => {
      const { error, response } = await api.POST("/api/v1/auth/otp/request", {
        body: { email: address }, params: { header: { ...command().header, "X-Turnstile-Token": turnstile } },
      });
      if (!response.ok) throw new ApiProblem(error);
    },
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
        router.replace("/showtimes");
      },
      onError: (failure) => showError(recipient, failure),
    });
  }

  return (
    <>
      <CheckinHeader />
      <main className="mx-auto w-full max-w-md px-gutter-lg py-section">
        <Card className="rounded-xl p-gutter-xl">
          <h1 className="mb-5 text-headline-md font-bold">Đăng nhập</h1>
          <form className="grid gap-4" onSubmit={submit}>
            {recipient ? (
              <>
                <p className="break-words text-ink-2">Nhập mã xác thực gồm 6 chữ số trong email.</p>
                <Field label="Mã xác thực" name="code" type="text" inputMode="numeric" autoComplete="one-time-code"
                  pattern="[0-9]{6}" maxLength={6} required value={code} className="font-mono tabular-nums"
                  onChange={(event) => setCode(event.target.value.replace(/[^0-9]/g, ""))} />
              </>
            ) : (
              <Field label="Email" name="email" type="email" autoComplete="email" required
                value={email} onChange={(event) => { setEmail(event.target.value); setError(""); }} />
            )}
            {(!recipient || remaining === 0) && <Turnstile token={turnstile} onToken={setTurnstile} resetKey={challenge} />}
            {error && <p role="alert" className="text-checkin-error">{error}</p>}
            <Button className="text-checkin-button-ink" type="submit" disabled={busy || (!recipient && (remaining > 0 || !turnstile))}>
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
