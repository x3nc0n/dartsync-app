const KEY = "dartsync.admin";

export const session = {
  get token() {
    return sessionStorage.getItem(KEY);
  },
  set token(value: string | null) {
    if (value) sessionStorage.setItem(KEY, value);
    else sessionStorage.removeItem(KEY);
  },
  onExpired: () => {},
};

export async function api<T>(path: string, method = "GET", body?: unknown): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`../api/v1/${path}`, {
      method,
      headers: { "Content-Type": "application/json", ...(session.token ? { Authorization: `Bearer ${session.token}` } : {}) },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new Error("Can't reach the server");
  }
  if (response.status === 401) {
    session.token = null;
    session.onExpired();
  }
  const reply = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(reply.error ?? `Request failed (${response.status})`);
  return reply as T;
}
