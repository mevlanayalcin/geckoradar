import fs from "node:fs";
import path from "node:path";
import http from "node:http";
import { cgGet, extractMintFromRelationship, nullableNum, num, poolAgeHours } from "./coingecko.js";
import {
  AAPLX_MINT,
  BONK_MINT,
  COINGECKO_ATTRIBUTION,
  evaluateAlertRules,
  JUP_MINT,
  MSTRX_MINT,
  NVDAX_MINT,
  parseScanInput,
  scoreTokenXRay,
  SKR_MINT,
  SOL_MINT,
  SPYX_MINT,
  TSLAX_MINT,
  type AlertRuleInput,
  type TokenLiveMetrics,
} from "./radar.js";
import {
  buildUnsignedMemoTransaction,
  inspectSeekerWalletOnChain,
  inspectSolanaMintOnChain,
} from "./solana.js";

// Load .env.local automatically when started via node/tsx
const envFile = path.join(process.cwd(), ".env.local");
if (fs.existsSync(envFile)) {
  for (const line of fs.readFileSync(envFile, "utf8").split("\n")) {
    const t = line.trim();
    if (!t || t.startsWith("#") || !t.includes("=")) continue;
    const idx = t.indexOf("=");
    const k = t.slice(0, idx).trim();
    const v = t.slice(idx + 1).trim();
    if (k && !process.env[k]) process.env[k] = v;
  }
}

const HOST = process.env.HOST || "127.0.0.1";
const PORT = Number(process.env.PORT || 3104);

interface PoolData {
  id: string;
  attributes: {
    name?: string;
    address?: string;
    base_token_price_usd?: string;
    reserve_in_usd?: string;
    volume_usd?: { h24?: string };
    price_change_percentage?: { h24?: string; h1?: string };
    transactions?: { h24?: { buys?: number; sells?: number } };
    pool_created_at?: string;
  };
  relationships?: {
    base_token?: { data?: { id?: string } };
    dex?: { data?: { id?: string } };
  };
}

interface TokenMultiItem {
  id: string;
  attributes: {
    address: string;
    name: string;
    symbol: string;
    image_url?: string | null;
    price_usd?: string | null;
    fdv_usd?: string | null;
    market_cap_usd?: string | null;
    total_reserve_in_usd?: string | null;
    volume_usd?: { h24?: string | null };
  };
}

function sendJson(res: http.ServerResponse, status: number, body: unknown) {
  const payload = JSON.stringify(body);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type",
  });
  res.end(payload);
}

async function readJsonBody<T>(req: http.IncomingMessage): Promise<T> {
  const chunks: Buffer[] = [];
  for await (const c of req) {
    chunks.push(typeof c === "string" ? Buffer.from(c) : c);
    if (chunks.reduce((a, b) => a + b.length, 0) > 256_000) {
      throw new Error("Payload too large");
    }
  }
  return JSON.parse(Buffer.concat(chunks).toString("utf8") || "{}") as T;
}

function mapPoolSummary(p: PoolData) {
  const a = p.attributes || {};
  const mint = extractMintFromRelationship(p.relationships?.base_token?.data?.id);
  const dex = p.relationships?.dex?.data?.id || "solana-dex";
  const liq = num(a.reserve_in_usd);
  const vol = num(a.volume_usd?.h24);
  const change24h = nullableNum(a.price_change_percentage?.h24);
  const buys = a.transactions?.h24?.buys ?? 0;
  const sells = a.transactions?.h24?.sells ?? 0;
  const ageH = poolAgeHours(a.pool_created_at);
  const risk = scoreTokenXRay({
    liquidityUsd: liq,
    volume24hUsd: vol,
    ageHours: ageH,
    mintAuthorityRevoked: null,
    freezeAuthorityRevoked: null,
    top10HolderPct: null,
    gtScore: null,
    buys24h: buys,
    sells24h: sells,
    change24hPct: change24h,
  });

  const rawName = a.name || "TOKEN / SOL";
  const symbol = rawName.split("/")[0]?.trim() || rawName;
  return {
    symbol,
    pairName: rawName,
    mint,
    poolAddress: a.address || "",
    dex,
    priceUsd: num(a.base_token_price_usd),
    change24hPct: change24h ?? 0,
    liquidityUsd: liq,
    volume24hUsd: vol,
    ageHours: ageH !== null ? Number(ageH.toFixed(1)) : null,
    buys24h: buys,
    sells24h: sells,
    verdict: risk.verdict,
    score: risk.score,
  };
}

