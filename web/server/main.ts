import { randomBytes } from "node:crypto";
import { mkdirSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { createServer } from "./app";
import { Venue } from "./venue";

const here = dirname(fileURLToPath(import.meta.url));
const env = process.env;
const port = Number(env.PORT || 8080);
const data = resolve(env.DATA_DIR || "data");
mkdirSync(data, { recursive: true });

let password = env.ADMIN_PASSWORD;
if (!password) {
  password = randomBytes(9).toString("base64url");
  console.log(`ADMIN_PASSWORD is not set. Dashboard password until the next restart: ${password}`);
}

const venue = new Venue(join(data, "venue.db"));
const server = createServer({
  venue,
  name: env.VENUE_NAME || "DartSync venue",
  password,
  webDir: resolve(env.WEB_DIR || join(here, "../out")),
  adminDir: resolve(env.ADMIN_DIR || join(here, "admin")),
});

server.listen(port, () => console.log(`DartSync venue server on port ${port}; dashboard at /admin/`));

for (const signal of ["SIGINT", "SIGTERM"]) {
  process.on(signal, () => {
    server.closeAllConnections();
    server.close(() => {
      venue.close();
      process.exit(0);
    });
  });
}
