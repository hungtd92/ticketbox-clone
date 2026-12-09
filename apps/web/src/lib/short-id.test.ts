import { expect, it } from "vitest";
import { shortId } from "./short-id";

it("dùng sáu ký tự hex cuối để phân biệt hai UUIDv7 cùng mili-giây", () => {
  const first = "019b76da-a800-7000-8000-000000abc123";
  const second = "019b76da-a800-7000-8000-000000def456";

  expect(shortId("ORD", first)).toBe("ORD-ABC123");
  expect(shortId("ORD", second)).toBe("ORD-DEF456");
});
