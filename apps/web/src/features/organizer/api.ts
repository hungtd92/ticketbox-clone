import { api } from "../../lib/api";
import { ApiProblem } from "../../lib/problem";

const authorization = (token: string) => ({ Authorization: `Bearer ${token}` });
const key = () => ({ "Idempotency-Key": crypto.randomUUID() });
const eventPath = "/api/v1/org/events/{id}";
const showtimePath = "/api/v1/org/showtimes/{id}";
const showtimeListPath = "/api/v1/org/events/{id}/showtimes";
const eventsPath = "/api/v1/org/events";
const organizersPath = "/api/v1/org/organizers";

export type TicketTypeInput = {
  name: string;
  description: string;
  price: number;
  totalQty: number;
  maxPerOrder: number;
  saleStartsAt: string;
  saleEndsAt: string;
};

export type EventInput = { title: string; category: string; description: string };
export type ShowtimeInput = {
  venue: { name: string; address: string; city: string };
  startsAt: string;
  endsAt: string;
  saleStartsAt: string;
  saleEndsAt: string;
  queueEnabled: boolean;
};

function dataOrError<T>({ data, error }: { data?: T; error?: { code?: string } }): T {
  if (data === undefined) throw new ApiProblem(error);
  return data;
}

export function organizerApi(token: string) {
  const headers = authorization(token);
  const params = (id: string) => ({ path: { id } });
  const command = (id: string) => ({ ...params(id), header: key() });
  return {
    async profile() {
      const result = await api.GET("/api/v1/org/organizers/me", { headers });
      return result.response.status === 404 ? null : dataOrError(result);
    },
    async register(name: string) {
      return dataOrError(await api.POST(organizersPath, { headers, params: { header: key() }, body: { name } }));
    },
    async events() {
      return dataOrError(await api.GET(eventsPath, { headers }));
    },
    async event(id: string) {
      return dataOrError(await api.GET(eventPath, { headers, params: params(id) }));
    },
    async createEvent(body: EventInput) {
      return dataOrError(await api.POST(eventsPath, { headers, params: { header: key() }, body }));
    },
    async updateEvent(id: string, body: EventInput) {
      return dataOrError(await api.PATCH(eventPath, { headers, params: params(id), body }));
    },
    async deleteEvent(id: string) {
      const result = await api.DELETE(eventPath, { headers, params: params(id) });
      if (!result.response.ok) throw new ApiProblem(result.error);
    },
    async submit(id: string) {
      return dataOrError(await api.POST("/api/v1/org/events/{id}/submit", { headers, params: command(id) }));
    },
    async cover(id: string, file: File) {
      if (file.size > 5 * 1024 * 1024) throw new ApiProblem({ code: "upload_invalid" });
      return dataOrError(await api.POST("/api/v1/org/events/{id}/cover", {
        headers, params: command(id), body: { file: file.name },
        bodySerializer: () => {
          const form = new FormData();
          form.set("file", file);
          return form;
        },
      }));
    },
    async stats(id: string, cursor?: string) {
      return dataOrError(await api.GET("/api/v1/org/showtimes/{id}/stats", {
        headers, params: { ...params(id), query: { cursor } },
      }));
    },
    async ticketTypes(id: string) {
      return dataOrError(await api.GET("/api/v1/org/showtimes/{id}/ticket-types", { headers, params: params(id) }));
    },
    async createTicketType(id: string, body: TicketTypeInput, requestId: string) {
      return dataOrError(await api.POST("/api/v1/org/showtimes/{id}/ticket-types", {
        headers, params: { ...params(id), header: { "Idempotency-Key": requestId } }, body,
      }));
    },
    async updateTicketType(id: string, body: Partial<TicketTypeInput>) {
      return dataOrError(await api.PATCH("/api/v1/org/ticket-types/{id}", { headers, params: params(id), body }));
    },
    async deleteTicketType(id: string) {
      const result = await api.DELETE("/api/v1/org/ticket-types/{id}", { headers, params: params(id) });
      if (!result.response.ok) throw new ApiProblem(result.error);
    },
    async showtimes(id: string) {
      return dataOrError(await api.GET(showtimeListPath, { headers, params: params(id) }));
    },
    async createShowtime(id: string, body: ShowtimeInput) {
      return dataOrError(await api.POST(showtimeListPath, { headers, params: command(id), body }));
    },
    async updateShowtime(id: string, body: ShowtimeInput) {
      return dataOrError(await api.PATCH(showtimePath, { headers, params: params(id), body }));
    },
    async deleteShowtime(id: string) {
      const result = await api.DELETE(showtimePath, { headers, params: params(id) });
      if (!result.response.ok) throw new ApiProblem(result.error);
    },
  };
}

export type OrganizerApi = ReturnType<typeof organizerApi>;
export type Event = Awaited<ReturnType<OrganizerApi["event"]>>;
export type Showtime = Awaited<ReturnType<OrganizerApi["createShowtime"]>>;

export type TicketType = Awaited<ReturnType<OrganizerApi["createTicketType"]>>;
