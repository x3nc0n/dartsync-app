import { createHash, randomBytes, timingSafeEqual } from "node:crypto";
import { readFile } from "node:fs/promises";
import { createServer as createHttp, type IncomingMessage, type ServerResponse } from "node:http";
import { extname, join, normalize, sep } from "node:path";
import * as valid from "./validate";
import type { Venue } from "./venue";

export interface Options {
  venue: Venue;
  name: string;
  password: string;
  /** Built web app and dashboard; omit to serve the API only. */
  webDir?: string;
  adminDir?: string;
}

const MAX_BODY = 4 * 1024 * 1024;
const SESSION_MS = 12 * 60 * 60_000;
const ATTEMPTS = 10;
const ATTEMPT_WINDOW_MS = 5 * 60_000;
const CSP = "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self' http: https:";

const TYPES: Record<string, string> = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json",
  ".webmanifest": "application/manifest+json",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".ico": "image/x-icon",
  ".mp3": "audio/mpeg",
  ".woff2": "font/woff2",
  ".woff": "font/woff",
};

class HttpError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

const digest = (value: string) => createHash("sha256").update(value).digest();

async function body(request: IncomingMessage): Promise<Record<string, unknown>> {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of request) {
    size += (chunk as Buffer).length;
    if (size > MAX_BODY) throw new HttpError(413, "Too large");
    chunks.push(chunk as Buffer);
  }
  if (!size) return {};
  try {
    return valid.object(JSON.parse(Buffer.concat(chunks).toString("utf8")), "request");
  } catch {
    throw new HttpError(400, "Invalid request");
  }
}

