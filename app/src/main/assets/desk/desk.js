'use strict'
// The page a computer shows. It keeps nothing: every view is asked from the phone, and every change is saved there.
const bytes = t => new TextEncoder().encode(t), text = b => new TextDecoder().decode(b)
const to64 = b => { let s = ''; for (let i = 0; i < b.length; i += 32768) s += String.fromCharCode.apply(null, b.subarray(i, i + 32768)); return btoa(s) }
const from64 = t => Uint8Array.from(atob(t), c => c.charCodeAt(0))
const seal = (m, key) => { const nonce = nacl.randomBytes(24), box = nacl.secretbox(m, nonce, key), all = new Uint8Array(24 + box.length); all.set(nonce); all.set(box, 24); return to64(all) }
const unseal = (t, key) => { const b = from64(t); return nacl.secretbox.open(b.subarray(24), b.subarray(0, 24), key) }

/** Makes an element. Words from the phone are only ever put in as text. */
function el(name, set = {}, ...inside) {
  const e = document.createElement(name)
  for (const [k, v] of Object.entries(set)) { if (v == null || v === false) continue; if (k.startsWith('on')) e.addEventListener(k.slice(2), v); else if (k === 'class') e.className = v; else if (k in e && typeof v !== 'string') e[k] = v; else e.setAttribute(k, v) }
  e.append(...inside.flat().filter(x => x != null && x !== false)); return e
}
const app = document.getElementById('app'), sayBox = document.getElementById('say')
let quietTimer; function say(t) { sayBox.textContent = t; sayBox.className = 'on'; clearTimeout(quietTimer); quietTimer = setTimeout(() => sayBox.className = '', 6000) }
const face = (dots, filled = dots) => { const at = { 1: [4], 2: [2, 6], 3: [2, 4, 6], 4: [0, 2, 6, 8], 5: [0, 2, 4, 6, 8], 6: [0, 2, 3, 5, 6, 8], 7: [0, 2, 3, 4, 5, 6, 8], 8: [0, 1, 2, 3, 5, 6, 7, 8], 9: [0, 1, 2, 3, 4, 5, 6, 7, 8] }[dots] || []; let n = 0
  return el('span', { class: 'face', 'aria-hidden': 'true' }, [...Array(9).keys()].map(i => el('i', { class: at.includes(i) ? (n++ < filled ? 'on' : 'off') : '' }))) }
const dayOf = t => new Date(t + 'T12:00:00'), iso = d => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
const shift = (t, n) => { const d = dayOf(t); d.setDate(d.getDate() + n); return iso(d) }
const shown = t => t === state.day ? 'Today' : t === shift(state.day, 1) ? 'Tomorrow' : t === shift(state.day, -1) ? 'Yesterday' : dayOf(t).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short', ...(t.slice(0, 4) !== state.day.slice(0, 4) && { year: 'numeric' }) })
const clock = t => t && new Date('2000-01-01T' + t).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })

// ---------- the connection ----------

let link = null, state = null, line = Promise.resolve()
class Lost extends Error {} class Problem extends Error {}
const remember = () => { try { sessionStorage.setItem('link', JSON.stringify({ id: link.id, up: to64(link.up), down: to64(link.down), n: link.n })) } catch {} }
function forget() { link = null; try { sessionStorage.removeItem('link') } catch {} }

