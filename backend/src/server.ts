import fs from "node:fs";
import path from "node:path";
import http from "node:http";
import QRCode from "qrcode";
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

let lastGoodRadar: Record<string, unknown> | null = null;

async function handleRadar() {
  const featuredMints = [SOL_MINT, SKR_MINT, JUP_MINT, BONK_MINT, NVDAX_MINT, TSLAX_MINT, AAPLX_MINT, SPYX_MINT, MSTRX_MINT];
  const [simpleRes, multiSettled, trendingSettled, newSettled] = await Promise.allSettled([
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

  const allFailed =
    simpleRes.status === "rejected" &&
    multiSettled.status === "rejected" &&
    trendingSettled.status === "rejected" &&
    newSettled.status === "rejected";
  if (allFailed && lastGoodRadar) {
    return { ...lastGoodRadar, staleFallback: true };
  }

  const simpleSol = simpleRes.status === "fulfilled" ? simpleRes.value : {};
  const multiRes = multiSettled.status === "fulfilled" ? multiSettled.value : { data: [] as TokenMultiItem[] };
  const trendingRes = trendingSettled.status === "fulfilled" ? trendingSettled.value : { data: [] as PoolData[] };
  const newRes = newSettled.status === "fulfilled" ? newSettled.value : { data: [] as PoolData[] };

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

  const result = {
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
  if (result.sol.priceUsd > 0 && (trending.length > 0 || rwaStocks.length > 0)) {
    lastGoodRadar = result;
  }
  return result;
}

const xrayResponseCache = new Map<string, { expiresAt: number; data: Record<string, unknown> }>();

async function handleXRay(rawInput: string) {
  const parsed = parseScanInput(rawInput);
  if (parsed.sourceKind === "UNSUPPORTED_SOLANA_PAY_TX_REQUEST") {
    return {
      ok: false,
      error: "Solana Pay transaction-request URLs are not token mints. Scan a token mint, pool link, or SPL Solana Pay QR.",
      parsed,
    };
  }
  if (parsed.sourceKind === "UNSUPPORTED_TX_SIGNATURE") {
    return {
      ok: false,
      error: "Input looks like a Solana transaction signature, not a token mint address.",
      parsed,
    };
  }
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

  // If the scanned pubkey is a DEX pool address (e.g. DexScreener/GeckoTerminal URL), resolve its base_token mint cleanly
  let onChainMeta = await inspectSolanaMintOnChain(mint, { skipLargestAccounts: true });
  if (!onChainMeta.isValidSplMint && mint !== SOL_MINT) {
    const poolLookup = await cgGet<{ data?: PoolData }>(`/onchain/networks/solana/pools/${mint}`, 45_000).catch(() => null);
    const resolvedBaseMint = extractMintFromRelationship(poolLookup?.data?.relationships?.base_token?.data?.id);
    if (resolvedBaseMint && resolvedBaseMint !== mint) {
      mint = resolvedBaseMint;
      onChainMeta = await inspectSolanaMintOnChain(mint, { skipLargestAccounts: true });
    }
  }

  const now = Date.now();
  const cachedXray = xrayResponseCache.get(mint);
  if (cachedXray && cachedXray.expiresAt > now) {
    return { ...cachedXray.data, sourceKind: parsed.sourceKind };
  }

  const [infoRes, poolsRes] = await Promise.all([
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
  ]);

  if (!onChainMeta.isValidSplMint && !infoRes?.data && !(poolsRes?.data?.length)) {
    return {
      ok: false,
      error: "Scanned address is not a recognized SPL Token mint or active Solana DEX pool.",
      parsed,
    };
  }

  const infoAttr = infoRes?.data?.attributes;
  const cgTop10 = nullableNum(infoAttr?.holders?.distribution_percentage?.top_10);
  const onChain =
    cgTop10 === null
      ? await inspectSolanaMintOnChain(mint, { skipLargestAccounts: false })
      : onChainMeta;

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

  const top10HolderPct = cgTop10 ?? onChain.top10HolderPct;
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

  const payload = {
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
  xrayResponseCache.set(mint, { expiresAt: now + 30_000, data: payload });
  return payload;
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

const APK_RELEASE_URL =
  "https://github.com/mevlanayalcin/geckoradar/releases/download/v1.1.0/GeckoRadar-v1.1.0-release.apk";
const LOOM_DEMO_URL = "https://www.loom.com/share/1d9ba63a1369445a89d487154812ffb1";
const GITHUB_REPO_URL = "https://github.com/mevlanayalcin/geckoradar";

const QR_TARGETS: Record<string, { label: string; sub: string; payload: string }> = {
  install: {
    label: "Install APK v1.1.0 on Seeker",
    sub: "V2-signed release · 0 leaked keys",
    payload: APK_RELEASE_URL,
  },
  skr: {
    label: "Scan $SKR (Seeker Token)",
    sub: "CameraX QR -> Live X-Ray + Sign",
    payload: SKR_MINT,
  },
  nvdax: {
    label: "Scan NVDAx (Tokenized Stock)",
    sub: "xStocks RWA liquidity + 24h chart",
    payload: NVDAX_MINT,
  },
  bonk: {
    label: "Verified HTTPS App Link -> BONK",
    sub: "https://radar-api.../token/DezXAZ...pPB263",
    payload: `https://radar-api.94-237-97-125.sslip.io/token/${BONK_MINT}`,
  },
};

const qrSvgCache = new Map<string, string>();
async function getQrSvg(slug: string): Promise<string> {
  const existing = qrSvgCache.get(slug);
  if (existing) return existing;
  const target = QR_TARGETS[slug];
  if (!target) return "";
  const svg = await QRCode.toString(target.payload, {
    type: "svg",
    margin: 1,
    width: 176,
    color: { dark: "#090C10", light: "#FFFFFF" },
  });
  qrSvgCache.set(slug, svg);
  return svg;
}

async function renderPortalHtml(): Promise<string> {
  const [qrInstall, qrSkr, qrNvdax, qrBonk] = await Promise.all([
    getQrSvg("install"),
    getQrSvg("skr"),
    getQrSvg("nvdax"),
    getQrSvg("bonk"),
  ]);
  const sha = (process.env.ANDROID_CERT_SHA256 || "").trim();
  const shortSha = sha ? `${sha.slice(0, 17)}...${sha.slice(-11)}` : "configured";

  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>GeckoRadar — Solana Seeker Native App & Judge Test Portal</title>
<link rel="icon" href="/icon.svg" type="image/svg+xml">
<style>
  :root { color-scheme: dark; --bg:#080B10; --card:#101620; --line:#1E2A38; --mint:#14F195; --purple:#9945FF; --text:#E6EDF3; --muted:#8B98A9; }
  * { box-sizing:border-box; }
  body { margin:0; font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif; background:radial-gradient(circle at top right,#161329 0%,var(--bg) 48%); color:var(--text); line-height:1.5; }
  .wrap { max-width:980px; margin:0 auto; padding:32px 20px 56px; }
  .top { display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:14px; border-bottom:1px solid var(--line); padding-bottom:20px; }
  .brand { display:flex; align-items:center; gap:12px; }
  .badge { display:inline-flex; align-items:center; gap:6px; background:#0F241D; border:1px solid #1B543D; color:var(--mint); font-size:12px; font-weight:600; padding:4px 10px; border-radius:999px; }
  h1 { margin:0; font-size:26px; letter-spacing:-0.02em; }
  .sub { margin:6px 0 0; color:var(--muted); font-size:14px; }
  .btns { display:flex; flex-wrap:wrap; gap:10px; margin-top:16px; }
  .btn { text-decoration:none; font-weight:600; font-size:13px; padding:10px 15px; border-radius:10px; border:1px solid var(--line); color:var(--text); background:var(--card); }
  .btn.primary { background:var(--mint); color:#04130C; border-color:var(--mint); }
  .ticker { display:grid; grid-template-columns:repeat(auto-fit,minmax(160px,1fr)); gap:12px; margin-top:20px; }
  .stat { background:var(--card); border:1px solid var(--line); border-radius:12px; padding:14px; }
  .stat .k { font-size:11px; text-transform:uppercase; letter-spacing:0.06em; color:var(--muted); }
  .stat .v { font-size:20px; font-weight:700; margin-top:4px; }
  .grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(210px,1fr)); gap:14px; margin-top:16px; }
  .card { background:var(--card); border:1px solid var(--line); border-radius:14px; padding:16px; }
  .qr-box { background:#fff; border-radius:10px; padding:10px; width:176px; height:176px; margin:10px auto 12px; display:flex; align-items:center; justify-content:center; }
  .qr-box svg { width:100%; height:100%; display:block; }
  .qr-title { font-weight:700; font-size:14px; text-align:center; }
  .qr-sub { font-size:12px; color:var(--muted); text-align:center; margin-top:4px; }
  .xray-bar { display:flex; flex-wrap:wrap; gap:8px; margin-top:12px; }
  .xray-bar input { flex:1; min-width:220px; background:#090D13; border:1px solid var(--line); color:var(--text); border-radius:10px; padding:10px 12px; font-family:ui-monospace,monospace; font-size:13px; }
  .xray-bar button { cursor:pointer; background:var(--purple); color:#fff; border:none; border-radius:10px; padding:10px 16px; font-weight:600; font-size:13px; }
  .pill { cursor:pointer; background:#161E2B; color:var(--text); border:1px solid var(--line); border-radius:8px; padding:5px 10px; font-size:12px; }
  pre { background:#090D13; border:1px solid var(--line); border-radius:10px; padding:12px; overflow:auto; font-size:12px; color:#A8F5D0; max-height:260px; }
  a { color:var(--mint); }
  h2 { font-size:16px; margin:26px 0 8px; }
  code { background:#161E2B; padding:2px 6px; border-radius:6px; color:var(--mint); font-size:12px; }
</style>
</head>
<body>
<div class="wrap">
  <div class="top">
    <div class="brand">
      <img src="/icon.svg" width="42" height="42" alt="GeckoRadar">
      <div>
        <h1>GeckoRadar — Solana Seeker Judge Portal</h1>
        <div class="sub">Native Kotlin + Jetpack Compose · Seeker Connect 0.2.0 · Zero-Leak CoinGecko Analyst Proxy</div>
      </div>
    </div>
    <span class="badge">0 Leaked API Keys · AssetLinks Verified (${shortSha})</span>
  </div>

  <div class="btns">
    <a class="btn primary" href="${APK_RELEASE_URL}">Download Signed APK v1.1.0</a>
    <a class="btn" href="${LOOM_DEMO_URL}" target="_blank" rel="noreferrer">Watch 71s Live Android 13 + Fake Wallet Demo</a>
    <a class="btn" href="${GITHUB_REPO_URL}" target="_blank" rel="noreferrer">Public GitHub Repo</a>
    <a class="btn" href="/privacy">Privacy Policy</a>
    <a class="btn" href="/.well-known/assetlinks.json">/.well-known/assetlinks.json</a>
  </div>

  <div class="ticker" id="ticker">
    <div class="stat"><div class="k">SOL / USD (Live)</div><div class="v" id="solVal">Loading...</div></div>
    <div class="stat"><div class="k">$SKR Seeker Token</div><div class="v" id="skrVal">Loading...</div></div>
    <div class="stat"><div class="k">NVDAx Tokenized Stock</div><div class="v" id="nvdaxVal">Loading...</div></div>
    <div class="stat"><div class="k">X-Ray Backend Latency</div><div class="v" id="latVal">Checking...</div></div>
  </div>

  <h2>Test on a Solana Seeker Phone in 10 Seconds (Scan Off Screen)</h2>
  <div class="grid">
    <div class="card">
      <div class="qr-title">1. Install APK v1.1.0 on Seeker</div>
      <div class="qr-box">${qrInstall}</div>
      <div class="qr-sub">Scan with phone camera to download <code>GeckoRadar-v1.1.0-release.apk</code></div>
    </div>
    <div class="card">
      <div class="qr-title">2. CameraX QR -> $SKR</div>
      <div class="qr-box">${qrSkr}</div>
      <div class="qr-sub">Open GeckoRadar X-Ray -> tap QR Camera -> point here</div>
    </div>
    <div class="card">
      <div class="qr-title">3. CameraX QR -> NVDAx</div>
      <div class="qr-box">${qrNvdax}</div>
      <div class="qr-sub">Tokenized stock liquidity, RPC authorities & 24h chart</div>
    </div>
    <div class="card">
      <div class="qr-title">4. Verified App Link -> BONK</div>
      <div class="qr-box">${qrBonk}</div>
      <div class="qr-sub"><code>https://radar-api.../token/DezXAZ...</code> Android App Link</div>
    </div>
  </div>

  <h2>Live Zero-Leak Token X-Ray Verifier (Same API the APK Calls)</h2>
  <div class="card">
    <div style="display:flex;flex-wrap:wrap;gap:6px;">
      <button class="pill" onclick="runXray('${SKR_MINT}')">$SKR</button>
      <button class="pill" onclick="runXray('${NVDAX_MINT}')">NVDAx</button>
      <button class="pill" onclick="runXray('${BONK_MINT}')">BONK</button>
      <button class="pill" onclick="runXray('${JUP_MINT}')">JUP</button>
      <button class="pill" onclick="runXray('${TSLAX_MINT}')">TSLAx</button>
    </div>
    <div class="xray-bar">
      <input id="mintIn" value="${SKR_MINT}" placeholder="Paste Solana mint, symbol, or geckoradar:// URI">
      <button onclick="runXray(document.getElementById('mintIn').value)">Run Live X-Ray</button>
    </div>
    <pre id="xrayOut">Click a token or Run Live X-Ray...</pre>
  </div>

  <p style="color:var(--muted);font-size:13px;margin-top:24px">${COINGECKO_ATTRIBUTION}. Live API endpoints: <a href="/api/health">/api/health</a> · <a href="/api/radar">/api/radar</a> · <a href="/api/xray?mint=${SKR_MINT}">/api/xray</a> · <a href="/api/widget">/api/widget</a></p>
</div>
<script>
async function loadWidget() {
  const t0 = performance.now();
  const r = await fetch('/api/widget');
  const d = await r.json();
  document.getElementById('solVal').textContent = '$' + Number(d.solUsd).toFixed(2) + ' (' + (d.sol24hPct >= 0 ? '+' : '') + Number(d.sol24hPct).toFixed(2) + '%)';
  document.getElementById('skrVal').textContent = '$' + Number(d.skrUsd).toFixed(5);
  document.getElementById('nvdaxVal').textContent = '$' + Number(d.nvdaxUsd).toFixed(2);
  document.getElementById('latVal').textContent = Math.round(performance.now() - t0) + ' ms';
}
async function runXray(q) {
  document.getElementById('mintIn').value = q;
  const out = document.getElementById('xrayOut');
  out.textContent = 'Querying CoinGecko Analyst API + Solana RPC...';
  const t0 = performance.now();
  const r = await fetch('/api/xray?mint=' + encodeURIComponent(q));
  const d = await r.json();
  const ms = Math.round(performance.now() - t0);
  document.getElementById('latVal').textContent = ms + ' ms (X-Ray)';
  out.textContent = JSON.stringify({ latencyMs: ms, symbol: d.symbol, priceUsd: d.priceUsd, verdict: d.verdict, score: d.score, topPool: d.topPool, security: d.security, reasons: d.reasons }, null, 2);
}
loadWidget();
runXray('${SKR_MINT}');
</script>
</body>
</html>`;
}

const rateWindow = new Map<string, number[]>();
function checkRateLimit(req: http.IncomingMessage, maxPerMin = 40): boolean {
  const realIp = req.headers["x-real-ip"];
  const rawFwd = req.headers["x-forwarded-for"];
  const ip =
    (Array.isArray(realIp) ? realIp[0] : realIp)?.trim() ||
    (Array.isArray(rawFwd) ? rawFwd[0] : rawFwd)?.split(",").pop()?.trim() ||
    req.socket.remoteAddress ||
    "local";
  const now = Date.now();
  if (rateWindow.size > 500) {
    for (const [k, v] of rateWindow) {
      if (!v.some((ts) => now - ts < 60_000)) rateWindow.delete(k);
    }
  }
  const hits = (rateWindow.get(ip) || []).filter((ts) => now - ts < 60_000);
  if (hits.length >= maxPerMin) return false;
  hits.push(now);
  rateWindow.set(ip, hits);
  return true;
}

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

    if (reqUrl.pathname === "/privacy") {
      res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
      res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>GeckoRadar Privacy Policy</title><style>body{font-family:system-ui,-apple-system,sans-serif;background:#080B10;color:#E6EDF3;max-width:720px;margin:40px auto;padding:0 20px;line-height:1.6}a{color:#14F195}h1{font-size:24px}</style></head><body><h1>GeckoRadar Privacy Policy</h1><p>Effective date: December 2026</p><ul><li><strong>Zero private keys:</strong> GeckoRadar never requests, accesses, or transmits wallet private keys or seed phrases. Signing is delegated to Seeker Connect / Mobile Wallet Adapter.</li><li><strong>Local storage:</strong> Alert rules, cluster preference, and signed receipt summaries stay on-device in Android SharedPreferences (with Android cloud backup disabled).</li><li><strong>Network requests:</strong> Token lookups and wallet public-key balance checks are proxied through our server solely to query CoinGecko API and Solana RPC without exposing API credentials in the APK.</li><li><strong>Camera & NFC:</strong> Used strictly on-device to decode token QR codes and NDEF URIs when initiated by the user.</li></ul><p>Contact: mevlanayalcin@gmail.com · <a href="/">Back to GeckoRadar Portal</a></p></body></html>`);
      return;
    }

    const tokenLinkMatch = reqUrl.pathname.match(/^\/token\/([1-9A-HJ-NP-Za-km-z]{32,44})$/);
    if (tokenLinkMatch) {
      const m = tokenLinkMatch[1];
      res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
      res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>GeckoRadar Token X-Ray — ${m}</title><style>body{font-family:system-ui,sans-serif;background:#080B10;color:#E6EDF3;max-width:680px;margin:40px auto;padding:0 20px}a.btn{display:inline-block;background:#14F195;color:#04130C;font-weight:700;padding:10px 16px;border-radius:10px;text-decoration:none;margin-right:10px}pre{background:#101620;border:1px solid #1E2A38;border-radius:12px;padding:14px;overflow:auto;font-size:12px;color:#A8F5D0}</style></head><body><h1>GeckoRadar Token X-Ray</h1><p>Mint: <code>${m}</code></p><p><a class="btn" href="geckoradar://token/${m}">Open in GeckoRadar App</a><a class="btn" style="background:#161E2B;color:#E6EDF3" href="/">Judge QR Portal</a></p><pre id="out">Loading live CoinGecko + Solana RPC X-Ray...</pre><script>fetch('/api/xray?mint=${m}').then(r=>r.json()).then(d=>{document.getElementById('out').textContent=JSON.stringify(d,null,2)});</script></body></html>`);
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

    const qrMatch = reqUrl.pathname.match(/^\/qr\/([a-z0-9-]+)\.svg$/);
    if (qrMatch && QR_TARGETS[qrMatch[1]]) {
      const svg = await getQrSvg(qrMatch[1]);
      res.writeHead(200, { "Content-Type": "image/svg+xml", "Cache-Control": "public, max-age=3600" });
      res.end(svg);
      return;
    }

    if (reqUrl.pathname === "/") {
      const html = await renderPortalHtml();
      res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
      res.end(html);
      return;
    }

    if (reqUrl.pathname === "/api/health") {
      const ping = await cgGet<{ gecko_says?: string }>("/ping", 60_000).catch(() => null);
      const coingeckoConnected = Boolean(ping?.gecko_says);
      sendJson(res, coingeckoConnected ? 200 : 503, {
        ok: coingeckoConnected,
        service: "geckoradar-backend",
        version: "1.1.0",
        coingeckoConnected,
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
      if (!checkRateLimit(req, 40)) {
        sendJson(res, 429, { ok: false, error: "Rate limit exceeded (40 X-Ray scans/min per IP)" });
        return;
      }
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
      if (!checkRateLimit(req, 30)) {
        sendJson(res, 429, { ok: false, error: "Rate limit exceeded (30 alert checks/min per IP)" });
        return;
      }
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
