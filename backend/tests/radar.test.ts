import { describe, expect, it } from "vitest";
import {
  evaluateAlertRules,
  NVDAX_MINT,
  parseScanInput,
  scoreTokenXRay,
  SKR_MINT,
  SOL_MINT,
  USDC_MINT,
} from "../src/radar.js";

describe("GeckoRadar Scan Parser (Camera QR / NFC / Share Sheet)", () => {
  it("extracts raw Solana mint addresses cleanly", () => {
    const res = parseScanInput(SKR_MINT);
    expect(res.mint).toBe(SKR_MINT);
    expect(res.sourceKind).toBe("RAW_MINT");
  });

  it("extracts spl-token mint from Solana Pay QR URIs and falls back to SOL for native URIs", () => {
    const usdcQr = parseScanInput(
      `solana:Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU?amount=25&spl-token=${USDC_MINT}`
    );
    expect(usdcQr.mint).toBe(USDC_MINT);
    expect(usdcQr.sourceKind).toBe("SOLANA_PAY_QR");

    const solQr = parseScanInput("solana:Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU?amount=0.5");
    expect(solQr.mint).toBe(SOL_MINT);
    expect(solQr.sourceKind).toBe("SOLANA_PAY_QR");
  });

  it("extracts mints from GeckoRadar NFC NDEF URIs and explorer URLs", () => {
    const nfc = parseScanInput(`geckoradar://token/${NVDAX_MINT}`);
    expect(nfc.mint).toBe(NVDAX_MINT);
    expect(nfc.sourceKind).toBe("GECKORADAR_NFC");

    const url = parseScanInput(`https://solscan.io/token/${SKR_MINT}?cluster=mainnet`);
    expect(url.mint).toBe(SKR_MINT);
    expect(url.sourceKind).toBe("URL");
  });

  it("resolves ticker shortcuts like $SKR and NVDAx", () => {
    expect(parseScanInput("$SKR").mint).toBe(SKR_MINT);
    expect(parseScanInput("NVDAx").mint).toBe(NVDAX_MINT);
  });
});

describe("GeckoRadar Token X-Ray Risk Engine", () => {
  it("grades liquid, revoked-authority, well-distributed tokens as CLEAR", () => {
    const res = scoreTokenXRay({
      liquidityUsd: 480_000,
      volume24hUsd: 120_000,
      ageHours: 720,
      mintAuthorityRevoked: true,
      freezeAuthorityRevoked: true,
      top10HolderPct: 24.5,
      gtScore: 84,
      buys24h: 320,
      sells24h: 210,
      change24hPct: 8.4,
    });
    expect(res.verdict).toBe("CLEAR");
    expect(res.score).toBeGreaterThanOrEqual(85);
    expect(res.buyPressurePct).toBe(60);
  });

  it("flags thin-liquidity brand-new mintable tokens as HIGH_RISK", () => {
    const res = scoreTokenXRay({
      liquidityUsd: 1_800,
      volume24hUsd: 400,
      ageHours: 1.5,
      mintAuthorityRevoked: false,
      freezeAuthorityRevoked: false,
      top10HolderPct: 88.2,
      gtScore: 22,
      buys24h: 12,
      sells24h: 58,
      change24hPct: -64.2,
    });
    expect(res.verdict).toBe("HIGH_RISK");
    expect(res.score).toBeLessThan(35);
    expect(res.reasons.some((r) => /Mint authority is ACTIVE/i.test(r))).toBe(true);
  });
});

describe("GeckoRadar Background Push Sentinel Evaluator", () => {
  it("triggers ABOVE, BELOW, and LIQUIDITY_BELOW rules accurately", () => {
    const evals = evaluateAlertRules(
      [
        { id: "r1", mint: SKR_MINT, symbol: "SKR", condition: "ABOVE", threshold: 0.01 },
        { id: "r2", mint: NVDAX_MINT, symbol: "NVDAx", condition: "BELOW", threshold: 100 },
        { id: "r3", mint: BONK_MINT_TEST, symbol: "NEW", condition: "LIQUIDITY_BELOW", threshold: 25_000 },
      ],
      {
        [SKR_MINT]: { mint: SKR_MINT, priceUsd: 0.0185, liquidityUsd: 480_000, change24hPct: 4.2 },
        [NVDAX_MINT]: { mint: NVDAX_MINT, priceUsd: 130.09, liquidityUsd: 2_330_000, change24hPct: 1.1 },
        [BONK_MINT_TEST]: { mint: BONK_MINT_TEST, priceUsd: 0.0004, liquidityUsd: 12_400, change24hPct: -32 },
      }
    );
    expect(evals[0].triggered).toBe(true);
    expect(evals[1].triggered).toBe(false);
    expect(evals[2].triggered).toBe(true);
    expect(evals[2].title).toContain("Liquidity alert");
  });
});

const BONK_MINT_TEST = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
