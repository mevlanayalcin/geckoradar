# GeckoRadar — Native Solana Seeker Pocket Market Radar & Token X-Ray

Native Kotlin + Jetpack Compose Android app built specifically for **Solana Seeker** on the official `kotlin-compose-minimal` **Seeker Connect 0.2.0** template, powered by the **CoinGecko Analyst API** via a dedicated zero-leak server proxy.

- **Installable Signed Release APK (`v1.1.0`):** https://github.com/mevlanayalcin/geckoradar/releases/download/v1.1.0/GeckoRadar-v1.1.0-release.apk
- **Demo Video (1m 11s HD — Live Android 13 + Official Solana Mobile Fake Wallet v2.2.1):** https://www.loom.com/share/1d9ba63a1369445a89d487154812ffb1
- **Zero-Leak Backend, Judge QR Portal, Privacy Policy & Digital Asset Links:** https://radar-api.94-237-97-125.sslip.io · [/privacy](https://radar-api.94-237-97-125.sslip.io/privacy) · [/.well-known/assetlinks.json](https://radar-api.94-237-97-125.sslip.io/.well-known/assetlinks.json)
- **Track:** Long Tail: a CoinGecko API Hackathon on Solana — *Seeker Mobile Apps*

## Test on a Solana Seeker Phone in 10 Seconds (Scan Off Screen)

Point your phone camera at QR #1 to install `GeckoRadar-v1.1.0-release.apk`, then open **X-Ray → Live QR** inside GeckoRadar and scan QR #2–#4 directly off this page (or at https://radar-api.94-237-97-125.sslip.io):

| 1. Install Signed APK (`v1.1.0`) | 2. CameraX QR → `$SKR` | 3. CameraX QR → `NVDAx` (xStock) | 4. Verified App Link → `BONK` |
| :---: | :---: | :---: | :---: |
| ![Install APK QR](docs/qr/install-apk-qr.svg) | ![Scan SKR QR](docs/qr/scan-skr-qr.svg) | ![Scan NVDAx QR](docs/qr/scan-nvdax-qr.svg) | ![Deep-Link BONK QR](docs/qr/deeplink-bonk-qr.svg) |

## Why This Only Makes Sense on a Phone

Browser dashboards sit behind tabs; GeckoRadar turns the Solana Seeker in your pocket into an always-ready onchain radar:

1. **CameraX Live QR Token X-Ray + NFC Tap + Verified HTTPS App Links + Share Sheet (`X-Ray` Tab)**
   - Point the Seeker camera (`CameraX` + bundled ML Kit `BarcodeScanning`) at any Solana token mint QR, Solana Pay transfer URI, verified HTTPS App Link (`https://radar-api.94-237-97-125.sslip.io/token/<mint>`), NFC NDEF tag (`geckoradar://token/<mint>`), or share any Solscan / DexScreener / Birdeye / GeckoTerminal / Telegram link straight to GeckoRadar via Android's `ACTION_SEND` Share Sheet.
   - Automatically resolves scanned DEX pool addresses to their underlying `base_token` mint via CoinGecko `/onchain/networks/solana/pools/{addr}`, and cleanly rejects unsupported Solana Pay transaction-request URLs (`solana:https://...`) and 88-character transaction signatures instead of misclassifying them.
   - Instant plain-English risk score (`CLEAR` / `CAUTION` / `HIGH_RISK`), 24h hourly Canvas sparkline, DEX liquidity, pool age, strict SPL Token / Token-2022 `parsed.type === "mint"` authority checks (never claiming "Revoked" on unknown or non-mint accounts), top-10 holder concentration, buy/sell pressure bar, and **explicit separate signing actions** via Seeker Connect: **`Sign Memo`** (`signAndSendTransactions`, where wallet rejection is strictly terminal) and **`Sign Off-Chain Proof (Gas-Free)`** (`signMessages`).

2. **WorkManager Periodic Alert Sentinel (`Sentinel` Tab)**
   - Runs Android `PeriodicWorkRequest` (`SentinelWorker`) evaluating price breakout (`ABOVE` / `BELOW`) and **liquidity-drop rug-pull shield (`LIQUIDITY_BELOW`)** rules across CoinGecko's 51M+ Solana tokens.
   - Respects user intent and tier perks: 30-minute polling for `STANDARD` tier, 15-minute polling for verified `SEEKER_PRO` holders, automatically cancels background WorkManager polling when all rules are deleted (and stays empty across restarts), deduplicates alerts with a 60-minute per-rule cooldown, and defers the Android 13+ `POST_NOTIFICATIONS` prompt until the user arms or checks an alert.

3. **Native Android Home-Screen Portfolio & Market Widget (`GeckoRadarWidgetProvider`)**
   - Pin directly from the app (`AppWidgetManager.requestPinAppWidget`) onto the Seeker home screen for live `SOL`, `$SKR`, `NVDAx` (xStocks RWA), and connected wallet USD balance with 1-tap refresh.

4. **Seeker Genesis Token (SGT) & `$SKR` Holder Pro Perks (`Seeker` Tab)**
   - Defaults signing to **`solana:mainnet`** (with one-tap toggle to `solana:devnet` for Fake Wallet testing, per-chain isolated `SharedPreferencesAuthorizationCache`, and clear separation between Mainnet market/SGT reads and the active signing cluster).
   - Verifies official Solana Mobile Token-2022 **Seeker Genesis Token (SGT)** ownership on-chain (`SGT_MINT_AUTHORITY = GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4`, `SGT_GROUP_ADDRESS = GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te`) and live **`$SKR`** (`SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3`) balance via Solana Mainnet RPC + CoinGecko API, unlocking **Seeker Holder Pro** (`25` active watch rules & 15-min background polling cadence).
   - Includes a complete **Solana dApp Store publishing manifest** ([dapp-store/config.yaml](dapp-store/config.yaml)) pointing to our live `/privacy` policy, 512×512 icon, 1200×600 banner, and release keystore signing config (falling back cleanly to debug signing when built from source without the private keystore).

