import {
  Connection,
  PublicKey,
  Transaction,
  TransactionInstruction,
} from "@solana/web3.js";
import { SGT_GROUP_ADDRESS, SGT_MINT_AUTHORITY, SKR_MINT } from "./radar.js";

const TOKEN_PROGRAM_ID = new PublicKey("TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA");
const TOKEN_2022_PROGRAM_ID = new PublicKey("TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb");
const MEMO_PROGRAM_ID = new PublicKey("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr");

const PUBLICNODE_MAINNET_RPC = "https://solana-rpc.publicnode.com";
const OFFICIAL_MAINNET_RPC = "https://api.mainnet-beta.solana.com";

export function mainnetRpcPool(): string[] {
  const custom = process.env.SOLANA_MAINNET_RPC?.trim();
  const list = [
    custom && custom !== OFFICIAL_MAINNET_RPC ? custom : null,
    PUBLICNODE_MAINNET_RPC,
    OFFICIAL_MAINNET_RPC,
  ].filter((x): x is string => Boolean(x));
  return Array.from(new Set(list));
}

function devnetRpcUrl(): string {
  return (process.env.SOLANA_DEVNET_RPC || "https://api.devnet.solana.com").trim();
}

function makeConnection(url: string): Connection {
  return new Connection(url, {
    commitment: "confirmed",
    disableRetryOnRateLimit: true,
    confirmTransactionInitialTimeout: 10_000,
  });
}

async function withTimeout<T>(promise: Promise<T>, ms: number): Promise<T> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    return await Promise.race([
      promise,
      new Promise<never>((_, reject) => {
        timer = setTimeout(() => reject(new Error(`RPC timeout after ${ms}ms`)), ms);
      }),
    ]);
  } finally {
    if (timer) clearTimeout(timer);
  }
}

async function withMainnetRpc<T>(fn: (conn: Connection) => Promise<T>, timeoutMs = 4_000): Promise<T> {
  let lastErr: unknown = null;
  for (const url of mainnetRpcPool()) {
    try {
      return await withTimeout(fn(makeConnection(url)), timeoutMs);
    } catch (err) {
      lastErr = err;
    }
  }
  throw lastErr instanceof Error ? lastErr : new Error("All Solana mainnet RPC endpoints failed");
}

export interface OnChainMintAudit {
  mintAuthorityRevoked: boolean | null;
  freezeAuthorityRevoked: boolean | null;
  decimals: number | null;
  top10HolderPct: number | null;
}

const mintAuditCache = new Map<string, { expiresAt: number; data: OnChainMintAudit }>();
const walletCache = new Map<string, { expiresAt: number; data: SeekerWalletOnChain }>();

export async function inspectSolanaMintOnChain(
  mintAddress: string,
  opts?: { skipLargestAccounts?: boolean }
): Promise<OnChainMintAudit> {
  const skipLargest = Boolean(opts?.skipLargestAccounts);
  const cacheKey = `${mintAddress}:${skipLargest ? "meta" : "full"}`;
  const now = Date.now();
  const hit = mintAuditCache.get(cacheKey);
  if (hit && hit.expiresAt > now) {
    return hit.data;
  }

  try {
    const mintPk = new PublicKey(mintAddress);
    const acctInfo = await withMainnetRpc((conn) => conn.getParsedAccountInfo(mintPk), 3_500).catch(() => null);

    let mintAuthorityRevoked: boolean | null = null;
    let freezeAuthorityRevoked: boolean | null = null;
    let decimals: number | null = null;
    let supplyUi = 0;

    const parsedData = acctInfo?.value?.data;
    if (parsedData && typeof parsedData === "object" && "parsed" in parsedData) {
      const info = (parsedData as { parsed?: { info?: Record<string, unknown> } }).parsed?.info;
      if (info) {
        mintAuthorityRevoked = info.mintAuthority === null || info.mintAuthority === undefined;
        freezeAuthorityRevoked = info.freezeAuthority === null || info.freezeAuthority === undefined;
        decimals = typeof info.decimals === "number" ? info.decimals : null;
        if (typeof info.supply === "string" && decimals !== null) {
          supplyUi = Number(info.supply) / Math.pow(10, decimals);
        }
      }
    }

    let top10HolderPct: number | null = null;
    if (!skipLargest && supplyUi > 0) {
      const largest = await withMainnetRpc((conn) => conn.getTokenLargestAccounts(mintPk), 3_500).catch(() => null);
      if (largest?.value?.length) {
        const top10Sum = largest.value
          .slice(0, 10)
          .reduce((acc, row) => acc + (row.uiAmount ?? 0), 0);
        top10HolderPct = Math.min(100, Number(((top10Sum / supplyUi) * 100).toFixed(2)));
      }
    }

    const result: OnChainMintAudit = {
      mintAuthorityRevoked,
      freezeAuthorityRevoked,
      decimals,
      top10HolderPct,
    };
    if (mintAuthorityRevoked !== null || freezeAuthorityRevoked !== null) {
      mintAuditCache.set(cacheKey, { expiresAt: now + 300_000, data: result });
    }
    return result;
  } catch {
    return {
      mintAuthorityRevoked: null,
      freezeAuthorityRevoked: null,
      decimals: null,
      top10HolderPct: null,
    };
  }
}

