/**
 * Kedi Mama — push relay proxy (Vercel Edge Functions)
 *
 * Bazı mobil operatörler `*.workers.dev` alan adını engelliyor. Bu proxy,
 * Vercel'in engellenmeyen alan adı üzerinden gelen istekleri mevcut Cloudflare
 * Worker'ına (tek doğrulama kaynağı) iletir. Sır içermez: yetki doğrulaması
 * Worker tarafında (Firebase ID token + Firestore üyeliği) yapılır.
 */

const UPSTREAM = "https://kedi-mama-push.kedi-mama-push-worker.workers.dev";

export async function forward(request: Request, upstreamPath: string): Promise<Response> {
  const url = new URL(request.url);
  const target = new URL(upstreamPath, UPSTREAM);
  target.search = url.search;

  const headers = new Headers();
  const auth = request.headers.get("authorization");
  if (auth) headers.set("authorization", auth);
  const ct = request.headers.get("content-type");
  if (ct) headers.set("content-type", ct);

  const method = request.method;
  const body = method === "GET" || method === "HEAD" ? undefined : await request.text();

  const res = await fetch(target.toString(), { method, headers, body });
  const text = await res.text();

  return new Response(text, {
    status: res.status,
    headers: {
      "content-type": res.headers.get("content-type") ?? "application/json; charset=utf-8",
    },
  });
}
