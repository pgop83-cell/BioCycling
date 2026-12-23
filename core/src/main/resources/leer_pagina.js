(function () {
  var cut = function (s) { return (s || '').replace(/\s+/g, ' ').trim().slice(0, 120); };
  var tables = [].slice.call(document.querySelectorAll('table,[role=table],[role=grid]')).slice(0, 40).map(function (t) {
    var rows = [].slice.call(t.querySelectorAll('tr,[role=row]')).slice(0, 60);
    return rows.map(function (r) {
      return [].slice.call(r.querySelectorAll('th,td,[role=cell],[role=gridcell],[role=columnheader],[role=rowheader]')).slice(0, 20).map(function (c) { return cut(c.textContent); });
    });
  }).filter(function (t) { return t.length > 1; });
  // textContent y no innerText: muchas webs dejan la geometría dentro de un desplegable cerrado.
  var lines = [], walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null), n, total = 0;
  while ((n = walk.nextNode()) && total < 200000) {
    var tag = n.parentNode && n.parentNode.nodeName;
    if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT') continue;
    var s = cut(n.nodeValue);
    if (s) { lines.push(s); total += s.length; }
  }
  return JSON.stringify({ url: location.href, title: cut(document.title), tables: tables, lines: lines });
})()
