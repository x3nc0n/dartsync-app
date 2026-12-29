import { defineConfig } from "vite";

/** Bundles the server with the shared game code into one file that needs no installed packages. */
export default defineConfig({
  publicDir: false,
  build: {
    ssr: "server/main.ts",
    outDir: "out-server",
    target: "node24",
  },
});
