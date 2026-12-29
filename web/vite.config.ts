import { createHash } from "node:crypto";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join, relative } from "node:path";
import preact from "@preact/preset-vite";
import { defineConfig } from "vitest/config";
import type { Plugin } from "vite";

const walk = (dir: string): string[] =>
  readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? walk(path) : [path];
  });

/** Writes sw.js with every built file precached, so the app works with no server or network. */
function serviceWorker(): Plugin {
  let outDir = "";
  return {
    name: "dartsync-sw",
    apply: "build",
    configResolved: (c) => void (outDir = join(c.root, c.build.outDir)),
    closeBundle: {
      order: "post",
      async handler() {
        const { writeFile } = await import("node:fs/promises");
        const files = walk(outDir)
          .filter((f) => !f.endsWith("sw.js") && !f.endsWith("staticwebapp.config.json"))
          .sort();
        const hash = createHash("sha256");
        files.forEach((f) => hash.update(readFileSync(f)));
        const urls = ["./", ...files.map((f) => `./${relative(outDir, f).replaceAll("\\", "/")}`)];
        const template = readFileSync("scripts/sw.template.js", "utf8");
        await writeFile(
          join(outDir, "sw.js"),
          template.replace("__VERSION__", hash.digest("hex").slice(0, 10)).replace("__FILES__", JSON.stringify(urls)),
        );
      },
    },
  };
}

export default defineConfig({
  base: "./",
  plugins: [preact(), serviceWorker()],
  build: { outDir: "out", target: "es2022" },
  test: { include: ["tests/**/*.test.ts"] },
});