async function post(path, body) {
  const stop = new AbortController(), timer = setTimeout(() => stop.abort(), 60000)
  try { const r = await fetch(path, { method: 'POST', body: JSON.stringify(body), signal: stop.signal }); if (r.status === 403) throw new Lost(); if (!r.ok) throw new Error(); return await r.json() } finally { clearTimeout(timer) }
}
async function connect(code) {
  const phone = from64((await (await fetch('/hello')).json()).phone), mine = nacl.box.keyPair(), parts = [bytes('lifemino-link-1'), nacl.scalarMult(mine.secretKey, phone), mine.publicKey, phone, bytes(code)]
  const all = new Uint8Array(parts.reduce((n, p) => n + p.length, 0)); let at = 0; for (const p of parts) { all.set(p, at); at += p.length }
  const hash = nacl.hash(all), up = hash.slice(0, 32), down = hash.slice(32), r = await post('/join', { computer: to64(mine.publicKey), data: seal(bytes('join'), up) })
  const ok = unseal(r.data, down); if (!ok || text(ok) !== 'joined') throw new Lost()
  link = { id: r.id, up, down, n: 0 }; remember()
}
/** One question after the other, so that their numbers always rise. */
function ask(what, data = {}) {
  const turn = line.then(async () => {
    if (!link) throw new Lost()
    const n = ++link.n; remember()
    const r = await post('/call', { id: link.id, data: seal(bytes(JSON.stringify({ n, do: what, with: data })), link.up) })
    const open = unseal(r.data, link.down); if (!open) throw new Lost()
    const answer = JSON.parse(text(open)); if (answer.n !== n) throw new Lost()
    if ('problem' in answer) throw new Problem(answer.problem); return answer.ok
  })
  line = turn.catch(() => {}); return turn
}
function failed(e) {
  if (e instanceof Lost) { if (unsaved()) return say('The connection has ended. Copy what you wrote, then load this page again.'); forget(); door('The connection has ended.') }
  else if (e instanceof Problem) say(e.message)
  else say('The phone does not answer. Is “Use with a computer” still open there?')
}
const tryTo = async work => { try { await work(); return true } catch (e) { failed(e); return false } }
addEventListener('pagehide', () => { if (link) { const n = ++link.n; remember(); navigator.sendBeacon('/call', JSON.stringify({ id: link.id, data: seal(bytes(JSON.stringify({ n, do: 'bye', with: {} })), link.up) })) } })

// ---------- the door ----------

function door(message) {
  document.body.className = matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : ''
  const code = el('input', { class: 'code', inputmode: 'numeric', autocomplete: 'off', maxlength: '7', placeholder: '000 000', autofocus: true }), note = el('p', { class: 'bad', role: 'alert' }, message || ''), go = el('button', { class: 'do' }, 'Connect')
  const form = el('form', { onsubmit: async e => { e.preventDefault(); const digits = code.value.replace(/\D/g, ''); if (digits.length !== 6) { note.textContent = 'The code has six numbers.'; return }
    go.disabled = true; note.textContent = ''
    try { await connect(digits); await begin() } catch (x) { note.textContent = x instanceof Lost ? 'This is not the code the phone shows now.' : 'The phone does not answer. Is “Use with a computer” open there?'; code.select() } go.disabled = false } },
    el('label', {}, 'The code on your phone', code), go, note)
  code.addEventListener('input', () => { const d = code.value.replace(/\D/g, '').slice(0, 6); code.value = d.length > 3 ? d.slice(0, 3) + ' ' + d.slice(3) : d })
  app.replaceChildren(el('div', { class: 'door' }, el('div', { class: 'left' }, el('h1', {}, 'Lifemino'), el('p', {}, 'Your phone, with a big keyboard. Everything you see and write here stays on the phone.')), el('div', { class: 'right' }, form, el('p', { class: 'quiet' }, 'On the phone: More, then Use with a computer.'))))
  code.focus()
}

// ---------- the frame ----------

const views = { today: { title: 'Today', dots: 1, draw: today }, plan: { title: 'Tasks', dots: 2, draw: tasks }, diary: { title: 'Diary', dots: 3, draw: diary }, money: { title: 'Money', dots: 4, draw: money }, notes: { title: 'Notes', dots: 5, draw: notes }, books: { title: 'Books', dots: 8, draw: books }, films: { title: 'Cinema', dots: 6, draw: films }, prayer: { title: 'Prayer', dots: 7, draw: prayer } }
let view = 'today', editor = null, drawn = 0, leaving = null
const unsaved = () => !!(editor && editor.changed()), mayLeave = () => !unsaved() || confirm('What you wrote is not saved yet. Leave it?')
const available = id => !(id in { money: 1, notes: 1, prayer: 1, books: 1, films: 1 }) || state[id]
addEventListener('beforeunload', e => { if (unsaved()) e.preventDefault() })

