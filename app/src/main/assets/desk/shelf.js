'use strict'
// Books and cinema. Uses the tools of desk.js, which is loaded after this file.

/** A page that must not be drawn again by itself: a book that is being read, or a search. */
let staying = false
const busyHere = () => staying

// ---------- pictures ----------

const covers = new Map()
/** Pictures are asked for one at a time and only when they are in view, so that a click never waits behind a whole shelf. */
const waiting = []; let fetching = false
const eye = new IntersectionObserver(list => { list.forEach(e => { if (e.isIntersecting) { eye.unobserve(e.target); waiting.push(e.target) } }); fetchArt() }, { rootMargin: '200px' })
async function fetchArt() { if (fetching) return; fetching = true
  for (let box; box = waiting.shift();) if (box.isConnected) await box.load()
  fetching = false }
function art(what, id, none) {
  const box = el('div', { class: 'art' }), key = what + id, put = src => src ? box.replaceChildren(el('img', { src, alt: '' })) : none?.(box)
  if (covers.has(key)) { put(covers.get(key)); return box }
  box.load = async () => { try { const d = await ask(what, { id }), src = d && `data:image/${d.startsWith('UklG') ? 'webp' : d.startsWith('iVBO') ? 'png' : 'jpeg'};base64,${d}`; if (covers.size > 400) covers.clear(); covers.set(key, src); put(src) } catch { none?.(box) } }
  eye.observe(box); return box
}
const tones = ['#6b4630', '#1f5b5c', '#7a2e4d', '#2c5e35', '#9c3d22', '#3b332c', '#8a5a00'], tone = t => 'tone' + [...t].reduce((n, c) => (n * 31 + c.charCodeAt(0)) >>> 0, 7) % tones.length

// ---------- books ----------

const bookCover = b => el('div', { class: `cover ${tone(b.title)}` + (b.pdf ? ' pdf' : '') }, art('cover', b.id), b.pdf ? el('div', { class: 'name behind' }, b.title) : el('div', { class: 'name' }, el('b', {}, b.title), el('span', {}, b.author)))
const read = b => b.finished ? 'Finished' : !b.place ? '' : b.pdf ? `Page ${b.place + 1} of ${b.pages}` : `${Math.floor(100 * b.place / b.pages)}% read`
const onShelf = b => el('button', { class: 'tile', onclick: () => show('books', b.id) }, bookCover(b), el('b', {}, b.title), el('span', { class: 'quiet' }, read(b) || b.author || `${b.pages} pages`))

async function books(id) {
  views.books.keep = id ? [id] : []; staying = !!id
  if (id) return readBook(id)
  const { list } = await ask('books'), box = el('input', { type: 'search', placeholder: 'Search titles and authors', 'aria-label': 'Search titles and authors' }), body = el('div', { class: 'body' })
  const draw = () => { const q = box.value.trim().toLowerCase(), some = list.filter(b => !q || (b.title + ' ' + b.author).toLowerCase().includes(q)), now = q ? [] : some.filter(b => b.place > 0 && !b.finished).sort((a, b) => b.opened - a.opened).slice(0, 8)
    const shelf = (title, l, none) => l.length || none ? part(title, l.length ? el('div', { class: 'shelf' }, l.map(onShelf)) : el('p', { class: 'quiet' }, none)) : null
    body.replaceChildren(...[box, shelf('Keep reading', now), shelf('Your PDFs', some.filter(b => b.pdf), q ? '' : 'Add your own PDF on the phone, under Books.'), shelf('Philosophy', some.filter(b => b.shelf === 'philosophy')), shelf('Self-help and life stories', some.filter(b => b.shelf === 'self')), !some.length && el('p', { class: 'quiet' }, 'Nothing was found.')].filter(Boolean)); if (q) box.focus() }
  box.addEventListener('input', draw); draw(); return page('books', 'Books', body)
}

