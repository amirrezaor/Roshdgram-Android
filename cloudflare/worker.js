const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, PUT, PATCH, DELETE, OPTIONS",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, prefer, x-client-info, x-upsert",
  "Access-Control-Max-Age": "86400",
  "Cache-Control": "no-store"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json; charset=utf-8" }
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    if (url.pathname === "/health" && request.method === "GET") {
      return json({ service: "roshdgram-api", status: "ok", backend: "supabase" });
    }

    if (!env.SUPABASE_URL || !env.SUPABASE_PUBLISHABLE_KEY) {
      return json({ error: "Backend configuration is incomplete." }, 503);
    }

    const allowedPrefixes = ["/auth/v1/", "/rest/v1/", "/storage/v1/", "/realtime/v1/"];
    if (!allowedPrefixes.some((prefix) => url.pathname.startsWith(prefix))) {
      return json({ error: "Not found." }, 404);
    }

    if (!["GET", "HEAD", "POST", "PUT", "PATCH", "DELETE"].includes(request.method)) {
      return json({ error: "Method not allowed." }, 405);
    }

    const base = env.SUPABASE_URL.replace(/\/$/, "");
    const upstreamUrl = new URL(base + url.pathname + url.search);
    const headers = new Headers(request.headers);

    // The publishable key identifies the project; it is not a user session.
    // Never manufacture an Authorization header from the publishable key.
    headers.set("apikey", env.SUPABASE_PUBLISHABLE_KEY);
    headers.delete("host");
    headers.delete("cf-connecting-ip");

    const upstreamResponse = await fetch(upstreamUrl.toString(), {
      method: request.method,
      headers,
      body: ["GET", "HEAD"].includes(request.method) ? undefined : request.body,
      redirect: "manual"
    });

    const responseHeaders = new Headers(upstreamResponse.headers);
    for (const [name, value] of Object.entries(CORS_HEADERS)) {
      responseHeaders.set(name, value);
    }

    return new Response(upstreamResponse.body, {
      status: upstreamResponse.status,
      statusText: upstreamResponse.statusText,
      headers: responseHeaders
    });
  }
};