async function handleRadar() {
  const featuredMints = [SOL_MINT, SKR_MINT, JUP_MINT, BONK_MINT, NVDAX_MINT, TSLAX_MINT, AAPLX_MINT, SPYX_MINT, MSTRX_MINT];
  const [simpleSol, multiRes, trendingRes, newRes] = await Promise.all([
    cgGet<Record<string, { usd?: number; usd_24h_change?: number }>>(
      "/simple/price?ids=solana,jupiter-exchange-solana,bonk&vs_currencies=usd&include_24hr_change=true",
      20_000
    ),
    cgGet<{ data?: TokenMultiItem[] }>(
      `/onchain/networks/solana/tokens/multi/${featuredMints.join(",")}`,
      25_000
    ),
    cgGet<{ data?: PoolData[] }>(
      "/onchain/networks/solana/trending_pools?page=1",
      30_000
    ),
    cgGet<{ data?: PoolData[] }>(
      "/onchain/networks/solana/new_pools?page=1",
      30_000
    ),
  ]);

  const byMint = new Map<string, TokenMultiItem["attributes"]>();
  for (const item of multiRes.data || []) {
    byMint.set(item.attributes.address, item.attributes);
  }

  const skrAttr = byMint.get(SKR_MINT);
  const solUsd = simpleSol.solana?.usd ?? num(byMint.get(SOL_MINT)?.price_usd);
  const sol24h = simpleSol.solana?.usd_24h_change ?? 0;

  const rwaMints = [
    { mint: NVDAX_MINT, symbol: "NVDAx", label: "NVIDIA Tokenized Stock" },
    { mint: TSLAX_MINT, symbol: "TSLAx", label: "Tesla Tokenized Stock" },
    { mint: AAPLX_MINT, symbol: "AAPLx", label: "Apple Tokenized Stock" },
    { mint: SPYX_MINT, symbol: "SPYx", label: "S&P 500 Tokenized ETF" },
    { mint: MSTRX_MINT, symbol: "MSTRx", label: "Strategy Tokenized Stock" },
  ];

  const rwaStocks = rwaMints
    .map((item) => {
      const a = byMint.get(item.mint);
      if (!a) return null;
      return {
        symbol: a.symbol || item.symbol,
        name: a.name || item.label,
        mint: item.mint,
        priceUsd: num(a.price_usd),
        liquidityUsd: num(a.total_reserve_in_usd),
        volume24hUsd: num(a.volume_usd?.h24),
        imageUrl: a.image_url || null,
      };
    })
    .filter((x): x is NonNullable<typeof x> => x !== null && x.priceUsd > 0);

  const seenTrending = new Set<string>();
  const trending = (trendingRes.data || [])
    .map(mapPoolSummary)
    .filter((p) => {
      if (!p.mint || seenTrending.has(p.mint)) return false;
      seenTrending.add(p.mint);
      return p.priceUsd > 0;
    })
    .slice(0, 10);

  const seenNew = new Set<string>();
  const newLaunches = (newRes.data || [])
    .map(mapPoolSummary)
    .filter((p) => {
      if (!p.mint || seenNew.has(p.mint)) return false;
      seenNew.add(p.mint);
      return p.priceUsd > 0;
    })
    .slice(0, 8);

  return {
    updatedAtUtc: new Date().toISOString(),
    attribution: COINGECKO_ATTRIBUTION,
    endpointsUsed: [
      "/simple/price",
      "/onchain/networks/solana/tokens/multi/{addresses}",
      "/onchain/networks/solana/trending_pools",
      "/onchain/networks/solana/new_pools",
    ],
    sol: {
      mint: SOL_MINT,
      symbol: "SOL",
      priceUsd: Number(solUsd.toFixed(2)),
      change24hPct: Number(sol24h.toFixed(2)),
    },
    skr: {
      mint: SKR_MINT,
      symbol: skrAttr?.symbol || "SKR",
      name: skrAttr?.name || "Seeker",
      priceUsd: num(skrAttr?.price_usd),
      liquidityUsd: num(skrAttr?.total_reserve_in_usd),
      volume24hUsd: num(skrAttr?.volume_usd?.h24),
      fdvUsd: num(skrAttr?.fdv_usd),
    },
    trending,
    newLaunches,
    rwaStocks,
  };
}

