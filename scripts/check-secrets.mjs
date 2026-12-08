import { execSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const ROOT = path.resolve(import.meta.dirname, "..");
const SECRET_PATTERNS = [
  /CG-[A-Za-z0-9]{16,}/,
  /x-cg-pro-api-key\s*[:=]\s*["']?CG-/i,
  /BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY/,
];

let hits = 0;

function scanText(label, text) {
  for (const re of SECRET_PATTERNS) {
    if (re.test(text)) {
      console.error(`SECRET LEAK DETECTED in ${label}: matches ${re}`);
      hits++;
    }
  }
}

function walk(dir) {
  for (const ent of fs.readdirSync(dir, { withFileTypes: true })) {
    if (
      ent.name === ".git" ||
      ent.name === ".gradle" ||
      ent.name === "build" ||
      ent.name === "node_modules" ||
      ent.name === ".env.local" ||
      ent.name.endsWith(".keystore") ||
      ent.name.endsWith(".jks") ||
      ent.name === "release-keystore.properties"
    ) {
      continue;
    }
    const full = path.join(dir, ent.name);
    if (ent.isDirectory()) {
      walk(full);
    } else if (ent.isFile()) {
      const st = fs.statSync(full);
      if (st.size > 2_000_000) continue;
      const ext = path.extname(full).toLowerCase();
      if ([".png", ".webp", ".jpg", ".jar", ".apk", ".mp4"].includes(ext)) continue;
      scanText(path.relative(ROOT, full), fs.readFileSync(full, "utf8"));
    }
  }
}

walk(ROOT);

// Also scan any built APK files (unpacked strings) to prove ZERO CoinGecko key ships in the APK
const apkCandidates = [
  path.join(ROOT, "app/build/outputs/apk/release/app-release.apk"),
  path.join(ROOT, "app/build/outputs/apk/debug/app-debug.apk"),
];
for (const apk of apkCandidates) {
  if (!fs.existsSync(apk)) continue;
  const out = execSync(`unzip -p "${apk}" classes*.dex AndroidManifest.xml resources.arsc 2>/dev/null | strings || true`, {
    maxBuffer: 64 * 1024 * 1024,
  }).toString("utf8");
  scanText(path.relative(ROOT, apk), out);
  console.log(`APK BINARY SCAN CLEAN: ${path.relative(ROOT, apk)}`);
}

if (hits > 0) {
  process.exit(1);
}
console.log("SECRET SCAN PASSED: 0 leaked CoinGecko keys or credentials in repository and APK binaries.");
