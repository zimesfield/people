import { readdir, readFile, access } from "node:fs/promises";
import { join } from "node:path";
import assert from "node:assert/strict";

const markers = [
  "F1_FIXTURE_COPPER_",
  "Copperleaf Studio",
  "Birchway Workshop",
  "Development preview · Fictional data",
];
await access(".next/BUILD_ID");
let scanned = 0;
async function scan(directory) {
  for (const entry of await readdir(directory, { withFileTypes: true })) {
    const path = join(directory, entry.name);
    if (entry.isDirectory()) {
      await scan(path);
      continue;
    }
    if (!entry.isFile()) continue;
    assert(!path.includes("__dev"), `Preview route artifact: ${path}`);
    if (!/\.(?:js|mjs|json|html|rsc|txt|map)$/.test(path)) continue;
    const content = await readFile(path, "utf8");
    assert(
      !markers.some((marker) => content.includes(marker)),
      `Fixture marker found in ${path}`,
    );
    scanned += 1;
  }
}
await scan(".next/server");
await scan(".next/static");
const routes = await readFile(".next/server/app-paths-manifest.json", "utf8");
assert(
  !routes.includes("/__dev"),
  "Production route manifest contains preview routes",
);
console.log(
  `Checked ${scanned} production artifacts and the application route manifest.`,
);