async function handleXRay(rawInput: string) {
  const parsed = parseScanInput(rawInput);
  let mint = parsed.mint;

  if (!mint && parsed.query) {
    const search = await cgGet<{ data?: PoolData[] }>(
      `/onchain/search/pools?query=${encodeURIComponent(parsed.query)}&network=solana`,
      30_000
    );
    const first = search.data?.[0];
    mint = extractMintFromRelationship(first?.relationships?.base_token?.data?.id) || null;
  }

  if (!mint) {
    return {
      ok: false,
      error: "Could not resolve a Solana token mint from input.",
      parsed,
    };
  }

  const [infoRes, poolsRes, onChain] = await Promise.all([
    cgGet<{
      data?: {
        attributes?: {
          address?: string;
          name?: string;
          symbol?: string;
          image_url?: string | null;
          gt_score?: number | null;
          websites?: string[];
          twitter_handle?: string | null;
          holders?: { count?: number; distribution_percentage?: { top_10?: string } };
        };
      };
    }>(`/onchain/networks/solana/tokens/${mint}/info`, 60_000).catch(() => null),
    cgGet<{ data?: PoolData[] }>(
      `/onchain/networks/solana/tokens/${mint}/pools?page=1`,
      25_000
    ).catch(() => ({ data: [] as PoolData[] })),
    inspectSolanaMintOnChain(mint),
  ]);

  const pools = poolsRes?.data || [];
  const topPoolRaw = pools[0];
  const topPool = topPoolRaw ? mapPoolSummary(topPoolRaw) : null;

  let sparkline: number[] = [];
  let recentTrades: Array<{ side: string; usdValue: number; timestamp: string }> = [];

  if (topPool?.poolAddress) {
    const [ohlcvRes, tradesRes] = await Promise.all([
      cgGet<{ data?: { attributes?: { ohlcv_list?: number[][] } } }>(
        `/onchain/networks/solana/pools/${topPool.poolAddress}/ohlcv/hour?aggregate=1&limit=24`,
        45_000
      ).catch(() => null),
      cgGet<{
        data?: Array<{
          attributes?: { kind?: string; volume_in_usd?: string; block_timestamp?: string };
        }>;
      }>(`/onchain/networks/solana/pools/${topPool.poolAddress}/trades?trade_volume_in_usd_greater_than=10`, 20_000).catch(() => null),
    ]);

    const candles = ohlcvRes?.data?.attributes?.ohlcv_list || [];
    sparkline = candles
      .slice()
      .reverse()
      .map((c) => Number(c[4]))
      .filter((v) => Number.isFinite(v) && v > 0);

    recentTrades = (tradesRes?.data || [])
      .slice(0, 6)
      .map((t) => ({
        side: (t.attributes?.kind || "buy").toUpperCase(),
        usdValue: Number(num(t.attributes?.volume_in_usd).toFixed(2)),
        timestamp: t.attributes?.block_timestamp || "",
      }));
  }

  const infoAttr = infoRes?.data?.attributes;
  const cgTop10 = nullableNum(infoAttr?.holders?.distribution_percentage?.top_10);
  const top10HolderPct = onChain.top10HolderPct ?? cgTop10;
  const gtScore = nullableNum(infoAttr?.gt_score);

  const verdict = scoreTokenXRay({
    liquidityUsd: topPool?.liquidityUsd ?? 0,
    volume24hUsd: topPool?.volume24hUsd ?? 0,
    ageHours: topPool?.ageHours ?? null,
    mintAuthorityRevoked: onChain.mintAuthorityRevoked,
    freezeAuthorityRevoked: onChain.freezeAuthorityRevoked,
    top10HolderPct,
    gtScore,
    buys24h: topPool?.buys24h ?? 0,
    sells24h: topPool?.sells24h ?? 0,
    change24hPct: topPool?.change24hPct ?? null,
  });

  return {
    ok: true,
    updatedAtUtc: new Date().toISOString(),
    attribution: COINGECKO_ATTRIBUTION,
    sourceKind: parsed.sourceKind,
    mint,
    symbol: infoAttr?.symbol || topPool?.symbol || mint.slice(0, 6),
    name: infoAttr?.name || topPool?.pairName || "Solana Token",
    imageUrl: infoAttr?.image_url || null,
    priceUsd: topPool?.priceUsd ?? 0,
    change24hPct: topPool?.change24hPct ?? 0,
    topPool: topPool
      ? {
          address: topPool.poolAddress,
          dex: topPool.dex,
          pairName: topPool.pairName,
          liquidityUsd: topPool.liquidityUsd,
          volume24hUsd: topPool.volume24hUsd,
          ageHours: topPool.ageHours,
          buys24h: topPool.buys24h,
          sells24h: topPool.sells24h,
        }
      : null,
    security: {
      mintAuthorityRevoked: onChain.mintAuthorityRevoked,
      freezeAuthorityRevoked: onChain.freezeAuthorityRevoked,
      top10HolderPct,
      gtScore,
      holderCount: infoAttr?.holders?.count ?? null,
      hasWebsite: Boolean(infoAttr?.websites?.length),
      hasTwitter: Boolean(infoAttr?.twitter_handle),
      buyPressurePct: verdict.buyPressurePct,
    },
    verdict: verdict.verdict,
    score: verdict.score,
    reasons: verdict.reasons,
    sparkline,
    recentTrades,
    nfcUri: `geckoradar://token/${mint}`,
  };
}