const unpack = async t => text(new Uint8Array(await new Response(new Blob([from64(t)]).stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer()))
const markNames = ['Yellow', 'Green', 'Pink', 'Orange'], svg = (name, set = {}, ...inside) => { const e = document.createElementNS('http://www.w3.org/2000/svg', name); for (const [k, v] of Object.entries(set)) e.setAttribute(k, v); e.append(...inside); return e }
/** The lines of a drawing. A place is a part of the width and height, 0 to 10,000. */
const strokes = (shape, ratio) => shape.split('\n').filter(Boolean).map(l => { const [color, width, points] = l.split(';'), p = points.split(' ').map(x => x.split(',').map(Number)).map(([x, y]) => [x, y * ratio]); return p.length === 1 ? svg('circle', { cx: p[0][0], cy: p[0][1], r: width / 2, class: 'dot pen' + color }) : svg('polyline', { points: p.map(x => x.join()).join(' '), 'stroke-width': width, class: 'pen pen' + color }) })
const dots = (onpick, chosen, names = markNames, cls = 'mark') => el('span', { class: 'dots' }, names.map((n, i) => el('button', { type: 'button', class: `spot ${cls}${i}`, title: n, 'aria-label': n, 'aria-pressed': String(chosen === i), onclick: () => onpick(i) })))

/** Colour and note of one mark. */
function markDialog(book, m, done) { let color = m.color || 0; const note = el('textarea', { rows: '4', 'aria-label': 'Note' }); note.value = m.note || ''; const pick = el('div'), draw = () => pick.replaceChildren(dots(i => { color = i; draw() }, color)); draw()
  dialog('books', close => el('form', { onsubmit: async e => { e.preventDefault(); if (await tryTo(async () => { const r = await ask('save-mark', { ...m, book: book.id, color, note: note.value }); m.id = r.id; m.color = color; m.note = note.value.trim() })) { close(); done(m) } } }, el('h1', {}, 'Highlight'), m.text && el('p', { class: 'said' }, m.text.slice(0, 400)), pick, field('Note', note),
    el('div', { class: 'buttons' }, el('button', { class: 'do' }, 'Save'), el('button', { type: 'button', class: 'link', onclick: close }, 'Cancel'), m.id && el('button', { type: 'button', class: 'link', onclick: async () => { if (await tryTo(() => ask('delete-mark', { id: m.id }))) { close(); done(null) } } }, 'Delete')))); note.focus() }

async function readBook(id) {
  const b = await ask('book', { id }); if (b.pdf) return readPdf(b)
  const lines = (await unpack(b.words)).split('\n').filter(Boolean), blocks = lines.map(l => { const level = l.startsWith('# ') ? 1 : l.startsWith('## ') ? 2 : 0, italics = []; let t = '', from = -1; for (const c of level ? l.slice(level + 1) : l) { if (c === '\u0002') from = t.length; else if (c === '\u0003') { if (from >= 0) italics.push([from, t.length]); from = -1 } else t += c === '\u000b' ? '\n' : c } return { level, text: t, italics } })
  const marks = b.marks, sheet = el('article', { class: 'sheet' }), nodes = [], bar = el('div', { class: 'pick', role: 'toolbar', 'aria-label': 'Highlight' }), done = el('span', { class: 'quiet' })
  /** One paragraph with everything marked in it. Its words are only ever put in as text. */
  const paint = i => { const { level, text: t, italics } = blocks[i], here = marks.filter(m => m.place === i), high = here.filter(m => m.kind === 'highlight'), cuts = [...new Set([0, t.length, ...italics.flat(), ...high.flatMap(m => [m.start, m.end])])].filter(x => x >= 0 && x <= t.length).sort((x, y) => x - y)
    const p = el(level === 1 ? 'h2' : level === 2 ? 'h3' : 'p', { class: 'words', dir: 'auto' }, cuts.slice(0, -1).map((a, n) => { const z = cuts[n + 1], m = high.findLast(m => m.start <= a && m.end >= z), it = italics.some(([x, y]) => x <= a && y >= z), piece = t.slice(a, z); let e = it ? el('i', {}, piece) : piece; if (m) e = el('mark', { class: 'mark' + (m.color || 0), title: m.note || 'Click to change', onclick: () => { if (getSelection().isCollapsed) markDialog(b, m, r => { if (!r) marks.splice(marks.indexOf(m), 1); paint(i) }) } }, e); return e }))
    if (/^\[[A-Z\d]{1,3}]/.test(t)) p.classList.add('foot')
    const box = el('div', { class: 'block' }, p, high.filter(m => m.note).map(m => el('button', { class: 'noted mark' + (m.color || 0), onclick: () => markDialog(b, m, r => { if (!r) marks.splice(marks.indexOf(m), 1); paint(i) }) }, m.note)), here.filter(m => m.kind === 'drawing').map(m => svg('svg', { viewBox: `0 0 10000 ${Math.round(10000 / 1.35)}`, class: 'drawn', role: 'img', 'aria-label': 'Drawing' }, ...strokes(m.shape, 1 / 1.35))))
    box.dataset.n = i; nodes[i]?.replaceWith(box); nodes[i] = box; return box }
  sheet.append(el('div', { class: 'front' }, bookCover(b)), ...blocks.map((_, i) => paint(i)), el('p', { class: 'quiet' }, b.end))
  // What is chosen with the mouse can reach over several paragraphs. Each gets its own mark.
  const chosen = () => { const s = getSelection(); if (s.isCollapsed || !s.rangeCount) return []; const r = s.getRangeAt(0); return nodes.filter(n => r.intersectsNode(n)).map(n => { const p = n.firstChild, i = +n.dataset.n, size = blocks[i].text.length, at = (node, off, other) => { if (!p.contains(node)) return other; const q = document.createRange(); q.selectNodeContents(p); q.setEnd(node, off); return Math.min(size, q.toString().length) }
    let a = at(r.startContainer, r.startOffset, 0), z = at(r.endContainer, r.endOffset, size); const t = blocks[i].text; while (a < z && /\s/.test(t[a])) a++; while (z > a && /\s/.test(t[z - 1])) z--
    // Nobody means half a word.
    const letter = c => c && /[\p{L}\p{N}\p{M}]/u.test(c); if (a < z) { while (letter(t[a]) && letter(t[a - 1])) a--; while (letter(t[z - 1]) && letter(t[z])) z++ }
    return { kind: 'highlight', place: i, start: a, end: z, text: t.slice(a, z), color: 0, note: '' } }).filter(m => /[\p{L}\p{N}]/u.test(m.text)) }
  const keep = async color => { const list = chosen(); getSelection().removeAllRanges(); bar.className = 'pick'; await tryTo(async () => { for (const m of list) { m.color = color; m.id = (await ask('save-mark', { ...m, book: b.id })).id; marks.push(m); paint(m.place) } }) }
  bar.append(dots(keep), el('button', { type: 'button', class: 'link', onclick: () => { const m = chosen()[0]; bar.className = 'pick'; if (m) markDialog(b, m, r => { if (r) marks.push(m); paint(m.place) }) } }, 'Note'), el('button', { type: 'button', class: 'link', onclick: () => { const t = getSelection().toString(), area = el('textarea', { class: 'away' }); area.value = t; document.body.append(area); area.select(); document.execCommand('copy'); area.remove(); bar.className = 'pick'; say('Copied') } }, 'Copy')); bar.addEventListener('mousedown', e => e.preventDefault())
  const look = () => setTimeout(() => { if (!sheet.isConnected) return; const list = chosen(); if (!list.length) { bar.className = 'pick'; return } const r = getSelection().getRangeAt(0).getBoundingClientRect(); bar.className = 'pick on'; bar.style.left = Math.max(8, Math.min(innerWidth - bar.offsetWidth - 8, r.left + r.width / 2 - bar.offsetWidth / 2)) + 'px'; bar.style.top = Math.min(innerHeight - 70, r.top > 170 ? r.top - bar.offsetHeight - 10 : Math.max(110, r.bottom + 10)) + 'px' }, 10)
  sheet.addEventListener('mouseup', look); sheet.addEventListener('keyup', look)
  // ---------- the place ----------
  let place = b.place, timer; const scroll = el('div', { class: 'scroll', tabindex: '0' }, sheet), top = () => { const y = scroll.getBoundingClientRect().top + 30; let lo = 0, hi = nodes.length - 1; while (lo < hi) { const m = lo + hi >> 1; nodes[m].getBoundingClientRect().bottom > y ? hi = m : lo = m + 1 } return lo }
  const store = () => { clearTimeout(timer); timer = null; ask('move-book', { id: b.id, place }).catch(() => {}) }, tell = () => { const end = scroll.scrollTop + scroll.clientHeight >= scroll.scrollHeight - 5; done.textContent = `${end ? 100 : Math.floor(100 * place / blocks.length)}%`; [...list.children].forEach(c => c.dataset.n && c.toggleAttribute('aria-current', +c.dataset.n === chapter())) }
  const chapters = blocks.map((x, i) => ({ ...x, i })).filter(x => x.level === 1), chapter = () => (chapters.findLast(c => c.i <= place) || chapters[0])?.i
  const go = i => { nodes[i].scrollIntoView({ block: 'start' }); place = i; tell() }
  scroll.addEventListener('scroll', () => { bar.className = 'pick'; place = top(); tell(); if (!timer) timer = setTimeout(store, 2500) }, { passive: true })
  const list = el('div', { class: 'list' }), search = el('input', { type: 'search', placeholder: 'Find in this book', 'aria-label': 'Find in this book' })
  const side = () => { const q = search.value.trim().toLowerCase(), item = (i, a, c, cls) => el('button', { class: 'item' + (cls || ''), 'data-n': String(i), onclick: () => go(i) }, el('b', {}, a), c && el('span', {}, c)); let l
    if (q.length > 1) { const hits = blocks.map((x, i) => [x.text.toLowerCase().indexOf(q), i]).filter(([at]) => at >= 0).slice(0, 200); l = [el('p', { class: 'quiet' }, hits.length === 1 ? '1 place' : `${hits.length}${hits.length === 200 ? ' or more' : ''} places`), ...hits.map(([at, i]) => { const e = item(i, '', '… ' + blocks[i].text.slice(Math.max(0, at - 30), at + 90)); e.removeAttribute('data-n'); e.classList.add('wrap'); return e })] }
    else l = [...(marks.some(m => m.text || m.note) ? [el('button', { class: 'soft', onclick: () => list.replaceChildren(search, el('button', { class: 'link', onclick: side }, 'Back to the chapters'), ...marks.filter(m => m.text || m.note).sort((a, z) => a.place - z.place).map(m => { const e = item(m.place, m.note || (m.kind === 'bookmark' ? 'Bookmark' : ''), m.text, ' wrap edge mark' + (m.color || 0)); e.removeAttribute('data-n'); return e })) }, 'Your marks')] : []), ...chapters.map(c => item(c.i, c.text))]
    list.replaceChildren(search, ...l); if (q) search.focus(); tell() }
  search.addEventListener('input', side); const size = +(localGet('size') || 19); sheet.style.fontSize = size + 'px'; const resize = n => { const s = Math.max(14, Math.min(32, parseInt(sheet.style.fontSize) + n)), at = place; sheet.style.fontSize = s + 'px'; localSet('size', s); go(at) }
  const main = page('books', b.title, el('div', { class: 'desk' }, list, scroll, bar), el('span', { class: 'buttons' }, done, el('button', { class: 'soft', title: 'Smaller', onclick: () => resize(-1) }, 'A−'), el('button', { class: 'soft', title: 'Larger', onclick: () => resize(1) }, 'A+'), el('button', { class: 'soft', onclick: () => show('books') }, 'All books'))); main.classList.add('fixed', 'reading')
  side(); requestAnimationFrame(() => { if (b.place) go(b.place); scroll.focus({ preventScroll: true }) }); leaving = () => { if (timer) store(); staying = false }
  return main
}
const localGet = k => { try { return sessionStorage.getItem('look-' + k) } catch { return null } }, localSet = (k, v) => { try { sessionStorage.setItem('look-' + k, v) } catch {} }

/** The phone draws the pages, so the file itself never leaves it. */
async function readPdf(b) {
  let number = Math.min(b.place, b.pages - 1), tool = 'read', color = 0, pen = 1, zoom = 1, turn = 0; const marks = b.marks, paper = el('div', { class: 'leaf' }), scroll = el('div', { class: 'scroll centre', tabindex: '0' }, paper), at = el('input', { type: 'number', min: '1', max: String(b.pages), 'aria-label': 'Page', class: 'number' }), tools = el('div', { class: 'tools' })
  const wide = () => Math.min(1500, Math.max(300, Math.min(scroll.clientWidth - 48, (scroll.clientHeight - 40) / 1.3)) * zoom)
  const draw = async () => { const mine = ++turn; at.value = number + 1; paper.classList.add('wait')
    await tryTo(async () => { const p = await ask('page', { id: b.id, page: number, width: Math.round(wide() * Math.min(2, devicePixelRatio || 1)) }); if (mine !== turn) return
      const layer = svg('svg', { viewBox: `0 0 10000 ${Math.round(10000 * p.shape)}`, class: tool }), here = () => marks.filter(m => m.place === number)
      const fill = () => layer.replaceChildren(...here().filter(m => m.kind === 'highlight').flatMap(m => m.shape.split(' ').filter(Boolean).map(a => { const [l, t, r, z] = a.split(',').map(Number), e = svg('rect', { x: l, y: t * p.shape, width: r - l, height: (z - t) * p.shape, class: 'area mark' + (m.color || 0) }); e.addEventListener('click', () => { if (tool === 'read') markDialog(b, m, x => { if (!x) marks.splice(marks.indexOf(m), 1); fill() }) }); return e })), ...here().filter(m => m.kind === 'drawing').flatMap(m => strokes(m.shape, p.shape)))
      fill(); paper.style.width = wide() + 'px'; paper.style.height = wide() * p.shape + 'px'; paper.replaceChildren(el('img', { src: 'data:image/jpeg;base64,' + p.data, alt: `Page ${number + 1}`, draggable: false }), layer); paper.classList.remove('wait')
      const spot = e => { const r = layer.getBoundingClientRect(), c = v => Math.round(Math.max(0, Math.min(1, v)) * 10000); return [c((e.clientX - r.left) / r.width), c((e.clientY - r.top) / r.height)] }
      layer.addEventListener('pointerdown', e => { if (tool === 'read') return; e.preventDefault(); layer.setPointerCapture(e.pointerId); const way = [spot(e)]; let live = null
        const move = v => { const q = spot(v), last = way.at(-1); if (tool === 'pen' && Math.hypot(q[0] - last[0], q[1] - last[1]) < 12) return; tool === 'pen' ? way.push(q) : way[1] = q; live?.remove(); if (tool === 'pen') live = strokes(`${pen};45;${way.map(x => x.join()).join(' ')}`, p.shape)[0]; else live = svg('rect', { x: Math.min(way[0][0], q[0]), y: Math.min(way[0][1], q[1]) * p.shape, width: Math.abs(q[0] - way[0][0]), height: Math.abs(q[1] - way[0][1]) * p.shape, class: 'area mark' + color }); layer.append(live) }
        layer.addEventListener('pointermove', move); layer.addEventListener('pointerup', () => { layer.removeEventListener('pointermove', move)
          if (tool === 'pen') { let m = here().find(m => m.kind === 'drawing'); if (!m) { m = { kind: 'drawing', place: number, shape: '', color: 0, note: '', text: '', start: 0, end: 0 }; marks.push(m) } m.shape = [m.shape, `${pen};45;${way.map(x => x.join()).join(' ')}`].filter(Boolean).join('\n'); fill(); keep(m) }
          else if (way[1] && Math.abs(way[1][0] - way[0][0]) > 100) { const [a, z] = way, m = { kind: 'highlight', place: number, start: 0, end: 0, text: '', note: '', color, shape: [Math.min(a[0], z[0]), Math.min(a[1], z[1]), Math.max(a[0], z[0]), Math.max(a[1], z[1])].join() }; marks.push(m); fill(); keep(m) } else live?.remove() }, { once: true }) })
      ask('move-book', { id: b.id, place: number }).catch(() => {}) }) }
  /** One after the other, so that a second line knows the drawing it belongs to. */
  let saving = Promise.resolve(); const keep = m => saving = saving.then(() => tryTo(async () => { m.id = (await ask('save-mark', { ...m, book: b.id })).id }))
  const go = n => { n = Math.max(0, Math.min(b.pages - 1, n)); if (n === number) { at.value = n + 1; return } number = n; scroll.scrollTop = 0; draw() }
  const undo = async () => { const m = marks.find(m => m.kind === 'drawing' && m.place === number); if (!m) return; m.shape = m.shape.split('\n').slice(0, -1).join('\n'); if (!m.shape) marks.splice(marks.indexOf(m), 1); await keep(m); draw() }
  const choose = t => { tool = t; paper.querySelector('svg')?.setAttribute('class', t); toolbar() }, button = (t, name) => el('button', { type: 'button', class: 'chip', 'aria-pressed': String(tool === t), onclick: () => choose(t) }, name)
  const toolbar = () => tools.replaceChildren(el('button', { class: 'soft', onclick: () => go(number - 1) }, 'Back'), el('label', { class: 'inline' }, at, `of ${b.pages}`), el('button', { class: 'soft', onclick: () => go(number + 1) }, 'Next'), button('read', 'Read'), button('area', 'Marker'), button('pen', 'Pen'), ...(tool === 'area' ? [dots(i => { color = i; toolbar() }, color)] : tool === 'pen' ? [dots(i => { pen = i; toolbar() }, pen, ['Black', 'Red', 'Teal', 'Plum'], 'ink'), el('button', { class: 'link', onclick: undo }, 'Undo')] : []), el('button', { class: 'soft', title: 'Smaller', onclick: () => { zoom = Math.max(.6, zoom / 1.25); draw() } }, '−'), el('button', { class: 'soft', title: 'Larger', onclick: () => { zoom = Math.min(4, zoom * 1.25); draw() } }, '+'))
  at.addEventListener('change', () => go(+at.value - 1)); scroll.addEventListener('keydown', e => { if (e.key === 'ArrowRight' || e.key === 'PageDown') { e.preventDefault(); go(number + 1) } if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); go(number - 1) } })
  toolbar(); const main = page('books', b.title, el('div', { class: 'pdfdesk' }, tools, scroll), el('button', { class: 'soft', onclick: () => show('books') }, 'All books')); main.classList.add('fixed', 'reading'); requestAnimationFrame(() => { draw(); scroll.focus({ preventScroll: true }) }); leaving = () => { staying = false }
  return main
}

