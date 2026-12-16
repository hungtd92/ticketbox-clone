import { NextResponse, type NextRequest } from "next/server";

export function proxy(request: NextRequest) {
  const enabled = process.env.LOCAL_API_PROXY ?? String(process.env.NODE_ENV === "development");
  if (enabled !== "true") return NextResponse.next();

  const { pathname, search } = request.nextUrl;
  const upstream = new URL(process.env.API_BASE_URL ?? "http://127.0.0.1:8080");
  const path = pathname === "/.well-known/jwks.json" || /^\/api\/v1(?:\/|$)/.test(pathname)
    ? pathname
    : pathname.slice(4);
  upstream.pathname = upstream.pathname.replace(/\/+$/, "") + path;
  upstream.search = search;
  return NextResponse.rewrite(upstream);
}

export const config = { matcher: ["/api/:path*", "/.well-known/jwks.json"] };
