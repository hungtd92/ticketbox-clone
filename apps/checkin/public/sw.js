/* global self, caches, fetch, URL */
const prefix = "vehub-checkin-";
const version = prefix + "1";
const shell = ["/login", "/showtimes", "/manifest.webmanifest", "/checkin.svg"];

function isStatic(url) {
  return url.origin === self.location.origin && url.pathname.startsWith("/_next/static/");
}

async function storePage(cache, request, response) {
  if (!response.ok || !response.headers.get("Content-Type")?.includes("text/html")) return;
  const html = await response.clone().text();
  const urls = Array.from(html.matchAll(/(?:src|href)="([^"]+)"/g), ([, path]) => new URL(path, self.location.origin));
  const assets = [...new Set(urls.filter(isStatic).map((url) => url.href))];
  await Promise.all(assets.map(async (url) => {
    if (!(await cache.match(url))) {
      const asset = await fetch(url);
      if (asset.ok) await cache.put(url, asset);
    }
  }));
  await cache.put(request, response.clone());
}

self.addEventListener("install", (event) => {
  event.waitUntil((async () => {
    const cache = await caches.open(version);
    for (const path of shell) {
      const response = await fetch(path, { cache: "reload" });
      if (path === "/login" || path === "/showtimes") await storePage(cache, path, response);
      else if (response.ok) await cache.put(path, response);
    }
    await self.skipWaiting();
  })());
});

self.addEventListener("activate", (event) => {
  event.waitUntil((async () => {
    const versions = await caches.keys();
    await Promise.all(versions.filter((key) => key.startsWith(prefix) && key !== version).map((key) => caches.delete(key)));
    await self.clients.claim();
  })());
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  const url = new URL(request.url);
  if (request.method !== "GET" || url.origin !== self.location.origin ||
      url.pathname === "/api" || url.pathname.startsWith("/api/")) return;
  if (isStatic(url) || shell.slice(2).includes(url.pathname)) {
    event.respondWith((async () => {
      const cache = await caches.open(version);
      const hit = await cache.match(request);
      if (hit) return hit;
      const response = await fetch(request);
      if (response.ok) await cache.put(request, response.clone());
      return response;
    })());
    return;
  }
  if (request.mode !== "navigate") return;
  event.respondWith((async () => {
    const cache = await caches.open(version);
    try {
      const response = await fetch(request);
      const update = storePage(cache, request.url, response.clone());
      event.waitUntil(update.catch(() => {}));
      return response;
    } catch {
      return await cache.match(request.url) ??
        (url.pathname === "/" ? await cache.match("/showtimes") : undefined) ??
        new Response("Chưa có trang này trên thiết bị. Hãy kết nối mạng để mở trang.", {
          status: 503, headers: { "Content-Type": "text/plain; charset=utf-8" },
        });
    }
  })());
});