// ---------- cinema ----------

const filmCover = f => el('div', { class: `cover film ${tone(f.title)}` }, el('div', { class: 'name behind' }, f.title, f.year ? el('span', {}, String(f.year)) : null), art('poster', f.id))
const poster = f => el('button', { class: 'tile', onclick: () => show('films', f.id) }, filmCover(f), el('b', {}, f.title), el('span', { class: 'quiet' }, f.stars ? '★'.repeat(f.stars) : [f.year, f.series && 'series'].filter(Boolean).join(', ')))
const starRow = (value, change) => { let now = value || 0; const box = el('div', { class: 'stars' }, [1, 2, 3, 4, 5].map(n => el('button', { type: 'button', 'aria-label': n === 1 ? '1 star' : `${n} stars`, onclick: () => { now = now === n ? 0 : n; paint(); change?.(now) } }, '★'))), paint = () => [...box.children].forEach((b, i) => { b.className = i < now ? 'on' : ''; b.setAttribute('aria-pressed', String(i < now)) }); paint(); box.value = () => now || ''; return box }

async function films(id) {
  views.films.keep = id ? [id] : []; staying = !!id; if (id) return film(id)
  const d = await ask('cinema'), box = el('input', { type: 'search', placeholder: 'Title, director or actor', 'aria-label': 'Search films and series' }), rows = el('div', { class: 'body' }); let turn = 0, wait
  const shelf = (title, l, none) => l.length || none ? part(title, l.length ? el('div', { class: 'shelf' }, l.map(poster)) : el('p', { class: 'quiet' }, none)) : null
  const start = () => rows.replaceChildren(...[shelf('To watch', d.watch, 'Search for a film or series and put it on your list.'), shelf('Watched', d.seen), ...d.shelves.map(s => shelf(s.title, s.list)), d.tmdb ? el('p', { class: 'quiet' }, 'Posters and film facts from TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB.') : el('p', { class: 'quiet' }, 'For real posters and series, add your own free TMDB key on the phone, in the film settings.')].filter(Boolean))
  box.addEventListener('input', () => { clearTimeout(wait); const mine = ++turn, words = box.value.trim(); staying = !!words; if (words.length < 2) return start(); wait = setTimeout(() => tryTo(async () => { const l = await ask('find-films', { words }); if (mine === turn) rows.replaceChildren(shelf('Found', l, 'Nothing was found.')) }), 450) })
  start(); return page('films', 'Cinema', el('div', { class: 'body' }, box, rows))
}

