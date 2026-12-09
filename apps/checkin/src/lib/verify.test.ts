import { getPublicKeyAsync, signAsync } from "@noble/ed25519";
import { describe, expect, it } from "vitest";
import { verifyTicket } from "./verify";

const privateKey = new Uint8Array(32).fill(1);
const tid = "019b76da-a800-7000-8000-000000000001";
const sid = "019b76da-a800-7000-8000-000000000002";
const claims = { tid, sid, v: 1 };
const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString("base64url");
const kid = "test-key";

async function signed(alg = "EdDSA", keyId = kid, key = privateKey) {
  const input = `${encode({ alg, kid: keyId })}.${encode(claims)}`;
  const signature = await signAsync(new TextEncoder().encode(input), key);
  return `${input}.${Buffer.from(signature).toString("base64url")}`;
}

describe("offline Ed25519 verification", async () => {
  const key = { kid, alg: "EdDSA" as const, publicKey: Buffer.from(await getPublicKeyAsync(privateKey)).toString("base64url") };

  it("accepts an issued QR", async () => {
    expect(await verifyTicket(await signed(), key)).toEqual(claims);
  });

  it("E9 rejects a modified payload", async () => {
    const [header, , signature] = (await signed()).split(".");
    expect(await verifyTicket(`${header}.${encode({ ...claims, v: 2 })}.${signature}`, key)).toBeNull();
  });

  it("E9 rejects a modified signature", async () => {
    const segments = (await signed()).split(".");
    const signature = segments[2];
    segments[2] = (signature[0] === "A" ? "B" : "A") + signature.slice(1);
    expect(await verifyTicket(segments.join("."), key)).toBeNull();
  });

  it("rejects a different signing key", async () => {
    expect(await verifyTicket(await signed("EdDSA", kid, new Uint8Array(32).fill(2)), key)).toBeNull();
  });

  it("rejects alg none", async () => {
    expect(await verifyTicket(await signed("none"), key)).toBeNull();
  });

  it("rejects an unknown kid", async () => {
    expect(await verifyTicket(await signed("EdDSA", "other"), key)).toBeNull();
  });
});