export function createServer({ venue, name, password, webDir, adminDir }: Options) {
  const sessions = new Map<string, number>();
  const failures = new Map<string, { count: number; until: number }>();

  /** Slows down guessing of the password and pairing codes. Returns a function that records a failure. */
  function limit(request: IncomingMessage) {
    const key = request.socket.remoteAddress ?? "";
    const entry = failures.get(key);
    if (entry && entry.until > Date.now() && entry.count >= ATTEMPTS) throw new HttpError(429, "Too many attempts. Wait a few minutes.");
    return () => {
      const current = failures.get(key);
      if (current && current.until > Date.now()) current.count++;
      else failures.set(key, { count: 1, until: Date.now() + ATTEMPT_WINDOW_MS });
    };
  }

  const bearer = (request: IncomingMessage) => request.headers.authorization?.replace(/^Bearer /, "") ?? "";

  async function api(request: IncomingMessage, path: string, query: URLSearchParams): Promise<unknown> {
    const route = `${request.method} ${path}`;

    if (route === "GET health") return { app: "dartsync", venue: name };

    if (route === "POST pair") {
      const failed = limit(request);
      const input = await body(request);
      const platform = input.platform === "android" ? "android" : "web";
      const paired = venue.pair(String(input.code), valid.text(input.name, "board name", 32), platform);
      if (!paired) {
        failed();
        throw new HttpError(403, "That code is wrong or has expired");
      }
      return paired;
    }

    if (route === "POST sync" || route === "PUT live") {
      const board = venue.authenticate(bearer(request));
      if (!board) throw new HttpError(401, "Unknown board");
      const input = await body(request);
      if (route === "POST sync") {
        venue.apply(board, valid.array(input.ops, "changes", 10_000));
        return { players: venue.players(), history: venue.history() };
      }
      const match = input.match ? valid.object(input.match, "match") : null;
      venue.setLive(board, {
        boardConnected: input.boardConnected === true,
        match: match && { config: valid.matchConfig(match.config), events: valid.events(match.events) },
      });
      return {};
    }

    if (route === "POST admin/login") {
      const failed = limit(request);
      const input = await body(request);
      if (!timingSafeEqual(digest(String(input.password)), digest(password))) {
        failed();
        throw new HttpError(403, "Wrong password");
      }
      const token = randomBytes(32).toString("base64url");
      sessions.set(token, Date.now() + SESSION_MS);
      return { token, venue: name };
    }

    if (!path.startsWith("admin/")) throw new HttpError(404, "Not found");
    if (!((sessions.get(bearer(request)) ?? 0) > Date.now())) throw new HttpError(401, "Sign in again");

    const [, section, id, action] = path.split("/");
    const input = request.method === "POST" ? await body(request) : {};
    switch (`${request.method} ${section}${id ? "/:id" : ""}${action ? `/${action}` : ""}`) {
      case "GET overview":
        return { venue: name, boards: venue.boards(), totals: venue.totals() };
      case "GET players": {
        const days = Number(query.get("days"));
        return { players: venue.players(days > 0 ? Date.now() - days * 86_400_000 : undefined) };
      }
      case "POST players":
        venue.createPlayer(valid.text(input.name, "name", 16));
        return {};
      case "POST players/:id":
        venue.renamePlayer(id, valid.text(input.name, "name", 16));
        return {};
      case "DELETE players/:id":
        venue.deletePlayer(id);
        return {};
      case "POST players/:id/merge":
        if (!venue.merge(id, valid.text(input.into, "player"))) throw new HttpError(400, "Those players can't be merged");
        return {};
      case "GET matches":
        return { history: venue.history() };
      case "POST codes":
        return venue.pairingCode();
      case "POST boards/:id":
        venue.renameBoard(id, valid.text(input.name, "name", 32));
        return {};
      case "DELETE boards/:id":
        venue.removeBoard(id);
        return {};
      case "GET export":
        return venue.backup();
      case "POST reset":
        venue.reset();
        return {};
      case "POST import":
        venue.import(input);
        return {};
      default:
        throw new HttpError(404, "Not found");
    }
  }

  async function file(root: string, path: string, response: ServerResponse) {
    const full = normalize(join(root, path.endsWith("/") || !path ? `${path}index.html` : path));
    if (!full.startsWith(normalize(root + sep))) throw new HttpError(404, "Not found");
    const data = await readFile(full).catch(() => {
      throw new HttpError(404, "Not found");
    });
    response.writeHead(200, {
      "Content-Type": TYPES[extname(full)] ?? "application/octet-stream",
      // Built assets have content hashes in their names; everything else must be revalidated.
      "Cache-Control": /[\\/]assets[\\/]/.test(full) ? "public, max-age=31536000, immutable" : "no-cache",
    });
    response.end(data);
  }

  return createHttp(async (request, response) => {
    response.setHeader("X-Content-Type-Options", "nosniff");
    response.setHeader("Referrer-Policy", "no-referrer");
    try {
      const url = new URL(request.url ?? "/", "http://venue");
      if (url.pathname.startsWith("/api/v1/")) {
        // Boards can be web apps hosted elsewhere. Every request carries its own token, never cookies.
        response.setHeader("Access-Control-Allow-Origin", "*");
        response.setHeader("Cache-Control", "no-store");
        if (request.method === "OPTIONS") {
          response.writeHead(204, {
            "Access-Control-Allow-Methods": "GET, POST, PUT, DELETE",
            "Access-Control-Allow-Headers": "Authorization, Content-Type",
            "Access-Control-Allow-Private-Network": "true",
            "Access-Control-Max-Age": "86400",
          });
          return response.end();
        }
        const result = await api(request, url.pathname.slice("/api/v1/".length), url.searchParams);
        response.writeHead(200, { "Content-Type": "application/json" });
        return response.end(JSON.stringify(result));
      }

      if (request.method !== "GET" && request.method !== "HEAD") throw new HttpError(405, "Method not allowed");
      response.setHeader("Content-Security-Policy", CSP);
      const path = decodeURIComponent(url.pathname);
      if (path === "/admin") {
        response.writeHead(308, { Location: "/admin/" });
        return response.end();
      }
      if (path.startsWith("/admin/") && adminDir) return await file(adminDir, path.slice("/admin/".length), response);
      if (webDir) return await file(webDir, path.slice(1), response);
      throw new HttpError(404, "Not found");
    } catch (error) {
      const status = error instanceof HttpError ? error.status : error instanceof valid.Invalid || error instanceof URIError ? 400 : 500;
      if (status === 500) console.error(error);
      if (response.headersSent) return response.end();
      response.writeHead(status, { "Content-Type": "application/json" });
      response.end(JSON.stringify({ error: status === 500 ? "Something went wrong" : (error as Error).message }));
    }
  });
}