async function begin() { state = await ask('state'); view = available(location.hash.slice(1)) && location.hash.slice(1) in views ? location.hash.slice(1) : 'today'; await show(view) }
async function show(id, ...more) {
  if (!mayLeave()) return
  leaving?.(); leaving = null; editor = null; view = id; history.replaceState(null, '', '#' + id); const mine = ++drawn
  document.body.className = state.theme === 'dark' || state.theme === 'system' && matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : ''
  await tryTo(async () => { const content = await views[id].draw(...more); if (mine !== drawn) return
    const spot = document.querySelector('main')?.scrollTop, same = document.querySelector('main')?.dataset.view === id
    app.replaceChildren(el('div', { class: 'shell' }, el('nav', { 'aria-label': 'Sections' }, el('div', { class: 'name' }, 'Lifemino'), Object.entries(views).filter(([k]) => available(k)).map(([k, v]) => el('button', { class: k, title: v.title, 'aria-current': k === id ? 'page' : null, onclick: () => show(k) }, face(v.dots), el('span', {}, v.title))),
      el('div', { class: 'end' }, 'Saved only on your phone.', el('button', { onclick: async () => { if (!mayLeave()) return; editor = null; await ask('leave').catch(() => {}); forget(); door('Disconnected. The phone shows a new code.') } }, 'Disconnect'))), content))
    const main = document.querySelector('main'); main.dataset.view = id; if (same) main.scrollTop = spot; document.title = views[id].title + ' – Lifemino' })
}
const again = () => show(view, ...(views[view].keep || []))
/** Looks every few seconds whether something changed on the phone. Nothing is redrawn while somebody types. */
setInterval(async () => { if (!link || !state) return
  try { const now = await ask('state'), moved = now.changes !== state.changes || now.day !== state.day || ['diary', 'money', 'notes', 'prayer', 'books', 'films', 'theme'].some(k => now[k] !== state[k]); if (!moved) return
    const typing = /INPUT|TEXTAREA|SELECT/.test(document.activeElement?.tagName) && document.activeElement.value; if (unsaved() || typing || document.querySelector('dialog')) return
    state = now; if (!available(view)) view = 'today'; if (editor && editor.open || busyHere()) return; again() } catch (e) { if (e instanceof Lost && !unsaved()) failed(e) } }, 4000)
const page = (id, title, body, extra) => el('main', { class: id }, el('header', {}, el('h1', {}, title), extra, views[id].dots > 1 && face(views[id].dots)), body)
const part = (title, ...inside) => el('section', {}, el('h2', {}, title), ...inside)
const tick = (on, label, change) => el('button', { type: 'button', class: 'tick', role: 'checkbox', 'aria-checked': String(!!on), 'aria-label': label, onclick: async e => { const b = e.currentTarget, next = b.getAttribute('aria-checked') !== 'true'; b.setAttribute('aria-checked', String(next)); if (await tryTo(() => change(next))) again(); else b.setAttribute('aria-checked', String(!next)) } })
const field = (label, input) => el('label', {}, label, input)
const pick = (options, value, set = {}) => { const s = el('select', set, options.map(([v, t]) => el('option', { value: v }, t))); s.value = value ?? ''; return s }
const chips = (options, value, change) => { let now = value; const box = el('div', { class: 'chips' }, options.map(([v, t]) => el('button', { type: 'button', class: 'chip', 'aria-pressed': String(v === now), onclick: e => { now = v === now && change.none ? '' : v; [...box.children].forEach((c, i) => c.setAttribute('aria-pressed', String(options[i][0] === now))); change.to?.(now) } }, t))); box.value = () => now; return box }
const words = (id, list) => el('datalist', { id }, list.map(c => el('option', { value: c })))
function dialog(cls, build) { const d = el('dialog', { class: cls, onclose: () => d.remove() }); d.append(build(() => d.close())); app.append(d); d.showModal(); return d }
/** If the same thing was changed on the phone, the person decides. */
async function save(what, data) { try { return await ask(what, data) } catch (e) { if (e instanceof Problem && e.message.startsWith('This was changed on the phone') && confirm('This was changed on the phone meanwhile. Replace it with what you wrote here?')) return ask(what, { ...data, anyway: true }); throw e } }
const remove = (what, id, question, after = again) => async () => { if (confirm(question) && await tryTo(() => ask(what, { id }))) { editor = null; document.querySelector('dialog')?.close(); after() } }

// ---------- today and tasks ----------

const taskRow = t => el('div', { class: 'row' }, tick(t.done, 'Done: ' + t.title, on => ask('tick-task', { id: t.id, done: on })), el('button', { class: 'grow', onclick: () => editTask(t) }, el('div', { class: t.done ? 'gone' : '' }, t.title),
  (t.day || t.category || t.repeats || t.notes) && el('div', { class: 'quiet' }, t.day && el('span', { class: !t.done && t.day < state.day ? 'late' : '' }, shown(t.day)), [t.repeats, t.category, t.notes && t.notes.split('\n')[0].slice(0, 90)].filter(Boolean).map((x, i) => (i || t.day ? ', ' : '') + x))))
