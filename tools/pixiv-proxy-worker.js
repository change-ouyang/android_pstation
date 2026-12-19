/**
 * pixiv 原图反代（Cloudflare Worker）
 *
 * 三级上游，逐级回退：
 *   1) pixiv 官方 ajax + 匿名 cookie → i.pximg.net 原图（最准确，但 CF 出口常被 403）
 *   2) pixiv.re / pixiv.cat / pixiv.nl 三镜像并发竞速，谁先出图用谁
 *   3) 都没成 → 502
 *
 * 自己的缓存只有 60 秒，作品改图后很快能拿到新版；回源时带时间戳，绕开镜像的一年缓存。
 *
 * 请求格式：
 *   https://<你的域名>/82775556.jpg
 *   https://<你的域名>/153305913-3.jpg
 */

const REFERER = "https://www.pixiv.net/";
const UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
  "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

const IMG_TTL = 60;
const COOKIE_TTL = 1800;
// 超过这个体积就不进 Worker 缓存，避免大对象占内存
const CACHE_MAX_BYTES = 8 * 1024 * 1024;

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const m = url.pathname.match(/^\/(\d{4,12})(?:-(\d{1,3}))?\.(jpg|png|gif)$/i);
    if (!m) {
      return new Response(
        "usage: /{illustId}[-{page}].{jpg|png|gif}\n例: /82775556.jpg  /153305913-3.jpg",
        { status: 400, headers: { "Content-Type": "text/plain; charset=utf-8" } },
      );
    }

    const id = m[1];
    const page = m[2];
    const ext = m[3].toLowerCase();

    const cache = caches.default;
    const cacheKey = new Request(url.toString(), request);

    const hit = await cache.match(cacheKey);
    if (hit) return hit;

    const img = (await fromOfficial(id, page, ctx)) || (await fromMirrors(id, page, ext));

    if (!img) {
      return new Response("upstream failed: official blocked and all mirrors failed", {
        status: 502,
        headers: { "Content-Type": "text/plain; charset=utf-8" },
      });
    }

    const res = new Response(img.buffer, {
      headers: {
        "Content-Type": img.type,
        "Cache-Control": `public, max-age=${IMG_TTL}`,
        "Access-Control-Allow-Origin": "*",
        "X-Pixiv-Source": img.source,
      },
    });

    // 注意：响应体必须已经读成 ArrayBuffer 再 clone，
    // 直接对 fetch 的流做 clone + cache.put 会让大图被截断（CF 对流式 tee 有缓冲上限）
    if (img.buffer.byteLength <= CACHE_MAX_BYTES) {
      ctx.waitUntil(cache.put(cacheKey, res.clone()));
    }
    return res;
  },
};

/** 官方接口：拿原图直链再回源；被挡就返回 null */
async function fromOfficial(id, page, ctx) {
  try {
    const cookie = await getAnonCookie(ctx);
    const headers = {
      "User-Agent": UA,
      Referer: REFERER,
      Accept: "application/json",
    };
    if (cookie) headers.Cookie = cookie;

    const metaResp = await fetch(`https://www.pixiv.net/ajax/illust/${id}`, { headers });
    if (!metaResp.ok) return null;

    const meta = await metaResp.json();
    let original = meta && meta.body && meta.body.urls && meta.body.urls.original;
    if (!original) return null;

    if (page) {
      const p = Math.max(1, parseInt(page, 10)) - 1;
      original = original.replace(/_p\d+/, `_p${p}`);
    }

    const img = await fetch(original, {
      headers: { "User-Agent": UA, Referer: REFERER },
    });
    if (!img.ok) return null;

    return {
      buffer: await img.arrayBuffer(),
      type: img.headers.get("Content-Type") || "image/jpeg",
      source: "official",
    };
  } catch {
    return null;
  }
}

/**
 * 镜像按顺序尝试：pixiv.cat / pixiv.nl 内容稳定（实测与官方一致），
 * pixiv.re 快但缓存里会混旧版本，所以放最后兜底。
 */
async function fromMirrors(id, page, ext) {
  const suffix = page ? `-${page}` : "";
  const bust = Date.now();

  const hosts = ["pixiv.cat", "pixiv.nl", "pixiv.re"];

  for (const host of hosts) {
    try {
      const r = await fetch(`https://${host}/${id}${suffix}.${ext}?v=${bust}`, {
        headers: { "User-Agent": UA, Referer: REFERER },
      });
      const type = r.headers.get("Content-Type") || "";
      if (r.ok && type.startsWith("image/")) {
        return { buffer: await r.arrayBuffer(), type, source: host };
      }
    } catch {
      // 换下一个
    }
  }
  return null;
}

/** 匿名访问首页拿一份 cookie，缓存半小时 */
async function getAnonCookie(ctx) {
  const cache = caches.default;
  const key = new Request("https://internal.pixiv-cookie/anon");

  const hit = await cache.match(key);
  if (hit) return await hit.text();

  const home = await fetch("https://www.pixiv.net/", {
    headers: { "User-Agent": UA, Accept: "text/html" },
  });

  const list =
    typeof home.headers.getSetCookie === "function" ? home.headers.getSetCookie() : [];
  const cookie = list.map((c) => c.split(";")[0]).join("; ");

  if (cookie) {
    ctx.waitUntil(
      cache.put(
        key,
        new Response(cookie, {
          headers: { "Cache-Control": `public, max-age=${COOKIE_TTL}` },
        }),
      ),
    );
  }
  return cookie;
}