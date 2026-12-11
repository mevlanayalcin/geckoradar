import { describe, expect, it } from "vitest";
import {
  evaluateAlertRules,
  NVDAX_MINT,
  parseScanInput,
  scoreTokenXRay,
  SGT_GROUP_ADDRESS,
  SGT_MINT_AUTHORITY,
  SKR_MINT,
  SOL_MINT,
  USDC_MINT,
} from "../src/radar.js";
import { parseMintAccountInfo } from "../src/solana.js";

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

  it("parses verified HTTPS App Links and rejects Solana Pay tx-requests and tx signatures", () => {
    const appLink = parseScanInput(`https://radar-api.94-237-97-125.sslip.io/token/${BONK_MINT_TEST}`);
    expect(appLink.mint).toBe(BONK_MINT_TEST);
    expect(appLink.sourceKind).toBe("APP_LINK");

    const txReq = parseScanInput("solana:https://clearpay.94-237-97-125.sslip.io/api/actions/pay");
    expect(txReq.mint).toBeNull();
    expect(txReq.sourceKind).toBe("UNSUPPORTED_SOLANA_PAY_TX_REQUEST");

    const txSig = parseScanInput(
      "https://solscan.io/tx/5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d"
    );
    expect(txSig.mint).toBeNull();
    expect(txSig.sourceKind).toBe("UNSUPPORTED_TX_SIGNATURE");
  });

  it("uses verified mainnet Solana Mobile SGT mint authority and Token-2022 group constants", () => {
    expect(SGT_MINT_AUTHORITY).toBe("GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4");
    expect(SGT_GROUP_ADDRESS).toBe("GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te");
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

describe("Strict SPL Mint Authority Verification (Never False-Revoked)", () => {
  const TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
  const SYSTEM_PROGRAM = "11111111111111111111111111111111";

  it("marks explicit null authorities on a valid SPL mint as revoked=true", () => {
    const res = parseMintAccountInfo({
      value: {
        owner: TOKEN_PROGRAM,
        data: { parsed: { type: "mint", info: { mintAuthority: null, freezeAuthority: null, decimals: 6, supply: "1000000" } } },
      },
    });
    expect(res.isValidSplMint).toBe(true);
    expect(res.mintAuthorityRevoked).toBe(true);
    expect(res.freezeAuthorityRevoked).toBe(true);
  });

  it("keeps missing authority fields as null (unknown), NEVER revoked=true", () => {
    const res = parseMintAccountInfo({
      value: {
        owner: TOKEN_PROGRAM,
        data: { parsed: { type: "mint", info: { decimals: 9, supply: "1000000" } } },
      },
    });
    expect(res.isValidSplMint).toBe(true);
    expect(res.mintAuthorityRevoked).toBeNull();
    expect(res.freezeAuthorityRevoked).toBeNull();
  });

  it("rejects SPL token accounts (parsed.type='account') and non-Token owners as non-mints with null authorities", () => {
    const tokenAccount = parseMintAccountInfo({
      value: {
        owner: TOKEN_PROGRAM,
        data: { parsed: { type: "account", info: { mint: SKR_MINT, owner: "2AQdpHJ2JpcEgPiATUXjQxA8QmafFegfQwSLWSprPicM" } } },
      },
    });
    expect(tokenAccount.isValidSplMint).toBe(false);
    expect(tokenAccount.mintAuthorityRevoked).toBeNull();
    expect(tokenAccount.freezeAuthorityRevoked).toBeNull();

    const sysAccount = parseMintAccountInfo({
      value: {
        owner: SYSTEM_PROGRAM,
        data: { parsed: { type: "mint", info: { mintAuthority: null, freezeAuthority: null } } },
      },
    });
    expect(sysAccount.isValidSplMint).toBe(false);
    expect(sysAccount.mintAuthorityRevoked).toBeNull();
    expect(sysAccount.freezeAuthorityRevoked).toBeNull();
  });
});

const BONK_MINT_TEST = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