const quickTask = day => { const box = el('input', { placeholder: 'What needs to be done?', 'aria-label': 'New task', maxlength: '200', id: 'quick' }); return el('form', { class: 'quick', onsubmit: async e => { e.preventDefault(); if (box.value.trim() && await tryTo(() => ask('save-task', { title: box.value, day }))) { box.value = ''; await again(); document.getElementById('quick')?.focus() } } }, box, el('button', { class: 'do' }, 'Add')) }
const prayerRow = p => el('div', { class: 'row' }, tick(p.done, 'Done: ' + p.title, on => ask('tick-prayer', { id: p.id, done: on })), el('div', { class: 'grow' }, el('div', {}, p.title), (p.time || p.place) && el('div', { class: 'quiet' }, [clock(p.time), p.place].filter(Boolean).join(', '))))

async function today() {
  const d = await ask('today'), date = dayOf(state.day), all = d.tasks.length + d.finished, hello = state.hour < 5 ? 'Good night' : state.hour < 12 ? 'Good morning' : state.hour < 18 ? 'Good afternoon' : 'Good evening'
  return page('today', hello + (state.name ? ', ' + state.name : ''), el('div', { class: 'body two' },
    el('div', { class: 'body' }, d.prayer?.length ? el('div', { class: 'prayer' }, part('Prayer', el('div', { class: 'card' }, d.prayer.map(prayerRow)))) : null,
      el('div', { class: 'plan' }, part('Tasks', quickTask(state.day), d.tasks.length ? el('div', { class: 'card' }, d.tasks.map(taskRow)) : el('p', { class: 'quiet' }, 'Your list for today is clear.')))),
    el('div', { class: 'body' }, d.plan.length ? el('div', { class: 'plan' }, part('Plan', el('div', { class: 'card' }, d.plan.map(a => el('div', { class: 'row' }, tick(a.done, 'Done: ' + a.title, on => ask('tick-plan', { id: a.id, done: on })), el('div', { class: 'grow' }, el('div', {}, a.title), el('div', { class: 'quiet' }, clock(a.from) + ' to ' + clock(a.to)))))))) : null,
      el('div', { class: 'diary' }, part('Diary', el('div', { class: 'card pad' }, el('h2', {}, d.written ? 'You kept something today' : d.question), el('p', { class: 'quiet' }, d.written ? 'Add another moment if you like.' : 'One line is enough.'), el('div', { class: 'buttons' }, el('button', { class: 'do', onclick: () => show('diary', 'new', d.written ? '' : d.question) }, 'Write'))))),
      el('div', { class: 'quote' }, el('p', { dir: 'auto' }, '“' + d.quote.text + '”'), el('p', {}, d.quote.author)))),
    el('div', { class: 'domino' }, el('div', {}, el('b', {}, date.getDate()), date.toLocaleDateString('en-GB', { weekday: 'long', month: 'long' }).replace(/^(\S+) (\S+)$/, '$2, $1').replace(/^([^,]+), (.+)$/, (m, a, b) => /day$/.test(a) ? m : `${b}, ${a}`)), el('hr'), el('div', { class: 'half' }, all > 0 && all < 10 ? face(all, d.finished) : null, all === 0 ? 'No task is due today' : d.tasks.length ? `${d.finished} of ${all} done` : 'All tasks are done')))
}

