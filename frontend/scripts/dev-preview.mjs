import {
  cp,
  mkdtemp,
  readFile,
  rm,
  symlink,
  writeFile,
} from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("../", import.meta.url));
const workspace = await mkdtemp(join(tmpdir(), "people-preview-"));
const inputs = [
  "src",
  "messages",
  "dev",
  "package.json",
  "tsconfig.json",
  "next.config.ts",
  "postcss.config.mjs",
];
try {
  for (const input of inputs)
    await cp(join(root, input), join(workspace, input), { recursive: true });
  await symlink(
    join(root, "node_modules"),
    join(workspace, "node_modules"),
    "dir",
  );
  await cp(join(workspace, "dev/app"), join(workspace, "src/app"), {
    recursive: true,
  });
  const page = join(workspace, "src/app/%5F_dev/[[...view]]/page.tsx");
  await writeFile(
    page,
    (await readFile(page, "utf8")).replace(
      "../../../fixtures/preview",
      "../../../../dev/fixtures/preview",
    ),
  );
  await new Promise((resolve, reject) => {
    const child = spawn(
      process.execPath,
      [
        join(root, "node_modules/next/dist/bin/next"),
        "dev",
        "--webpack",
        "--hostname",
        "127.0.0.1",
        "--port",
        process.env.PREVIEW_PORT ?? "3101",
      ],
      {
        cwd: workspace,
        stdio: "inherit",
        env: { ...process.env, NODE_ENV: "development" },
      },
    );
    for (const signal of ["SIGINT", "SIGTERM"])
      process.once(signal, () => child.kill(signal));
    child.on("error", reject);
    child.on("exit", (code) =>
      code ? reject(new Error(`Preview exited with code ${code}`)) : resolve(),
    );
  });
} finally {
  await rm(workspace, { recursive: true, force: true });
}
