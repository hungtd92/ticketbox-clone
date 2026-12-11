import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { queueEntry } from "./storage";
import { WaitingRoom } from "./waiting-room";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), replace: vi.fn() }));
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace: mocks.replace }) }));
vi.mock("../../lib/api", () => ({ api: { GET: mocks.get, POST: mocks.post } }));
vi.mock("../checkout/queries", () => ({
  authorization: (token: string) => ({ Authorization: `Bearer ${token}` }),
  useBuyerSession: () => ({ data: { user: { id: "buyer" }, accessToken: "access" } }),
  useShowtimeEvent: () => ({ data: { slug: "event", showtimes: [] } }),
}));

const waiting = { state: "waiting", position: 1284, ahead: 1283, etaSeconds: 365 };
const admitted = {
  state: "admitted", position: 0, ahead: 0, etaSeconds: 0,
  queueToken: "queue-token", tokenExpiresAt: "2099-01-01T00:00:00Z",
};

function mount() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><WaitingRoom showtimeId="show" /></QueryClientProvider>);
}

async function joinQueue() {
  const captcha = await screen.findByRole("checkbox", { name: "Xác minh (dev)" });
  const button = screen.getByRole<HTMLButtonElement>("button", { name: "Vào hàng đợi" });
  expect(button.disabled).toBe(true);
  fireEvent.click(captcha);
  fireEvent.click(button);
}

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubEnv("NEXT_PUBLIC_TURNSTILE_MODE", "fake");
  sessionStorage.clear();
  mocks.get.mockImplementation(async (path: string) => path.endsWith("/availability")
    ? { data: { items: [{ maxPerOrder: 4 }] }, response: { status: 200 } }
    : { data: waiting, response: { status: 200 } });
  mocks.post.mockResolvedValue({ data: { queueId: "entry" } });
});

afterEach(() => {
  cleanup();
  vi.unstubAllEnvs();
  vi.useRealTimers();
});

test.each(["development", "production"])("shows queue stats and dev admit visibility in %s", async (environment) => {
  vi.stubEnv("NODE_ENV", environment);
  mount();
  await joinQueue();
  await screen.findByText("Vị trí của bạn");
  expect(screen.getByText("#1.284")).toBeTruthy();
  expect(screen.getByText("1.283")).toBeTruthy();
  expect(screen.getByText("~7 phút")).toBeTruthy();
  expect(screen.getByRole("progressbar")).toBeTruthy();
  expect(Boolean(screen.queryByRole("button", { name: "Mô phỏng: đến lượt" })))
    .toBe(environment === "development");
});

test("admission submits the saved selection with the queue token and opens checkout", async () => {
  queueEntry("buyer", "show").setId("entry");
  queueEntry("buyer", "show").setSelection({ key: "hold-key", items: [{ ticketTypeId: "ticket", qty: 1 }] });
  mocks.get.mockResolvedValue({ data: { ...admitted, items: [] }, response: { status: 200 } });
  mocks.post.mockResolvedValue({ data: { holdId: "hold" } });
  mount();
  await waitFor(() => expect(mocks.replace).toHaveBeenCalledWith("/checkout/hold"));
  expect(mocks.post).toHaveBeenCalledExactlyOnceWith("/api/v1/holds", expect.objectContaining({
    params: { header: { "Idempotency-Key": "hold-key", "X-Queue-Token": "queue-token" } },
  }));
});

test("E7 restarts the queue after a hold rejects the admission", async () => {
  queueEntry("buyer", "show").setId("entry");
  queueEntry("buyer", "show").setSelection({ key: "hold-key", items: [{ ticketTypeId: "ticket", qty: 1 }] });
  mocks.get.mockImplementation(async (path: string, options: { params: { path: { queueId?: string } } }) => ({
    data: path.endsWith("/availability") ? { items: [] }
      : options.params.path.queueId === "entry" ? admitted : waiting,
    response: { status: 200 },
  }));
  mocks.post.mockImplementation(async (path: string) => path === "/api/v1/holds"
    ? { error: { code: "queue_token_invalid" } } : { data: { queueId: "new-entry" } });
  mount();
  await joinQueue();
  await screen.findByText("#1.284");
  expect(queueEntry("buyer", "show").id()).toBe("new-entry");
  expect(queueEntry("buyer", "show").token()).toBeUndefined();
  expect(mocks.replace).not.toHaveBeenCalled();
});

test("returns to the selected showtime after admission without a ticket selection", async () => {
  mocks.get.mockImplementation(async (path: string) => path.endsWith("/availability")
    ? { data: { items: [] }, response: { status: 200 } }
    : { data: admitted, response: { status: 200 } });
  mount();
  await joinQueue();
  await waitFor(() => expect(mocks.replace).toHaveBeenCalledWith("/events/event?showtime=show"));
  expect(queueEntry("buyer", "show").token()).toBe("queue-token");
  expect(mocks.post).toHaveBeenCalledTimes(1);
});

test("delays queue polling until Retry-After without displaying an error", async () => {
  vi.useFakeTimers();
  queueEntry("buyer", "show").setId("entry");
  let polls = 0;
  mocks.get.mockImplementation(async (path: string) => {
    if (path.endsWith("/availability")) return { data: { items: [] }, response: { status: 200 } };
    if (++polls === 2) return { response: { status: 429, headers: new Headers({ "Retry-After": "10" }) } };
    return { data: waiting, response: { status: 200 } };
  });
  mount();
  await act(async () => vi.advanceTimersByTimeAsync(50));
  expect(polls).toBe(1);
  await act(async () => vi.advanceTimersByTimeAsync(3100));
  expect(polls).toBe(2);
  expect(screen.queryByRole("alert")).toBeNull();
  expect(screen.getByText("#1.284")).toBeTruthy();
  await act(async () => vi.advanceTimersByTimeAsync(9000));
  expect(polls).toBe(2);
  await act(async () => vi.advanceTimersByTimeAsync(1000));
  expect(polls).toBe(3);
});

test("rejoins after queue_not_found with a fresh Turnstile token and displays the recovery notice", async () => {
  queueEntry("buyer", "show").setId("lost-entry");
  mocks.get.mockImplementation(async (path: string, options: { params: { path: { queueId?: string } } }) => {
    if (path.endsWith("/availability")) return { data: { items: [] }, response: { status: 200 } };
    return options.params.path.queueId === "lost-entry"
      ? { error: { code: "queue_not_found" }, response: { status: 404 } }
      : { data: waiting, response: { status: 200 } };
  });
  mocks.post.mockResolvedValue({ data: { queueId: "rejoined" } });

  mount();
  const captcha = await screen.findByRole("checkbox", { name: "Xác minh (dev)" });
  expect(mocks.post).not.toHaveBeenCalled();
  fireEvent.click(captcha);
  await screen.findByText("Phòng chờ vừa khởi động lại, bạn đã được xếp lại hàng");
  await screen.findByText("#1.284");
  expect(queueEntry("buyer", "show").id()).toBe("rejoined");
  expect(mocks.post).toHaveBeenCalledExactlyOnceWith("/api/v1/showtimes/{showtimeId}/queue/join",
    expect.objectContaining({
      params: expect.objectContaining({ header: expect.objectContaining({ "X-Turnstile-Token": "dev-pass" }) }),
    }));
});