let categories = []
async function tasks(filter = 'open') {
  views.plan.keep = [filter]; const d = await ask('tasks'); categories = d.categories
  const list = d.tasks.filter(t => filter === 'done' ? t.done : !t.done), group = t => filter === 'done' ? 'Finished in the last month' : !t.day ? 'No date' : t.day < state.day ? 'Earlier' : t.day === state.day ? 'Today' : t.day <= shift(state.day, 7) ? 'Next seven days' : 'Later'
  const groups = new Map(); list.forEach(t => groups.set(group(t), [...groups.get(group(t)) || [], t]))
  const change = () => {}; change.to = v => show('plan', v)
  return page('plan', 'Tasks', el('div', { class: 'body' }, el('section', {}, quickTask(''), chips([['open', 'To do'], ['done', 'Done']], filter, change)), [...groups].map(([name, items]) => part(name, el('div', { class: 'card' }, items.map(taskRow)))), !list.length && el('p', { class: 'quiet' }, filter === 'done' ? 'Nothing was finished in the last month.' : 'Nothing to do. Add a task above.')))
}
async function editTask(t) {
  if (!categories.length) await tryTo(async () => categories = (await ask('tasks')).categories)
  const title = el('input', { value: t.title, maxlength: '200' }), day = el('input', { type: 'date', value: t.day || '' }), category = el('input', { value: t.category, list: 'cats' }), priority = pick([['0', 'Low'], ['1', 'Normal'], ['2', 'High']], String(t.priority)), more = el('textarea', { rows: '5' }); more.value = t.notes
  dialog('plan', close => el('form', { onsubmit: async e => { e.preventDefault(); if (await tryTo(() => save('save-task', { id: t.id, seen: t.seen, title: title.value, day: day.value, category: category.value, priority: priority.value, notes: more.value }))) { close(); again() } } },
    el('h1', {}, 'Task'), field('What needs to be done?', title), el('div', { class: 'fields' }, field('Due', day), field('Priority', priority), field('Category', category)), words('cats', categories), field('Notes', more), (t.repeats || t.reminder) && el('p', { class: 'quiet' }, [t.repeats, t.reminder && 'Reminder: ' + shown(t.reminder.slice(0, 10)) + ', ' + clock(t.reminder.slice(11))].filter(Boolean).join('. ') + '. You can change this on the phone.'),
    el('div', { class: 'buttons' }, el('button', { class: 'do' }, 'Save'), el('button', { type: 'button', class: 'link', onclick: close }, 'Cancel'), el('button', { type: 'button', class: 'link', onclick: remove('delete-task', t.id, 'Delete this task?') }, 'Delete'))))
}

// ---------- a list on the left, one sheet of paper on the right ----------

function paperPage(id, title, { list, label, sub, find, add, sheet, open, below }) {
  let current = null; const side = el('div', { class: 'list' }), paper = el('div', { class: 'paper' }), search = el('input', { type: 'search', placeholder: 'Search', 'aria-label': 'Search' }), items = el('div', { class: 'list' })
  const fill = () => { const q = search.value.trim().toLowerCase(); const some = list.filter(x => !q || find(x).toLowerCase().includes(q)); items.replaceChildren(...some.map(x => el('button', { class: 'item', 'aria-current': x === current ? 'true' : null, onclick: () => turn(x) }, el('b', {}, label(x)), el('span', {}, sub(x)))), ...(some.length ? [] : [el('p', { class: 'quiet' }, q ? 'Nothing was found.' : 'Nothing here yet.')])) }
  const turn = (x, given) => { if (!mayLeave()) return; current = x; const s = sheet(x, given); editor = { changed: s.changed, open: true }; paper.replaceChildren(s.form); paper.scrollTop = 0; fill(); s.focus?.focus() }
  search.addEventListener('input', fill); items.style.padding = '0'; items.style.overflow = 'visible'; side.append(search, items, ...(below || []))
  const main = page(id, title, el('div', { class: 'desk' }, side, paper), el('button', { class: 'soft', onclick: () => turn(null) }, add)); main.classList.add('fixed')
  // The sheet opens after the page has been drawn, or the frame would take it for something unsaved.
  queueMicrotask(() => { const first = open?.id === 'new' ? null : list.find(x => x.id === open?.id) || list[0] || null; turn(first, open?.given) })
  return main
}
/** Ctrl+S saves, like everywhere else. */
addEventListener('keydown', e => { if ((e.ctrlKey || e.metaKey) && e.key === 's') { e.preventDefault(); document.querySelector('.paper form, dialog form')?.requestSubmit() } })
const watch = inputs => { const first = inputs.map(i => i.value); return () => inputs.some((i, n) => i.value !== first[n]) }

const pictures = new Map(), picture = async (id, large) => { const key = id + (large ? '+' : ''); if (!pictures.has(key)) { if (pictures.size > 150) pictures.clear(); pictures.set(key, 'data:image/jpeg;base64,' + await ask('picture', { id, large: !!large })) } return pictures.get(key) }
async function smaller(file) { let image; try { image = await createImageBitmap(file) } catch { throw new Problem('This picture cannot be opened here. JPEG, PNG and WebP work.') } const part = Math.min(1, 2560 / Math.max(image.width, image.height)), c = el('canvas'); c.width = Math.round(image.width * part); c.height = Math.round(image.height * part); const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); g.drawImage(image, 0, 0, c.width, c.height); const blob = await new Promise(r => c.toBlob(r, 'image/jpeg', .88)); return new Uint8Array(await blob.arrayBuffer()) }
const moods = [['great', 'Great'], ['good', 'Good'], ['okay', 'Okay'], ['low', 'Low'], ['hard', 'Hard']]

