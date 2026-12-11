export const SOL_MINT = "So11111111111111111111111111111111111111112";
export const SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3";
export const USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
export const JUP_MINT = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN";
export const BONK_MINT = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
export const NVDAX_MINT = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh";
export const TSLAX_MINT = "XsDoVfqeBukxuZHWhdvWHBhgEHjGNst4MLodqsJHzoB";
export const AAPLX_MINT = "XsbEhLAtcf6HdfpFZ5xEMdqW8nfAvcsP5bdudRLJzJp";
export const SPYX_MINT = "XsoCS1TfEyfFhfvj8EtZ528L3CaKBDBRqRapnBbDF2W";
export const MSTRX_MINT = "XsP7xzNPvEHS1m6qfanPUGjNmdnmsLKEoNAnHjdxxyZ";

// Official Solana Mobile Seeker Genesis Token (SGT) mainnet addresses (verified on-chain via Token-2022 metadataPointer)
export const SGT_MINT_AUTHORITY = "GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4";
export const SGT_GROUP_ADDRESS = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te";

export const COINGECKO_ATTRIBUTION = "Market & onchain data powered by CoinGecko API";

const BASE58_MINT_RE = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;
const BASE58_EMBEDDED_RE = /[1-9A-HJ-NP-Za-km-z]{32,44}/g;

const SYMBOL_SHORTCUTS: Record<string, string> = {
  SOL: SOL_MINT,
  WSOL: SOL_MINT,
  SKR: SKR_MINT,
  SEEKER: SKR_MINT,
  USDC: USDC_MINT,
  JUP: JUP_MINT,
  BONK: BONK_MINT,
  NVDAX: NVDAX_MINT,
  TSLAX: TSLAX_MINT,
  AAPLX: AAPLX_MINT,
  SPYX: SPYX_MINT,
  MSTRX: MSTRX_MINT,
};

export interface ParsedScanInput {
  mint: string | null;
  query: string;
  sourceKind:
    | "RAW_MINT"
    | "SOLANA_PAY_QR"
    | "GECKORADAR_NFC"
    | "APP_LINK"
    | "URL"
    | "SYMBOL"
    | "SEARCH"
    | "UNSUPPORTED_SOLANA_PAY_TX_REQUEST"
    | "UNSUPPORTED_TX_SIGNATURE";
}

/**
 * Extracts a Solana mint (or pool) address from raw camera QR payloads, NFC NDEF URIs,
 * HTTPS App Links, Android share-sheet URLs (DexScreener/Birdeye/Solscan/GeckoTerminal/Pump.fun),
 * or user-entered symbols/addresses. Rejects transaction signatures and Solana Pay tx-request URLs.
 */