export interface SeekerWalletOnChain {
  solBalance: number;
  skrBalance: number;
  hasSeekerGenesisToken: boolean;
  sgtMintDetected: string | null;
  tokenAccountCount: number;
}

export async function inspectSeekerWalletOnChain(address: string): Promise<SeekerWalletOnChain> {
  const now = Date.now();
  const hit = walletCache.get(address);
  if (hit && hit.expiresAt > now) {
    return hit.data;
  }

  try {
    const owner = new PublicKey(address);
    const { lamports, splAccounts, t22Accounts, conn } = await withMainnetRpc(async (c) => {
      const [bal, spl, t22] = await Promise.all([
        c.getBalance(owner),
        c.getParsedTokenAccountsByOwner(owner, { programId: TOKEN_PROGRAM_ID }).catch(() => ({ value: [] })),
        c.getParsedTokenAccountsByOwner(owner, { programId: TOKEN_2022_PROGRAM_ID }).catch(() => ({ value: [] })),
      ]);
      return { lamports: bal, splAccounts: spl, t22Accounts: t22, conn: c };
    }, 5_000);

    let skrBalance = 0;
    let hasSeekerGenesisToken = false;
    let sgtMintDetected: string | null = null;

    for (const acc of [...splAccounts.value, ...t22Accounts.value]) {
      const info = acc.account.data.parsed?.info as
        | { mint?: string; tokenAmount?: { uiAmount?: number; decimals?: number; amount?: string } }
        | undefined;
      if (!info?.mint) continue;
      if (info.mint === SKR_MINT) {
        skrBalance += info.tokenAmount?.uiAmount ?? 0;
      }
    }

    // Check Token-2022 NFTs (amount === "1", decimals === 0) for official Seeker Genesis Token (SGT) authority/group
    const nftMints: string[] = [];
    for (const acc of t22Accounts.value) {
      const info = acc.account.data.parsed?.info as
        | { mint?: string; tokenAmount?: { amount?: string; decimals?: number } }
        | undefined;
      if (info?.mint && info.tokenAmount?.amount === "1" && info.tokenAmount?.decimals === 0) {
        nftMints.push(info.mint);
      }
    }

    if (nftMints.length > 0) {
      const sample = nftMints.slice(0, 10).map((m) => new PublicKey(m));
      const parsedMints = await withTimeout(conn.getMultipleParsedAccounts(sample), 3_500).catch(() => null);
      if (parsedMints?.value) {
        for (let i = 0; i < parsedMints.value.length; i++) {
          const item = parsedMints.value[i];
          const rawJson = JSON.stringify(item?.data ?? "");
          if (rawJson.includes(SGT_MINT_AUTHORITY) || rawJson.includes(SGT_GROUP_ADDRESS)) {
            hasSeekerGenesisToken = true;
            sgtMintDetected = nftMints[i];
            break;
          }
        }
      }
    }

    const result: SeekerWalletOnChain = {
      solBalance: Number((lamports / 1e9).toFixed(6)),
      skrBalance: Number(skrBalance.toFixed(4)),
      hasSeekerGenesisToken,
      sgtMintDetected,
      tokenAccountCount: splAccounts.value.length + t22Accounts.value.length,
    };
    walletCache.set(address, { expiresAt: now + 30_000, data: result });
    return result;
  } catch {
    return {
      solBalance: 0,
      skrBalance: 0,
      hasSeekerGenesisToken: false,
      sgtMintDetected: null,
      tokenAccountCount: 0,
    };
  }
}

export async function buildUnsignedMemoTransaction(params: {
  payer: string;
  cluster: "devnet" | "mainnet";
  memo: string;
}): Promise<{
  transactionBase64: string;
  blockhash: string;
  lastValidBlockHeight: number;
  cluster: "devnet" | "mainnet";
  memo: string;
}> {
  const payerPk = new PublicKey(params.payer);
  const { blockhash, lastValidBlockHeight } =
    params.cluster === "mainnet"
      ? await withMainnetRpc((conn) => conn.getLatestBlockhash("confirmed"), 5_000)
      : await withTimeout(makeConnection(devnetRpcUrl()).getLatestBlockhash("confirmed"), 5_000);
  const cleanMemo = params.memo.slice(0, 240);

  const tx = new Transaction({
    feePayer: payerPk,
    recentBlockhash: blockhash,
  }).add(
    new TransactionInstruction({
      keys: [{ pubkey: payerPk, isSigner: true, isWritable: false }],
      programId: MEMO_PROGRAM_ID,
      data: Buffer.from(cleanMemo, "utf8"),
    })
  );

  const serialized = tx.serialize({
    requireAllSignatures: false,
    verifySignatures: false,
  });

  return {
    transactionBase64: serialized.toString("base64"),
    blockhash,
    lastValidBlockHeight,
    cluster: params.cluster,
    memo: cleanMemo,
  };
}
