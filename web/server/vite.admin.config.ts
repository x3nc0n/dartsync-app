import preact from "@preact/preset-vite";
import { defineConfig } from "vite";

export default defineConfig({
  root: "server/admin",
  base: "./",
  plugins: [preact()],
  build: { outDir: "../../out-server/admin", emptyOutDir: true, target: "es2022" },
});