export function parseScanInput(raw: string): ParsedScanInput {
  const trimmed = (raw || "").trim();
  if (!trimmed) return { mint: null, query: "", sourceKind: "SEARCH" };

  const upper = trimmed.replace(/^\$/, "").toUpperCase();
  if (SYMBOL_SHORTCUTS[upper]) {
    return { mint: SYMBOL_SHORTCUTS[upper], query: upper, sourceKind: "SYMBOL" };
  }

  // Reject 64-90 char base58 transaction signatures (e.g. raw tx hash or Solscan /tx/<sig>)
  if (/^[1-9A-HJ-NP-Za-km-z]{64,95}$/.test(trimmed) || /\/tx\/[1-9A-HJ-NP-Za-km-z]{64,95}/i.test(trimmed)) {
    return { mint: null, query: trimmed, sourceKind: "UNSUPPORTED_TX_SIGNATURE" };
  }

  if (BASE58_MINT_RE.test(trimmed)) {
    return { mint: trimmed, query: trimmed, sourceKind: "RAW_MINT" };
  }

  // geckoradar://token/<mint> or geckoradar://xray?mint=<mint>
  if (/^geckoradar:\/\//i.test(trimmed)) {
    const queryMint = trimmed.match(/[?&]mint=([1-9A-HJ-NP-Za-km-z]{32,44})(?:&|$)/i)?.[1];
    if (queryMint) return { mint: queryMint, query: queryMint, sourceKind: "GECKORADAR_NFC" };
    const pathMint = trimmed.match(/token\/([1-9A-HJ-NP-Za-km-z]{32,44})(?:[/?#]|$)/i)?.[1];
    if (pathMint) return { mint: pathMint, query: pathMint, sourceKind: "GECKORADAR_NFC" };
  }

  // Verified HTTPS App Link: https://radar-api.94-237-97-125.sslip.io/token/<mint>
  const appLinkMint = trimmed.match(
    /^https?:\/\/radar-api\.94-237-97-125\.sslip\.io\/token\/([1-9A-HJ-NP-Za-km-z]{32,44})(?:[/?#]|$)/i
  )?.[1];
  if (appLinkMint) {
    return { mint: appLinkMint, query: appLinkMint, sourceKind: "APP_LINK" };
  }

  // Solana Pay QR: distinguish transfer requests (solana:<recipient>) vs transaction requests (solana:https://...)
  if (/^solana:/i.test(trimmed)) {
    if (/^solana:https?:/i.test(trimmed)) {
      return { mint: null, query: trimmed, sourceKind: "UNSUPPORTED_SOLANA_PAY_TX_REQUEST" };
    }
    const splToken = trimmed.match(/[?&]spl-token=([1-9A-HJ-NP-Za-km-z]{32,44})(?:&|$)/i)?.[1];
    if (splToken) return { mint: splToken, query: splToken, sourceKind: "SOLANA_PAY_QR" };
    // Only treat as native SOL transfer request if the target after solana: is a valid base58 recipient pubkey
    const recipient = trimmed.slice("solana:".length).split(/[?#]/)[0];
    if (BASE58_MINT_RE.test(recipient)) {
      return { mint: SOL_MINT, query: "SOL", sourceKind: "SOLANA_PAY_QR" };
    }
    return { mint: null, query: trimmed, sourceKind: "UNSUPPORTED_SOLANA_PAY_TX_REQUEST" };
  }

  // URLs from DexScreener, Birdeye, Solscan, GeckoTerminal, Jupiter, Pump.fun
  if (/^https?:\/\//i.test(trimmed)) {
    // Match exact path/query base58 segments (32-44 chars, never slicing 88-char tx hashes)
    const segs = trimmed.split(/[^1-9A-HJ-NP-Za-km-z]+/).filter((s) => BASE58_MINT_RE.test(s));
    const best = segs.find((c) => c.length >= 43) || segs[0] || null;
    if (best) return { mint: best, query: best, sourceKind: "URL" };
  }

  // Free text shared from Telegram/X containing a pasted mint (exact word boundaries)
  const wordSegs = trimmed.split(/[^1-9A-HJ-NP-Za-km-z]+/).filter((s) => BASE58_MINT_RE.test(s));
  const bestWord = wordSegs.find((c) => c.length >= 43) || wordSegs[0] || null;
  if (bestWord) {
    return { mint: bestWord, query: bestWord, sourceKind: "RAW_MINT" };
  }

  return { mint: null, query: trimmed, sourceKind: "SEARCH" };
}

export interface XRayRiskInput {
  liquidityUsd: number;
  volume24hUsd: number;
  ageHours: number | null;
  mintAuthorityRevoked: boolean | null;
  freezeAuthorityRevoked: boolean | null;
  top10HolderPct: number | null;
  gtScore: number | null;
  buys24h: number;
  sells24h: number;
  change24hPct: number | null;
}

export interface XRayVerdict {
  verdict: "CLEAR" | "CAUTION" | "HIGH_RISK";
  score: number;
  buyPressurePct: number;
  reasons: string[];
}

export function scoreTokenXRay(input: XRayRiskInput): XRayVerdict {
  let score = 100;
  const reasons: string[] = [];

  // 1. Liquidity depth
  if (input.liquidityUsd < 5_000) {
    score -= 40;
    reasons.push(`Critical thin liquidity ($${Math.round(input.liquidityUsd).toLocaleString()} < $5K)`);
  } else if (input.liquidityUsd < 25_000) {
    score -= 22;
    reasons.push(`Shallow DEX liquidity ($${Math.round(input.liquidityUsd).toLocaleString()} < $25K)`);
  } else if (input.liquidityUsd < 100_000) {
    score -= 8;
    reasons.push(`Moderate pool liquidity ($${Math.round(input.liquidityUsd).toLocaleString()})`);
  } else {
    reasons.push(`Deep DEX liquidity ($${Math.round(input.liquidityUsd).toLocaleString()})`);
  }

  // 2. Mint & Freeze authorities (from Solana RPC jsonParsed)
  if (input.mintAuthorityRevoked === false) {
    score -= 20;
    reasons.push("Mint authority is ACTIVE (supply can be inflated)");
  } else if (input.mintAuthorityRevoked === true) {
    reasons.push("Mint authority revoked (fixed supply)");
  }

  if (input.freezeAuthorityRevoked === false) {
    score -= 18;
    reasons.push("Freeze authority is ACTIVE (accounts can be frozen)");
  } else if (input.freezeAuthorityRevoked === true) {
    reasons.push("Freeze authority revoked");
  }

  // 3. Top-10 holder concentration
  if (input.top10HolderPct !== null && Number.isFinite(input.top10HolderPct)) {
    if (input.top10HolderPct >= 75) {
      score -= 25;
      reasons.push(`Extreme whale concentration (Top 10 hold ${input.top10HolderPct.toFixed(1)}%)`);
    } else if (input.top10HolderPct >= 45) {
      score -= 12;
      reasons.push(`Elevated whale concentration (Top 10 hold ${input.top10HolderPct.toFixed(1)}%)`);
    } else {
      reasons.push(`Healthy distribution (Top 10 hold ${input.top10HolderPct.toFixed(1)}%)`);
    }
  }

  // 4. Pool age
  if (input.ageHours !== null && Number.isFinite(input.ageHours)) {
    if (input.ageHours < 6) {
      score -= 18;
      reasons.push(`Brand-new launch (${input.ageHours.toFixed(1)}h old — high rug window)`);
    } else if (input.ageHours < 72) {
      score -= 8;
      reasons.push(`Fresh launch (${Math.round(input.ageHours)}h old)`);
    }
  }

  // 5. Severe 24h drawdown
  if (input.change24hPct !== null && input.change24hPct <= -50) {
    score -= 18;
    reasons.push(`Severe 24h selloff (${input.change24hPct.toFixed(1)}%)`);
  }

  // 6. Buy/sell order flow balance
  const totalTxns = Math.max(0, input.buys24h) + Math.max(0, input.sells24h);
  const buyPressurePct = totalTxns > 0 ? Math.round((input.buys24h / totalTxns) * 100) : 50;
  if (totalTxns >= 50 && buyPressurePct < 35) {
    score -= 10;
    reasons.push(`Heavy sell pressure (${buyPressurePct}% buys across ${totalTxns} txns)`);
  }

  // 7. GeckoTerminal score bonus/penalty
  if (input.gtScore !== null && Number.isFinite(input.gtScore) && input.gtScore < 40) {
    score -= 10;
    reasons.push(`Low CoinGecko GT trust score (${input.gtScore.toFixed(0)}/100)`);
  }

  const clamped = Math.max(0, Math.min(100, Math.round(score)));
  let verdict: "CLEAR" | "CAUTION" | "HIGH_RISK";
  if (clamped >= 70 && input.liquidityUsd >= 25_000) {
    verdict = "CLEAR";
  } else if (clamped >= 45 && input.liquidityUsd >= 5_000) {
    verdict = "CAUTION";
  } else {
    verdict = "HIGH_RISK";
  }

  return {
    verdict,
    score: clamped,
    buyPressurePct,
    reasons: reasons.slice(0, 6),
  };
}

export interface AlertRuleInput {
  id: string;
  mint: string;
  symbol: string;
  condition: "ABOVE" | "BELOW" | "LIQUIDITY_BELOW";
  threshold: number;
}

export interface TokenLiveMetrics {
  mint: string;
  priceUsd: number;
  liquidityUsd: number;
  change24hPct: number | null;
}

export interface AlertEvaluation {
  id: string;
  mint: string;
  symbol: string;
  condition: AlertRuleInput["condition"];
  threshold: number;
  currentPriceUsd: number;
  currentLiquidityUsd: number;
  triggered: boolean;
  title: string;
  body: string;
}

export function evaluateAlertRules(
  rules: AlertRuleInput[],
  metricsByMint: Record<string, TokenLiveMetrics>
): AlertEvaluation[] {
  return rules.map((rule) => {
    const m = metricsByMint[rule.mint];
    const price = m?.priceUsd ?? 0;
    const liq = m?.liquidityUsd ?? 0;
    let triggered = false;
    let title = `${rule.symbol} Watch`;
    let body = "Waiting for trigger threshold.";

    if (m && price > 0) {
      if (rule.condition === "ABOVE" && price >= rule.threshold) {
        triggered = true;
        title = `${rule.symbol} broke above $${rule.threshold}`;
        body = `Live CoinGecko price is $${formatCompactPrice(price)} (LP $${Math.round(liq).toLocaleString()}). Tap to X-Ray & sign.`;
      } else if (rule.condition === "BELOW" && price <= rule.threshold) {
        triggered = true;
        title = `${rule.symbol} dropped below $${rule.threshold}`;
        body = `Live CoinGecko price is $${formatCompactPrice(price)} (LP $${Math.round(liq).toLocaleString()}). Tap to inspect.`;
      } else if (rule.condition === "LIQUIDITY_BELOW" && liq > 0 && liq <= rule.threshold) {
        triggered = true;
        title = `Liquidity alert: ${rule.symbol} LP below $${Math.round(rule.threshold).toLocaleString()}`;
        body = `Pool liquidity fell to $${Math.round(liq).toLocaleString()} at $${formatCompactPrice(price)}. Check rug risk now.`;
      }
    }

    return {
      id: rule.id,
      mint: rule.mint,
      symbol: rule.symbol,
      condition: rule.condition,
      threshold: rule.threshold,
      currentPriceUsd: price,
      currentLiquidityUsd: liq,
      triggered,
      title,
      body,
    };
  });
}

export function formatCompactPrice(price: number): string {
  if (!Number.isFinite(price) || price <= 0) return "0.00";
  if (price >= 1000) return price.toFixed(2);
  if (price >= 1) return price.toFixed(4);
  if (price >= 0.01) return price.toFixed(5);
  return price.toFixed(7);
}