async function handleWallet(address: string) {
  const [onChain, cgBalances, skrMulti, solSimple] = await Promise.all([
    inspectSeekerWalletOnChain(address),
    cgGet<{
      balances?: Array<{
        address?: string;
        symbol?: string;
        name?: string;
        balance?: string;
        value_usd?: string;
        price_usd?: string;
        price_change_24h?: number;
      }>;
    }>(`/onchain/wallets/${address}/balances?networks=solana`, 30_000).catch(() => ({ balances: [] })),
    cgGet<{ data?: TokenMultiItem[] }>(`/onchain/networks/solana/tokens/multi/${SKR_MINT}`, 30_000).catch(() => ({ data: [] })),
    cgGet<Record<string, { usd?: number; usd_24h_change?: number }>>(
      "/simple/price?ids=solana&vs_currencies=usd&include_24hr_change=true",
      20_000
    ).catch(() => ({ solana: { usd: 0, usd_24h_change: 0 } })),
  ]);

  const skrPrice = num(skrMulti.data?.[0]?.attributes?.price_usd);
  const solPrice = solSimple.solana?.usd ?? 0;
  const sol24h = solSimple.solana?.usd_24h_change ?? 0;

  const holdings = (cgBalances.balances || [])
    .map((b) => ({
      mint: b.address || "",
      symbol: (b.symbol || "SPL").toUpperCase(),
      name: b.name || b.symbol || "Solana Token",
      balance: num(b.balance),
      priceUsd: num(b.price_usd),
      valueUsd: num(b.value_usd),
      change24hPct: num(b.price_change_24h),
    }))
    .filter((h) => h.valueUsd >= 0.01)
    .sort((a, b) => b.valueUsd - a.valueUsd)
    .slice(0, 12);

  // Ensure native SOL is always represented cleanly even on fresh Devnet/Fake Wallet addresses
  if (!holdings.some((h) => h.symbol === "SOL") && onChain.solBalance > 0) {
    holdings.unshift({
      mint: SOL_MINT,
      symbol: "SOL",
      name: "Solana",
      balance: onChain.solBalance,
      priceUsd: solPrice,
      valueUsd: Number((onChain.solBalance * solPrice).toFixed(2)),
      change24hPct: Number(sol24h.toFixed(2)),
    });
  }

  const totalUsd = holdings.reduce((acc, h) => acc + h.valueUsd, 0);
  const topMover = holdings
    .slice()
    .sort((a, b) => Math.abs(b.change24hPct) - Math.abs(a.change24hPct))[0] || null;

  const isSeekerPro = onChain.hasSeekerGenesisToken || onChain.skrBalance > 0;

  return {
    ok: true,
    updatedAtUtc: new Date().toISOString(),
    attribution: COINGECKO_ATTRIBUTION,
    address,
    totalUsd: Number(totalUsd.toFixed(2)),
    solBalance: onChain.solBalance,
    solPriceUsd: Number(solPrice.toFixed(2)),
    seekerStatus: {
      hasSeekerGenesisToken: onChain.hasSeekerGenesisToken,
      sgtMintDetected: onChain.sgtMintDetected,
      skrMint: SKR_MINT,
      skrBalance: onChain.skrBalance,
      skrPriceUsd: skrPrice,
      skrUsdValue: Number((onChain.skrBalance * skrPrice).toFixed(2)),
      tier: isSeekerPro ? "SEEKER_PRO" : "STANDARD",
      maxAlertRules: isSeekerPro ? 25 : 5,
      pollIntervalMinutes: isSeekerPro ? 15 : 30,
    },
    topMover,
    holdings,
  };
}

