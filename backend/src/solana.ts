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

function mainnetRpcUrl(): string {
  return (process.env.SOLANA_MAINNET_RPC || "https://api.mainnet-beta.solana.com").trim();
}

function devnetRpcUrl(): string {
  return (process.env.SOLANA_DEVNET_RPC || "https://api.devnet.solana.com").trim();
}

export interface OnChainMintAudit {
  mintAuthorityRevoked: boolean | null;
  freezeAuthorityRevoked: boolean | null;
  decimals: number | null;
  top10HolderPct: number | null;
}

export async function inspectSolanaMintOnChain(mintAddress: string): Promise<OnChainMintAudit> {
  try {
    const conn = new Connection(mainnetRpcUrl(), "confirmed");
    const mintPk = new PublicKey(mintAddress);
    const [acctInfo, largest] = await Promise.all([
      conn.getParsedAccountInfo(mintPk).catch(() => null),
      conn.getTokenLargestAccounts(mintPk).catch(() => null),
    ]);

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
    if (largest?.value?.length && supplyUi > 0) {
      const top10Sum = largest.value
        .slice(0, 10)
        .reduce((acc, row) => acc + (row.uiAmount ?? 0), 0);
      top10HolderPct = Math.min(100, Number(((top10Sum / supplyUi) * 100).toFixed(2)));
    }

    return {
      mintAuthorityRevoked,
      freezeAuthorityRevoked,
      decimals,
      top10HolderPct,
    };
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
  try {
    const conn = new Connection(mainnetRpcUrl(), "confirmed");
    const owner = new PublicKey(address);
    const [lamports, splAccounts, t22Accounts] = await Promise.all([
      conn.getBalance(owner).catch(() => 0),
      conn.getParsedTokenAccountsByOwner(owner, { programId: TOKEN_PROGRAM_ID }).catch(() => ({ value: [] })),
      conn.getParsedTokenAccountsByOwner(owner, { programId: TOKEN_2022_PROGRAM_ID }).catch(() => ({ value: [] })),
    ]);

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
      const parsedMints = await conn.getMultipleParsedAccounts(sample).catch(() => null);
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

    return {
      solBalance: Number((lamports / 1e9).toFixed(6)),
      skrBalance: Number(skrBalance.toFixed(4)),
      hasSeekerGenesisToken,
      sgtMintDetected,
      tokenAccountCount: splAccounts.value.length + t22Accounts.value.length,
    };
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
  const rpc = params.cluster === "mainnet" ? mainnetRpcUrl() : devnetRpcUrl();
  const conn = new Connection(rpc, "confirmed");
  const payerPk = new PublicKey(params.payer);
  const { blockhash, lastValidBlockHeight } = await conn.getLatestBlockhash("confirmed");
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
