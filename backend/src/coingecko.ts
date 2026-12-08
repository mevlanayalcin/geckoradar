const CG_BASE = "https://pro-api.coingecko.com/api/v3";

interface CacheEntry<T> {
  expiresAt: number;
  value: T;
}

const cache = new Map<string, CacheEntry<unknown>>();

function getApiKey(): string {
  const key = (process.env.COINGECKO_API_KEY || "").trim();
  if (!key) {
    throw new Error("COINGECKO_API_KEY is missing in server environment");
  }
  return key;
}

export async function cgGet<T>(path: string, ttlMs = 30_000): Promise<T> {
  const now = Date.now();
  const hit = cache.get(path);
  if (hit && hit.expiresAt > now) {
    return hit.value as T;
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 12_000);
  try {
    const res = await fetch(`${CG_BASE}${path}`, {
      headers: {
        "x-cg-pro-api-key": getApiKey(),
        accept: "application/json",
      },
      signal: controller.signal,
    });
    if (!res.ok) {
      const snippet = (await res.text().catch(() => "")).slice(0, 200);
      throw new Error(`CoinGecko ${res.status} on ${path}: ${snippet}`);
    }
    const data = (await res.json()) as T;
    if (ttlMs > 0) {
      cache.set(path, { expiresAt: now + ttlMs, value: data });
    }
    return data;
  } finally {
    clearTimeout(timer);
  }
}

export function extractMintFromRelationship(relId: string | undefined | null): string {
  if (!relId) return "";
  return relId.startsWith("solana_") ? relId.slice("solana_".length) : relId;
}

export function num(v: unknown, fallback = 0): number {
  if (typeof v === "number" && Number.isFinite(v)) return v;
  if (typeof v === "string") {
    const parsed = Number(v);
    if (Number.isFinite(parsed)) return parsed;
  }
  return fallback;
}

export function nullableNum(v: unknown): number | null {
  if (v === null || v === undefined || v === "") return null;
  const parsed = Number(v);
  return Number.isFinite(parsed) ? parsed : null;
}

export function poolAgeHours(createdAtIso: string | undefined | null): number | null {
  if (!createdAtIso) return null;
  const ts = Date.parse(createdAtIso);
  if (!Number.isFinite(ts)) return null;
  return Math.max(0, (Date.now() - ts) / 3_600_000);
}