async function handleAlertsCheck(rules: AlertRuleInput[]) {
  const cleanRules = (rules || []).filter((r) => r && r.mint && Number.isFinite(r.threshold)).slice(0, 25);
  const mints = Array.from(new Set(cleanRules.map((r) => r.mint)));
  const metricsByMint: Record<string, TokenLiveMetrics> = {};

  if (mints.length > 0) {
    const res = await cgGet<{ data?: TokenMultiItem[] }>(
      `/onchain/networks/solana/tokens/multi/${mints.join(",")}`,
      15_000
    );
    for (const item of res.data || []) {
      const a = item.attributes;
      metricsByMint[a.address] = {
        mint: a.address,
        priceUsd: num(a.price_usd),
        liquidityUsd: num(a.total_reserve_in_usd),
        change24hPct: null,
      };
    }
  }

  const evaluations = evaluateAlertRules(cleanRules, metricsByMint);
  const triggered = evaluations.filter((e) => e.triggered);
  return {
    ok: true,
    checkedAtUtc: new Date().toISOString(),
    attribution: COINGECKO_ATTRIBUTION,
    evaluatedCount: evaluations.length,
    triggeredCount: triggered.length,
    triggered,
    evaluations,
  };
}

async function handleWidget(address: string | null) {
  const [simple, skrRes, wallet] = await Promise.all([
    cgGet<Record<string, { usd?: number; usd_24h_change?: number }>>(
      "/simple/price?ids=solana,jupiter-exchange-solana&vs_currencies=usd&include_24hr_change=true",
      20_000
    ),
    cgGet<{ data?: TokenMultiItem[] }>(`/onchain/networks/solana/tokens/multi/${SKR_MINT},${NVDAX_MINT}`, 25_000),
    address ? handleWallet(address).catch(() => null) : Promise.resolve(null),
  ]);

  const byMint = new Map<string, TokenMultiItem["attributes"]>();
  for (const item of skrRes.data || []) byMint.set(item.attributes.address, item.attributes);

  return {
    updatedAtUtc: new Date().toISOString(),
    attribution: "Powered by CoinGecko API",
    solUsd: Number((simple.solana?.usd ?? 0).toFixed(2)),
    sol24hPct: Number((simple.solana?.usd_24h_change ?? 0).toFixed(2)),
    jupUsd: Number((simple["jupiter-exchange-solana"]?.usd ?? 0).toFixed(4)),
    skrUsd: num(byMint.get(SKR_MINT)?.price_usd),
    nvdaxUsd: num(byMint.get(NVDAX_MINT)?.price_usd),
    walletTotalUsd: wallet ? wallet.totalUsd : null,
    walletTier: wallet ? wallet.seekerStatus.tier : null,
  };
}

const FAVICON_SVG = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"><rect width="64" height="64" rx="16" fill="#0B0F14"/><circle cx="32" cy="32" r="22" fill="none" stroke="#14F195" stroke-width="3" stroke-opacity="0.35"/><circle cx="32" cy="32" r="13" fill="none" stroke="#9945FF" stroke-width="3" stroke-opacity="0.65"/><circle cx="32" cy="32" r="5" fill="#14F195"/><path d="M32 32 L48 16" stroke="#14F195" stroke-width="3.5" stroke-linecap="round"/></svg>`;

