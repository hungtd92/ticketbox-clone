import { expect, test } from "@playwright/test";
import { spawn } from "node:child_process";
import { createServer, type IncomingHttpHeaders, type ServerResponse } from "node:http";
import { once } from "node:events";
import { resolve } from "node:path";

test("local Next proxy forwards cookies, client headers and streams before EOF", async () => {
  const cookies = [
    "first=one; Path=/; HttpOnly; SameSite=Lax",
    "second=two; Expires=Wed, 21 Oct 2037 07:28:00 GMT; Path=/",
  ];
  let headers: IncomingHttpHeaders = {};
  let stream: ServerResponse | undefined;
  const upstream = createServer((req, res) => {
    headers = req.headers;
    stream = res;
    res.writeHead(200, { "Set-Cookie": cookies, "Content-Type": "text/event-stream" });
    res.write("data: first\n\n");
    // Only finish once the client has received the first event.
  });
  upstream.listen(0, "127.0.0.1");
  await once(upstream, "listening");
  const address = upstream.address();
  if (!address || typeof address === "string") throw new Error("Missing upstream port");
  const host = "127.0.0.1:3003";
  const server = spawn(process.execPath, [
    resolve("apps/checkin/.next-e2e/standalone/apps/checkin/server.js"),
  ], {
    stdio: "inherit",
    env: {
      ...process.env, HOSTNAME: "127.0.0.1", PORT: "3003", LOCAL_API_PROXY: "true",
      API_BASE_URL: `http://127.0.0.1:${address.port}`,
    },
  });
  try {
    await expect.poll(async () => fetch(`http://${host}/healthz`).then(r => r.status, () => 0)).toBe(200);
    const response = await fetch(`http://${host}/api/v1/events`, {
      signal: AbortSignal.timeout(5000),
    });
    expect(response.headers.getSetCookie()).toEqual(cookies);
    expect(headers["x-forwarded-for"]).toBe("127.0.0.1");
    expect(headers["x-forwarded-proto"]).toBe("http");
    expect(headers["x-forwarded-host"]).toBe(host);
    const reader = response.body!.getReader();
    const first = await reader.read();
    expect(new TextDecoder().decode(first.value)).toBe("data: first\n\n");
    stream!.end();
    expect((await reader.read()).done).toBe(true);
  } finally {
    stream?.end();
    upstream.closeAllConnections();
    upstream.close();
    server.kill();
  }
});
