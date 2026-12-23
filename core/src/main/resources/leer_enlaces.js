(function () {
  return JSON.stringify([].slice.call(document.querySelectorAll('a[href]')).map(function (a) {
    var u = a.href, m = /[?&]uddg=([^&]+)/.exec(u);
    if (m) u = decodeURIComponent(m[1]);
    return { url: u, text: (a.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 160) };
  }).filter(function (l) {
    return l.text && /^https:/.test(l.url) && new URL(l.url).hostname.indexOf('duckduckgo') < 0;
  }).slice(0, 80));
})()
