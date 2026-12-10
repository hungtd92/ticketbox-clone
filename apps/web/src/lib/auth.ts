"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./api";
import { ApiProblem } from "./problem";

const sessionKey = ["auth", "session"] as const;
const command = () => ({ header: { "Idempotency-Key": crypto.randomUUID() } });

type Credentials = { email: string; code: string };

export async function requestOtp({ address: email, turnstile }: { address: string; turnstile: string }) {
  const { error, response } = await api.POST("/api/v1/auth/otp/request", {
    body: { email }, params: { header: { ...command().header, "X-Turnstile-Token": turnstile } },
  });
  if (!response.ok) throw new ApiProblem(error);
}

async function refreshSession() {
  const { data, error, response } = await api.POST("/api/v1/auth/refresh", { params: command() });
  if (response.status === 401) return null;
  if (!data) throw new ApiProblem(error);
  return data;
}

async function withRefreshCookie<T>(operation: () => Promise<T>): Promise<T> {
  // The cookie is shared across tabs. Serialize refresh, login and logout when the browser supports locks.
  return navigator.locks ? await navigator.locks.request("vehub-auth", operation) : operation();
}

export function useSession() {
  return useQuery({
    queryKey: sessionKey,
    queryFn: () => withRefreshCookie(refreshSession),
    staleTime: (query) => query.state.data ? query.state.data.expiresIn * 1_000 : Infinity,
    refetchInterval: (query) => {
      const session = query.state.data;
      if (!session) return false;
      return Math.max(1_000, query.state.dataUpdatedAt + session.expiresIn * 1_000 - Date.now());
    },
    refetchIntervalInBackground: true,
    retry: false,
  });
}

export function useSignIn() {
  const cache = useQueryClient();
  return useMutation({
    mutationFn: ({ email, code }: Credentials) => withRefreshCookie(async () => {
      await cache.cancelQueries({ queryKey: sessionKey });
      const { data, error } = await api.POST("/api/v1/auth/otp/verify", {
        body: { email, code }, params: command(),
      });
      if (!data) throw new ApiProblem(error);
      return data;
    }),
    onSuccess: (session) => { cache.setQueryData(sessionKey, session); },
  });
}

export function useSignOut() {
  const cache = useQueryClient();
  return useMutation({
    mutationFn: () => withRefreshCookie(async () => {
      await cache.cancelQueries({ queryKey: sessionKey });
      const { error, response } = await api.POST("/api/v1/auth/logout", { params: command() });
      if (!response.ok) throw new ApiProblem(error);
    }),
    onSuccess: () => { cache.setQueryData(sessionKey, null); },
  });
}
