/**
 * pixiv 原图反代（Cloudflare Worker）
 *
 * 相比公共镜像 pixiv.re，自己托管的好处：
 *   - 缓存只留 60 秒，作品改图后很快能拿到新版本（pixiv.re 缓存一年，会吐旧图）
 *   - 请求路径、状态码、错误都在自己手里
 *
 * 请求格式（与 pixiv.re 完全兼容）：
 *   https://<你的worker>.workers.dev/82775556.jpg
 *   https://<你的worker>.workers.dev/153305913-3.jpg
 *
 * 部署：Workers & Pages → Create → Worker → 粘贴本文件 → Deploy
 */

const REFERER = "https://www.pixiv.net/";
const UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
  "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

// 秒：短缓存，宁可多回源几次，也不要给用户旧的图
const IMG_TTL = 60;
const META_TTL = 600;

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

    try {
      // 1) 拿原图地址（pixiv 官方接口，Worker 出去访问没问题）
      const metaResp = await fetch(`https://www.pixiv.net/ajax/illust/${id}`, {
        headers: { Referer: REFERER, "User-Agent": UA, Accept: "application/json" },
        cf: { cacheTtl: META_TTL, cacheEverything: true },
      });

      if (!metaResp.ok) {
        return new Response(`illust meta ${metaResp.status}`, { status: 502 });
      }

      const meta = await metaResp.json();
      let original = meta && meta.body && meta.body.urls && meta.body.urls.original;
      if (!original) {
        // R-18 等作品在未登录态下 original 为空
        return new Response("original url unavailable", { status: 404 });
      }

      // 2) 多图：original 形如 ..._p0_master1200.jpg，页码从 1 开始
      if (page) {
        const p = Math.max(1, parseInt(page, 10)) - 1;
        original = original.replace(/_p\d+/, `_p${p}`);
      }

      // 3) 回源，必须带 Referer
      const img = await fetch(original, {
        headers: { Referer: REFERER, "User-Agent": UA },
        cf: { cacheEverything: false },
      });

      if (!img.ok) {
        return new Response(`origin ${img.status}`, { status: img.status });
      }

      const res = new Response(img.body, {
        headers: {
          "Content-Type": img.headers.get("Content-Type") || `image/${ext}`,
          "Cache-Control": `public, max-age=${IMG_TTL}`,
          "Access-Control-Allow-Origin": "*",
          "X-Pixiv-Source": "self-hosted",
        },
      });

      ctx.waitUntil(cache.put(cacheKey, res.clone()));
      return res;
    } catch (e) {
      return new Response(`worker error: ${e && e.message ? e.message : e}`, { status: 500 });
    }
  },
};