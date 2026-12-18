/**
 * pixiv 原图反代（Cloudflare Worker）
 *
 * 用途：绕开 i.pximg.net 的 Referer 校验 + 给 App 一个稳定的自家域名。
 * 部署：wrangler deploy，或者在 Cloudflare 控制台新建 Worker 粘贴此文件。
 *
 * 请求格式（与 pixiv.re 完全兼容）：
 *   https://img.yourdomain.com/82775556.jpg
 *   https://img.yourdomain.com/78286152-2.png
 */

const REFERER = "https://www.pixiv.net/";
const UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
  "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

export default {
  async fetch(request) {
    const url = new URL(request.url);
    const m = url.pathname.match(/^\/(\d{4,12})(?:-(\d{1,3}))?\.(jpg|png|gif)$/i);
    if (!m) {
      return new Response("bad path: /{illustId}[-{page}].{jpg|png|gif}", { status: 400 });
    }

    const id = m[1];
    const page = m[2];
    const ext = m[3].toLowerCase();

    // 1. 元信息拿原图地址
    const metaResp = await fetch(`https://www.pixiv.net/ajax/illust/${id}`, {
      headers: { Referer: REFERER, "User-Agent": UA, Accept: "application/json" },
    });
    if (!metaResp.ok) {
      return new Response("illust meta unavailable", { status: 502 });
    }

    let original;
    try {
      const meta = await metaResp.json();
      original = meta && meta.body && meta.body.urls && meta.body.urls.original;
    } catch (e) {
      original = null;
    }
    if (!original) return new Response("illust not found", { status: 404 });

    // 2. 多图：original 形如 ..._p0_master1200.jpg，页码从 0 开始
    if (page) {
      const p = Math.max(1, parseInt(page, 10)) - 1;
      original = original.replace(/_p\d+/, `_p${p}`);
    }

    // 3. 回源（必须带 Referer）
    const img = await fetch(original, {
      headers: { Referer: REFERER, "User-Agent": UA },
      cf: { cacheEverything: true, cacheTtl: 86400 },
    });
    if (!img.ok) {
      return new Response("origin rejected", { status: img.status });
    }

    return new Response(img.body, {
      headers: {
        "Content-Type": img.headers.get("Content-Type") || `image/${ext}`,
        "Cache-Control": "public, max-age=86400",
        "Access-Control-Allow-Origin": "*",
      },
    });
  },
};