async function diary(openId, question) {
  if (!state.diary) return page('diary', 'Diary', el('div', { class: 'body' }, el('section', {}, el('h2', {}, 'Your diary is locked'), el('p', { class: 'quiet' }, 'On the phone, tap “Your diary is locked” and use your fingerprint, face or PIN. It then opens here by itself.'))))
  const { list } = await ask('diary')
  return paperPage('diary', 'Diary', { list, add: 'New entry', open: openId ? { id: openId, given: question } : null, label: e => shown(e.day), sub: e => e.text.split('\n')[0] || (e.media.length ? 'Pictures or recordings' : 'A mood'), find: e => [e.text, e.place, e.day, shown(e.day)].join(' '),
    sheet(e, given) {
      const box = el('textarea', { class: 'words', placeholder: 'One line is enough', 'aria-label': 'Entry' }), day = el('input', { type: 'date', value: e?.day || state.day, max: state.day }); box.value = e?.text || ''
      const change = () => {}; change.none = true; const mood = chips(moods, e?.mood || '', change), wait = [], gone = [], strip = el('div', { class: 'pictures' }), asked = e ? e.question : given
      const show1 = (src, off) => { const i = el('img', { alt: 'Picture', src }); return el('div', {}, i, el('button', { type: 'button', class: 'x', 'aria-label': 'Remove this picture', onclick: v => { off(); v.currentTarget.parentElement.remove() } }, '×')) }
      const photos = e ? e.media.filter(m => m.type === 'photo') : [], others = e ? e.media.length - photos.length : 0
      photos.forEach(m => { const hold = el('div', {}, el('div', { class: 'wait' })); strip.append(hold); picture(m.id).then(src => { const n = show1(src, () => gone.push(m.id)); n.firstChild.onclick = () => tryTo(async () => { const big = await picture(m.id, true); dialog('photo', close => el('img', { src: big, alt: 'Picture', onclick: close })) }); hold.replaceWith(n) }).catch(() => hold.remove()) })
      const put = files => tryTo(async () => { for (const f of [...files]) { if (!f.type.startsWith('image/')) throw new Problem('Only pictures can be added here.'); say('Sending the picture…'); const small = await smaller(f), id = await ask('add-picture', { data: to64(small) }); wait.push(id); strip.append(show1('data:image/jpeg;base64,' + to64(small), () => wait.splice(wait.indexOf(id), 1))); say('The picture is here. Save the entry to keep it.') } })
      const file = el('input', { type: 'file', accept: 'image/*', multiple: true, hidden: true, onchange: () => { put(file.files); file.value = '' } }), touched = watch([box, day]), changed = () => touched() || mood.value() !== (e?.mood || '') || wait.length > 0 || gone.length > 0
      const form = el('form', { onsubmit: async v => { v.preventDefault(); let id; if (await tryTo(async () => id = (await save('save-diary', { id: e?.id, seen: e?.seen, text: box.value, day: day.value, mood: mood.value(), question: asked, add: wait, remove: gone })).id)) { editor = null; say('Saved on your phone.'); show('diary', id) } } },
        asked && el('h2', {}, asked), box, mood, strip, others > 0 && el('p', { class: 'quiet' }, others === 1 ? 'A video or voice note in this entry can be opened on the phone.' : `${others} videos or voice notes in this entry can be opened on the phone.`), e?.place && el('p', { class: 'quiet' }, 'Place: ' + e.place),
        el('div', { class: 'fields' }, field('Day', day)), file, el('div', { class: 'buttons' }, el('button', { class: 'do' }, 'Keep it'), el('button', { type: 'button', class: 'soft', onclick: () => file.click() }, 'Add pictures'), e && el('button', { type: 'button', class: 'link', onclick: remove('delete-diary', e.id, 'Delete this entry?', () => show('diary')) }, 'Delete')))
      form.addEventListener('dragover', v => { v.preventDefault(); form.classList.add('drop') }); form.addEventListener('dragleave', () => form.classList.remove('drop')); form.addEventListener('drop', v => { v.preventDefault(); form.classList.remove('drop'); put(v.dataTransfer.files) })
      box.addEventListener('paste', v => { if (v.clipboardData.files.length) { v.preventDefault(); put(v.clipboardData.files) } })
      return { form, changed, focus: e ? null : box }
    } })
}

