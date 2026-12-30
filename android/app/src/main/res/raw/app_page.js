// Runs before the page's own code, inside the app only. A WebView cannot save blob: links, so hand them to Android.
(() => {
  const files = window.StickerFiles;
  if (!files) return;
  delete window.StickerFiles;
  const STEP = 3 * 64 * 1024; // whole base64 groups
  const base64 = (bytes) => {
    let s = '';
    for (let i = 0; i < bytes.length; i += 8192) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
    return btoa(s);
  };
  let last = Promise.resolve();
  const save = (url, name) => {
    const read = fetch(url).then((r) => r.arrayBuffer()); // now, before the page takes the address back
    read.catch(() => {});
    last = last.then(async () => {
      const all = new Uint8Array(await read);
      if (!files.begin(name, all.length)) return;
      for (let i = 0; i < all.length; i += STEP) if (!files.piece(base64(all.subarray(i, i + STEP)))) return;
      files.end();
    }).catch((e) => console.warn('save failed', e));
  };
  const take = (a) => a.hasAttribute('download') && a.href.startsWith('blob:') && (save(a.href, a.download), true);
  const click = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () { if (!take(this)) click.call(this); };
  addEventListener('click', (e) => { const a = e.target instanceof Element && e.target.closest('a[download]'); if (a && take(a)) e.preventDefault(); }, true);
})();