async function film(id) {
  const f = await ask('film', { id }), save = more => ask('save-film', { id: f.id, list: f.list, favourite: f.favourite, stars: f.stars || '', review: f.review, ...more }), change = more => tryTo(async () => { await save(more); Object.assign(f, more) })
  const review = el('textarea', { rows: '4', placeholder: 'What did you think?', 'aria-label': 'What did you think?' }); review.value = f.review; const day = el('input', { type: 'date', value: state.day, max: state.day, 'aria-label': 'Day' }), first = f.review
  const flip = (key, on, off) => { const b = el('button', { class: 'chip', onclick: async () => { if (await change({ [key]: !f[key] })) paint() } }), paint = () => { b.textContent = f[key] ? on : off; b.setAttribute('aria-pressed', String(f[key])) }; paint(); return b }
  editor = { changed: () => review.value.trim() !== first && review.value.trim() !== f.review, open: true }
  const list = el('div', { class: 'card' }), seasons = el('div'); let season = f.last || f.seasons?.[0] || 1
  const load = async () => { await tryTo(async () => { const l = await ask('season', { id: f.id, season }); seasons.replaceChildren(f.seasons.length > 1 ? chips(f.seasons.map(s => [String(s), s ? 'Season ' + s : 'Specials']), String(season), Object.assign(() => {}, { to: s => { season = +s; load() } })) : ''); list.replaceChildren(...(l.length ? l.map(row) : [el('p', { class: 'pad quiet' }, 'No episodes yet. Add them on the phone, or use a TMDB key there.')])) }) }
  const row = e => el('button', { class: 'row', onclick: () => episode(e) }, el('b', { class: 'nr' }, String(e.number)), el('span', { class: 'grow' }, el('div', {}, e.title || 'Episode ' + e.number), el('div', { class: 'quiet' }, e.note || (e.watched ? 'Watched ' + shown(e.watched).toLowerCase() : e.day ? (e.day > state.day ? 'Comes ' : '') + shown(e.day) : ''))), e.stars ? el('b', { class: 'gold' }, e.stars + ' ★') : e.watched ? el('b', {}, '✓') : '')
  const episode = e => { const stars = starRow(e.stars), note = el('textarea', { rows: '3' }), seen = el('input', { type: 'date', value: e.watched || (e.mine || e.day && e.day > state.day ? '' : state.day), max: state.day }); note.value = e.note
    dialog('films', close => el('form', { onsubmit: async v => { v.preventDefault(); if (await tryTo(() => ask('save-episode', { id: f.id, season: e.season, number: e.number, title: e.title, stars: stars.value(), note: note.value, watched: seen.value }))) { close(); load() } } }, el('h1', {}, e.title || 'Episode ' + e.number), el('p', { class: 'quiet' }, `Season ${e.season}, episode ${e.number}`), stars, field('What did you think?', note), field('Watched', seen), e.about && el('p', { class: 'quiet' }, e.about), el('div', { class: 'buttons' }, el('button', { class: 'do' }, 'Save'), el('button', { type: 'button', class: 'link', onclick: close }, 'Cancel')))) }
  if (f.seasons) load(); leaving = () => { staying = false }
  return page('films', f.title, el('div', { class: 'body filmbody' }, el('div', {}, filmCover(f)), el('div', { class: 'body' }, el('section', {}, el('p', {}, [f.year, f.minutes && f.minutes + ' min', f.genres].filter(Boolean).join(', ')), f.directors && el('p', { class: 'quiet' }, (f.series ? 'Created by ' : 'Directed by ') + f.directors)),
    el('div', { class: 'chips' }, flip('list', 'On my list', 'To watch'), flip('favourite', 'Favourite ♥', 'Favourite')), starRow(f.stars, n => change({ stars: n || '' })),
    part('Your words', el('form', { class: 'body', onsubmit: async e => { e.preventDefault(); if (await change({ review: review.value.trim() })) say('Saved on your phone.') } }, review, el('div', { class: 'buttons' }, el('button', { class: 'do' }, 'Save')))),
    part('Watched', f.viewings.length ? el('p', {}, f.viewings.map(shown).join('; ')) : null, el('div', { class: 'quick' }, day, el('button', { class: 'soft', onclick: async () => { if (await tryTo(() => ask('watched-film', { id: f.id, day: day.value }))) { say('Saved on your phone.'); if (mayLeave()) show('films', f.id) } } }, 'Watched on this day'))),
    f.seasons && part('Episodes', f.seen > 0 && el('p', { class: 'quiet' }, f.total ? `${f.seen} of ${f.total} watched` : `${f.seen} watched`), seasons, list), f.about && part('About', el('p', {}, f.about), el('p', { class: 'quiet' }, 'From TMDB')), f.actors && part('With', el('p', {}, f.actors)))), el('button', { class: 'soft', onclick: () => show('films') }, 'All films'))
}
