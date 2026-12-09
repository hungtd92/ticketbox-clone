import { randomUUID } from "node:crypto";
import { expect, type APIRequestContext, type Page } from "@playwright/test";
import { login } from "../purchase-helpers";

export async function signInForScreens(page: Page, request: APIRequestContext, email?: string) {
  await page.goto("/login");
  const [verified] = await Promise.all([
    page.waitForResponse((response) =>
      new URL(response.url()).pathname === "/api/v1/auth/otp/verify" && response.ok()),
    login(page, request, email, "/"),
  ]);
  const { accessToken } = await verified.json() as { accessToken: string };
  return accessToken;
}

function bearer(token: string) {
  return { Authorization: `Bearer ${token}` };
}

async function post(request: APIRequestContext, token: string, path: string, data?: object) {
  const response = await request.post(`/api/v1/org/${path}`, {
    headers: { ...bearer(token), "Idempotency-Key": randomUUID() },
    data,
  });
  await expect(response).toBeOK();
  return response;
}

export async function visualDraft(request: APIRequestContext, organizer: string) {
  const title = "Bản nháp đối chiếu giao diện";
  const response = await request.get("/api/v1/org/events", { headers: bearer(organizer) });
  await expect(response).toBeOK();
  const events = await response.json() as { id: string; title: string; status: string }[];
  const draft = events.find((event) => event.title === title && event.status === "draft");
  if (draft) {
    await ensureShowtime(request, organizer, draft.id);
    return draft.id;
  }
  const created = await post(request, organizer, "events", {
    title, category: "Nhạc sống", description: "Sự kiện nháp để đối chiếu biểu mẫu.",
  });
  const { id } = await created.json() as { id: string };
  await ensureShowtime(request, organizer, id);
  return id;
}

async function ensureShowtime(request: APIRequestContext, organizer: string, id: string) {
  const headers = bearer(organizer);
  const response = await request.get(`/api/v1/org/events/${id}/showtimes`, { headers });
  await expect(response).toBeOK();
  const shows = await response.json() as { id: string; saleStartsAt: string; saleEndsAt: string }[];
  const inDays = (days: number) => new Date(Date.now() + days * 86_400_000).toISOString();
  const sales = {
    saleStartsAt: shows[0]?.saleStartsAt ?? inDays(1),
    saleEndsAt: shows[0]?.saleEndsAt ?? inDays(10),
  };
  const showId = shows[0]?.id ?? await createShow();
  const tickets = await request.get(`/api/v1/org/showtimes/${showId}/ticket-types`, { headers });
  await expect(tickets).toBeOK();
  if ((await tickets.json()).length) return;
  await post(request, organizer, `showtimes/${showId}/ticket-types`, {
    ...sales, name: "Phổ thông", description: "", price: 250_000, totalQty: 120, maxPerOrder: 4,
  });

  async function createShow() {
    const show = await post(request, organizer, `events/${id}/showtimes`, {
      ...sales, startsAt: inDays(11), endsAt: inDays(11.125),
      venue: { name: "Nhà hát Thành phố", address: "7 Công trường Lam Sơn", city: "TP. Hồ Chí Minh" },
      queueEnabled: false,
    });
    const created = await show.json() as { id: string };
    return created.id;
  }
}

export async function ensureReviewQueues(page: Page, request: APIRequestContext, admin: string, organizer: string) {
  async function isEmpty(path: string) {
    const response = await request.get(`/api/v1/admin/${path}`, { headers: bearer(admin) });
    await expect(response).toBeOK();
    return (await response.json()).length === 0;
  }

  const [needsEvent, needsOrganizer] = await Promise.all([
    isEmpty("events?status=review"), isEmpty("organizers?status=pending"),
  ]);
  if (needsEvent) {
    const event = await post(request, organizer, "events", {
      title: "Đêm Acoustic Mùa Đông", category: "Nhạc sống",
      description: "Đêm nhạc acoustic cùng các nghệ sĩ độc lập.",
    });
    const { id } = await event.json() as { id: string };
    await ensureShowtime(request, organizer, id);
    await post(request, organizer, `events/${id}/submit`);
  }
  if (needsOrganizer) {
    const setup = await page.context().browser()!.newContext({ baseURL: new URL(page.url()).origin });
    try {
      const buyer = await signInForScreens(await setup.newPage(), request);
      await post(request, buyer, "organizers", { name: "Saigon Sound Collective" });
    } finally {
      await setup.close();
    }
  }
}