async function notes(openId) {
  const d = await ask('notes'), subject = id => d.subjects.find(s => s.id === id)?.title
  return paperPage('notes', 'Notes', { list: d.list, add: 'New note', open: openId ? { id: openId } : null, label: n => n.title, sub: n => subject(n.subject) || n.text.split('\n')[0] || 'Empty', find: n => [n.title, n.text, n.tags, subject(n.subject)].join(' '),
    sheet(n) {
      const title = el('input', { class: 'title-field', placeholder: 'Title', 'aria-label': 'Title', maxlength: '200', value: n?.title || '' }), box = el('textarea', { class: 'words', 'aria-label': 'Note' }), about = pick([['', 'No subject'], ...d.subjects.map(s => [s.id, s.title])], n?.subject || ''), tags = el('input', { value: n?.tags || '', placeholder: 'For example: exam, ideas' }); box.value = n?.text || ''
      return { changed: watch([title, box, about, tags]), focus: n ? null : title, form: el('form', { onsubmit: async v => { v.preventDefault(); let id; if (await tryTo(async () => id = (await save('save-note', { id: n?.id, seen: n?.seen, title: title.value, text: box.value, subject: about.value, tags: tags.value })).id)) { editor = null; say('Saved on your phone.'); show('notes', id) } } },
        title, box, el('div', { class: 'fields' }, field('Subject', about), field('Tags', tags)), el('div', { class: 'buttons' }, el('button', { class: 'do' }, 'Save'), n && el('button', { type: 'button', class: 'link', onclick: remove('delete-note', n.id, 'Delete this note?', () => show('notes')) }, 'Delete'))) }
    } })
}

async function prayer(openId) {
  const d = await ask('prayer'), kind = pick([['gratitude', 'Gratitude'], ['intention', 'Intention'], ['reflection', 'Thought']], 'reflection', { 'aria-label': 'Kind' }), thought = el('textarea', { rows: '4', placeholder: d.question, 'aria-label': 'Write a thought' })
  const below = [part('Today', d.times.length ? el('div', { class: 'card' }, d.times.map(prayerRow)) : el('p', { class: 'quiet' }, 'Set your prayer times on the phone.')),
    part('Write a thought', el('form', { class: 'body', onsubmit: async e => { e.preventDefault(); if (await tryTo(() => ask('save-thought', { kind: kind.value, text: thought.value }))) { thought.value = ''; say('Saved on your phone.'); if (!unsaved()) again() } } }, thought, kind, el('button', { class: 'soft' }, 'Keep it'))),
    ...d.thoughts.slice(0, 30).map(t => el('div', { class: 'item' }, el('b', {}, ({ gratitude: 'Gratitude', intention: 'Intention', reflection: 'Thought' })[t.kind] + ', ' + shown(t.day).toLowerCase()), el('div', {}, t.text)))]
  return paperPage('prayer', 'Prayer', { list: d.prayers, add: 'Write a prayer', open: openId ? { id: openId } : null, label: p => p.title, sub: p => p.text.split('\n')[0], find: p => p.title + ' ' + p.text, below,
    sheet(p) {
      const title = el('input', { class: 'title-field', placeholder: 'Name of the prayer', 'aria-label': 'Name of the prayer', maxlength: '200', value: p?.title || '' }), box = el('textarea', { class: 'words', placeholder: 'Your own words', 'aria-label': 'Words', dir: 'auto' }); box.value = p?.text || ''
      return { changed: watch([title, box]), form: el('form', { onsubmit: async v => { v.preventDefault(); let id; if (await tryTo(async () => id = (await save('save-prayer', { id: p?.id, seen: p?.seen, title: title.value, text: box.value })).id)) { editor = null; say('Saved on your phone.'); show('prayer', id) } } },
        title, box, el('div', { class: 'buttons' }, el('button', { class: 'do' }, 'Save'), p && el('button', { type: 'button', class: 'link', onclick: remove('delete-reflection', p.id, 'Delete this prayer?', () => show('prayer')) }, 'Delete'))) }
    } })
}