const server = http.createServer(async (req, res) => {
  try {
    const reqUrl = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
    if (req.method === "OPTIONS") {
      res.writeHead(204, {
        "Access-Control-Allow-Origin": "*",
        "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
        "Access-Control-Allow-Headers": "Content-Type",
      });
      res.end();
      return;
    }

    if (reqUrl.pathname === "/.well-known/assetlinks.json") {
      const sha256 = (process.env.ANDROID_CERT_SHA256 || "").trim();
      const fingerprints = sha256 ? sha256.split(",").map((s) => s.trim()).filter(Boolean) : [];
      sendJson(res, 200, [
        {
          relation: ["delegate_permission/common.handle_all_urls"],
          target: {
            namespace: "android_app",
            package_name: "com.geckoradar",
            sha256_cert_fingerprints: fingerprints,
          },
        },
      ]);
      return;
    }

    if (reqUrl.pathname === "/favicon.ico" || reqUrl.pathname === "/icon.svg") {
      res.writeHead(200, { "Content-Type": "image/svg+xml", "Cache-Control": "public, max-age=86400" });
      res.end(FAVICON_SVG);
      return;
    }

    if (reqUrl.pathname === "/") {
      res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
      res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>GeckoRadar — Solana Seeker Native App Backend</title><style>body{font-family:system-ui,-apple-system,sans-serif;background:#090C10;color:#E6EDF3;max-width:680px;margin:48px auto;padding:0 20px;line-height:1.55}code{background:#161B22;padding:2px 6px;border-radius:6px;color:#14F195}a{color:#14F195}.card{background:#11161D;border:1px solid #222B36;border-radius:14px;padding:18px;margin-top:16px}</style></head><body><h1>GeckoRadar — Zero-Leak CoinGecko Backend for Solana Seeker</h1><p>Native Kotlin + Jetpack Compose Android app built on the official <code>kotlin-compose-minimal</code> Seeker Connect template. All CoinGecko Analyst API requests stay strictly server-side here — zero API keys ship in the APK.</p><div class="card"><strong>Live API Endpoints</strong><ul><li><a href="/api/health">/api/health</a></li><li><a href="/api/radar">/api/radar</a> (SOL, $SKR, Trending Pools, New Launches, xStocks RWA)</li><li><a href="/api/xray?mint=${SKR_MINT}">/api/xray?mint=SKR</a> (Camera QR / NFC / Share Sheet Token X-Ray)</li><li><a href="/api/widget">/api/widget</a> (Android Home-Screen Widget Feed)</li><li><a href="/.well-known/assetlinks.json">/.well-known/assetlinks.json</a> (Digital Asset Links for Seeker Connect)</li></ul></div><p style="color:#8B949E;font-size:13px;margin-top:24px">${COINGECKO_ATTRIBUTION}.</p></body></html>`);
      return;
    }

    if (reqUrl.pathname === "/api/health") {
      const ping = await cgGet<{ gecko_says?: string }>("/ping", 60_000).catch(() => null);
      sendJson(res, 200, {
        ok: true,
        service: "geckoradar-backend",
        version: "1.0.0",
        coingeckoConnected: Boolean(ping?.gecko_says),
        attribution: COINGECKO_ATTRIBUTION,
        timestampUtc: new Date().toISOString(),
      });
      return;
    }

    if (reqUrl.pathname === "/api/radar") {
      sendJson(res, 200, await handleRadar());
      return;
    }

    if (reqUrl.pathname === "/api/xray") {
      const mintParam = reqUrl.searchParams.get("mint") || reqUrl.searchParams.get("q") || SKR_MINT;
      sendJson(res, 200, await handleXRay(mintParam));
      return;
    }

    if (reqUrl.pathname === "/api/wallet") {
      const address = (reqUrl.searchParams.get("address") || "").trim();
      if (!address || address.length < 32) {
        sendJson(res, 400, { ok: false, error: "Valid Solana wallet address is required" });
        return;
      }
      sendJson(res, 200, await handleWallet(address));
      return;
    }

    if (reqUrl.pathname === "/api/widget") {
      const address = reqUrl.searchParams.get("address")?.trim() || null;
      sendJson(res, 200, await handleWidget(address));
      return;
    }

    if (reqUrl.pathname === "/api/alerts/check" && req.method === "POST") {
      const body = await readJsonBody<{ rules?: AlertRuleInput[] }>(req);
      sendJson(res, 200, await handleAlertsCheck(body.rules || []));
      return;
    }

    if (reqUrl.pathname === "/api/tx/attest" && req.method === "POST") {
      const body = await readJsonBody<{ payer?: string; cluster?: string; memo?: string }>(req);
      if (!body.payer || body.payer.length < 32) {
        sendJson(res, 400, { ok: false, error: "Valid payer public key required" });
        return;
      }
      const cluster = body.cluster === "mainnet" ? "mainnet" : "devnet";
      const memo = body.memo || `GeckoRadar|attest|${new Date().toISOString()}`;
      const built = await buildUnsignedMemoTransaction({ payer: body.payer, cluster, memo });
      sendJson(res, 200, { ok: true, ...built });
      return;
    }

    sendJson(res, 404, { ok: false, error: "Not found" });
  } catch (err) {
    sendJson(res, 500, {
      ok: false,
      error: err instanceof Error ? err.message : "Internal server error",
    });
  }
});

server.listen(PORT, HOST, () => {
  console.log(`[GeckoRadar Backend] listening on http://${HOST}:${PORT}`);
});