## Screenshots (Captured Live on Android 13 + Official Solana Mobile Fake Wallet v2.2.1)

| Pocket Radar (Connected) | Live Token X-Ray (`NVDAx`) | WorkManager Alert Sentinel | Seeker Connect, SGT/`$SKR` & Receipts |
| :---: | :---: | :---: | :---: |
| ![Pocket Radar](docs/screenshots/01-radar-home.png) | ![Token X-Ray](docs/screenshots/02-xray-scan.png) | ![Alert Sentinel](docs/screenshots/03-sentinel-alerts.png) | ![Seeker Receipts](docs/screenshots/05-seeker-receipts.png) |

## How CoinGecko API is Used

**Zero CoinGecko API keys ship inside the APK.** All CoinGecko Analyst API requests run strictly server-side inside [`backend/`](backend/) (`https://radar-api.94-237-97-125.sslip.io`) with TTL caching, `Promise.allSettled` resilience + last-good-snapshot fallback, per-IP rate limiting on `/api/xray` and `/api/alerts/check`, and explicit CoinGecko attribution shown across every screen and the Home-Screen Widget:

- `/simple/price` — Live `SOL` and reference USD pricing + 24h change for the Pocket Radar hero strip and Home-Screen Widget.
- `/onchain/networks/solana/tokens/multi/{addresses}` — Real-time pricing, liquidity, and 24h volume for `$SKR`, `JUP`, `BONK`, tokenized stocks (`NVDAx`, `TSLAx`, `AAPLx`, `SPYx`, `MSTRx`), and batch background Sentinel rule evaluations (`/api/alerts/check`).
- `/onchain/networks/solana/trending_pools` & `/new_pools` — Powers the live Trending and Fresh Launches long-tail feeds.
- `/onchain/networks/solana/pools/{addr}`, `/tokens/{mint}/info`, `/tokens/{mint}/pools`, `/pools/{address}/ohlcv/hour`, `/trades`, & `/onchain/search/pools` — Powers pool-to-mint resolution, Camera QR / NFC / App Link / Share Sheet Token X-Ray reports, 24h sparkline candles, GT score, holder distribution, and recent order flow.
- `/onchain/wallets/{address}/balances?networks=solana` — Powers connected wallet portfolio holdings, USD valuation, and top 24h mover attribution.

## How Solana Mobile is Used

- **Official Template Scaffold:** Created directly via `npx solana-mobile@latest create geckoradar --template kotlin-compose-minimal` using **Kotlin + Jetpack Compose + Material 3** (100% native Android, zero WebView/PWA wrapping).
- **Seeker Connect 0.2.0 (`com.solanamobile:seeker-connect` & `seeker-connect-compose`):** Full MWA 2.0 `connect`, `disconnect`, `signMessages`, and `signAndSendTransactions` flows with R8/ProGuard keep rules for `com.solanamobile.**`, `com.solana.**`, and `com.funkatronics.**`. End-to-end UI and signing flows were verified on **Android 13 + Official Solana Mobile Fake Wallet v2.2.1** (MWA 2.0 / Seed Vault compatible; physical Seeker device testing pending hardware access).
- **Verified App Identity & HTTPS App Links (Digital Asset Links):** Hosts `/.well-known/assetlinks.json` matching the exact SHA-256 certificate fingerprint of our signed release APK (`B0:EB:A8:6B:...:ED:18:50`) and declares `<intent-filter android:autoVerify="true">` for `https://radar-api.94-237-97-125.sslip.io/token/`.
- **Seeker Hardware & Token-2022 Perks:** Strict structured Token-2022 SGT mint-authority + group-member verification & `$SKR` detection via Solana Mainnet RPC + ready-to-publish [`dapp-store/config.yaml`](dapp-store/config.yaml) with `android:allowBackup="false"`.

## Security Verification (Zero Key Leak Guarantee)

Every release build passes `node scripts/check-secrets.mjs`, which scans source files and unpacked `classes*.dex` / `AndroidManifest.xml` / `resources.arsc` inside `app-release.apk` to verify **0** leaked `CG-` CoinGecko API keys or credentials, plus `apksigner verify --print-certs` confirming certificate SHA-256 matches `/.well-known/assetlinks.json`.

## Local Setup & Build

### 1. Run Zero-Leak Backend Proxy
```bash
cd backend
cp .env.example .env.local
# Set COINGECKO_API_KEY in backend/.env.local
npm install
npm run typecheck
npm test
npm start       # Serves http://127.0.0.1:3104
```

### 2. Build & Test Native Android APK
```bash
# Requires JDK 21 and Android SDK (compileSdk 37)
./gradlew testDebugUnitTest assembleRelease
node scripts/check-secrets.mjs
```

### 3. Install & Test with Official Solana Mobile Fake Wallet
```bash
adb install -r -g fakewallet-v1-release.apk
adb install -r -g app/build/outputs/apk/release/app-release.apk
adb shell am start -n com.geckoradar/.MainActivity
```

## License

MIT — Built from scratch during **Long Tail: a CoinGecko API Hackathon on Solana** (Dec 1–15, 2026). *Market & onchain data powered by [CoinGecko API](https://www.coingecko.com/en/api).*