// ---------- money ----------

async function money(month, currency) {
  views.money.keep = [month, currency]; const d = await ask('money', { month, currency }), first = dayOf(d.month), step = n => { const x = new Date(first); x.setMonth(x.getMonth() + n); show('money', iso(x), d.currency) }
  const sheet = (t, close) => { const kinds = [['expense', 'Expense'], ['income', 'Income'], ...(t?.kind === 'opening' ? [['opening', 'Starting balance']] : [])], change = () => {}, kind = chips(kinds, t?.kind || 'expense', change), amount = el('input', { inputmode: 'decimal', value: t?.amount || '', autocomplete: 'off' }), category = el('input', { value: t?.category || '', list: 'kinds' }), day = el('input', { type: 'date', value: t?.day || state.day }), more = el('input', { value: t?.notes || '' }), unit = t?.currency || d.currency
    return el('form', { class: 'body', onsubmit: async e => { e.preventDefault(); if (await tryTo(() => save('save-money', { id: t?.id, seen: t?.seen, kind: kind.value(), amount: amount.value, currency: unit, category: category.value, day: day.value, notes: more.value }))) { say('Saved on your phone.'); close?.(); amount.value = ''; again() } } },
      kind, el('div', { class: 'fields' }, field('Amount in ' + unit, amount), field('Day', day)), field('Category', category), field('Notes', more), words('kinds', [...new Set([...d.categories, 'Food', 'Transport', 'Rent', 'Home', 'Health', 'Family', 'Education', 'Salary', 'Business'])]),
      el('div', { class: 'buttons' }, el('button', { class: 'do' }, t ? 'Save' : 'Record'), close && el('button', { type: 'button', class: 'link', onclick: close }, 'Cancel'), t && el('button', { type: 'button', class: 'link', onclick: remove('delete-money', t.id, 'Delete this transaction?') }, 'Delete'))) }
  const pickUnit = d.currencies.length > 1 && pick(d.currencies.map(c => [c, c]), d.currency, { 'aria-label': 'Currency', onchange: e => show('money', d.month, e.target.value) }); if (pickUnit) pickUnit.style.width = 'auto'
  return page('money', 'Money', el('div', { class: 'body two' }, el('div', { class: 'body' },
      el('section', {}, el('div', { class: 'buttons' }, el('h2', {}, first.toLocaleDateString('en-GB', { month: 'long', year: 'numeric' })), el('button', { class: 'link', onclick: () => step(-1) }, 'Month before'), d.month.slice(0, 7) < state.day.slice(0, 7) && el('button', { class: 'link', onclick: () => step(1) }, 'Month after')),
        el('div', { class: 'card pad' }, el('div', { class: 'figures' }, [['In', d.in], ['Out', d.out], ['Left', d.left]].map(([a, b]) => el('div', {}, el('span', { class: 'quiet' }, a), el('b', {}, b)))), d.by.map(c => { const bar = el('i'); bar.style.width = Math.max(2, c.part * 100) + '%'; const row = el('div', {}, el('div', { class: 'buttons' }, el('span', { class: 'grow' }, c.name), el('b', {}, c.amount)), el('div', { class: 'bar' }, bar)); row.style.marginTop = '14px'; row.firstChild.style.justifyContent = 'space-between'; return row }))),
      part('Transactions', d.list.length ? el('div', { class: 'card' }, d.list.map(t => el('div', { class: 'row' }, el('button', { class: 'grow', onclick: () => dialog('money', close => el('div', {}, el('h1', {}, 'Transaction'), sheet(t, close))) }, el('div', {}, t.category || ({ income: 'Income', expense: 'Expense', opening: 'Starting balance' })[t.kind]), el('div', { class: 'quiet' }, [shown(t.day), t.notes].filter(Boolean).join(', '))), el('b', {}, t.shown)))) : el('p', { class: 'quiet' }, 'Nothing was recorded in this month.'))),
    part('Record', el('div', { class: 'card pad' }, sheet()))), el('div', {}, el('div', {}, 'Balance'), el('div', { class: 'big' }, d.balance), pickUnit))
}

// ---------- the start ----------

try { const kept = JSON.parse(sessionStorage.getItem('link')); if (kept) link = { id: kept.id, up: from64(kept.up), down: from64(kept.down), n: kept.n } } catch {}
if (link) begin().catch(() => { forget(); door() }); else door()
