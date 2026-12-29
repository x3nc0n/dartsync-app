const CACHE = "dartsync-__VERSION__";
const FILES = __FILES__;

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches
      .open(CACHE)
      .then((cache) => cache.addAll(FILES.map((url) => new Request(url, { cache: "reload" }))))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => k.startsWith("dartsync-") && k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener("fetch", (event) => {
  const { request } = event;
  if (request.method !== "GET" || new URL(request.url).origin !== location.origin) return;
  event.respondWith(
    caches.open(CACHE).then(async (cache) => {
      const hit = await cache.match(request, { ignoreSearch: true, ignoreVary: true });
      if (hit) {
        // Media elements ask for byte ranges, which a cached 200 cannot satisfy on its own.
        const range = request.headers.get("range")?.match(/bytes=(\d+)-(\d*)/);
        if (!range) return hit;
        const body = await hit.arrayBuffer();
        const start = Number(range[1]);
        const end = range[2] ? Number(range[2]) : body.byteLength - 1;
        return new Response(body.slice(start, end + 1), {
          status: 206,
          headers: {
            "Content-Type": hit.headers.get("Content-Type") ?? "audio/mpeg",
            "Content-Range": `bytes ${start}-${end}/${body.byteLength}`,
            "Content-Length": String(end - start + 1),
          },
        });
      }
      return fetch(request);
    }),
  );
});
