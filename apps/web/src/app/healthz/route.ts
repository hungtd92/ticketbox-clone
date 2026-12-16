export const dynamic = "force-dynamic";

export function GET() {
  return new Response(null, {
    headers: { "X-App-Version": process.env.APP_VERSION ?? "dev", "Cache-Control": "no-store" },
  });
}
