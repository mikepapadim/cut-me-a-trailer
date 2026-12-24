import {Theatre} from './theatre.js';
const $ = id => document.getElementById(id);
const CELL = [128, 54], SHEET = [1280, 540], ATLAS = [2560, 5940], MOST = 2048, SIDE = 224;
const SHOTS = 14;
const MOODS = ['a horror film', 'a love story', 'a comedy', 'a war film', 'a cooking show', 'a nature documentary', 'a film noir', 'a musical'];
let films = [], film = null, status = {}, looked = 0, count = 0, usable = [], places = null, shots = [], titles = null, style = 'drama', wish = '', socket, found = null, editing = -1, busy = false, ownFile = null;

// ---- every still in one big picture
const atlas = Object.assign(document.createElement('canvas'), {width: ATLAS[0], height: ATLAS[1]}), pen = atlas.getContext('2d', {willReadFrequently: false});
const cell = i => { const s = Math.floor(i / 100), c = i % 100; return [s % 2 * SHEET[0] + c % 10 * CELL[0], Math.floor(s / 2) * SHEET[1] + Math.floor(c / 10) * CELL[1]]; };
const thumb = i => { const c = Object.assign(document.createElement('canvas'), {width: CELL[0], height: CELL[1]}); c.getContext('2d').drawImage(atlas, ...cell(i), ...CELL, 0, 0, ...CELL); return c; };

const gl = $('map').getContext('webgl2', {antialias: true, alpha: false});
const program = (gl, vertex, fragment) => {
  const p = gl.createProgram();
  for (const [type, text] of [[gl.VERTEX_SHADER, vertex], [gl.FRAGMENT_SHADER, fragment]]) { const s = gl.createShader(type); gl.shaderSource(s, '#version 300 es\nprecision highp float;\n' + text); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s)); gl.attachShader(p, s); }
  gl.linkProgram(p); return p;
};
const draw = program(gl, `
  in vec4 spot; in vec2 light; uniform vec2 view; uniform vec4 camera; out vec2 at; out vec2 shine; out vec2 edge;
  void main() {
    int corner = gl_VertexID; vec2 c = vec2(corner & 1, corner >> 1);
    int sheet = int(spot.w) / 100, i = int(spot.w) % 100;
    vec2 from = vec2(sheet % 2 * 1280 + i % 10 * 128, sheet / 2 * 540 + i / 10 * 54);
    at = (from + .5 + c * vec2(127., 53.)) / vec2(2560., 5940.); shine = light; edge = c;
    vec2 p = (spot.xy - camera.xy) * camera.z + (c - .5) * vec2(2.38, 1.) * spot.z * camera.w;
    gl_Position = vec4(p / view * 2. * vec2(1., -1.), 1. - light.x * .5 - .25, 1.);
  }`, `
  in vec2 at; in vec2 shine; in vec2 edge; uniform sampler2D stills; out vec4 colour;
  void main() {
    vec3 c = texture(stills, at).rgb; vec2 e = min(edge, 1. - edge) * vec2(2.38, 1.);
    c = c * (.12 + 1.05 * shine.x) + (1. - smoothstep(0., .07, min(e.x, e.y))) * shine.y * vec3(1., .4, .2) * 1.6;
    colour = vec4(c, 1.);
  }`);
gl.useProgram(draw);
const texture = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, texture);
gl.texStorage2D(gl.TEXTURE_2D, 5, gl.RGBA8, ...ATLAS); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
let stale = false;
const refresh = () => { stale = true; };
const spots = new Float32Array(MOST * 6), goal = new Float32Array(MOST * 5), buffer = gl.createBuffer(); // x, y, size, number, light, edge
gl.bindBuffer(gl.ARRAY_BUFFER, buffer); gl.bufferData(gl.ARRAY_BUFFER, spots.byteLength, gl.DYNAMIC_DRAW);
for (const [name, size, from] of [['spot', 4, 0], ['light', 2, 16]]) { const a = gl.getAttribLocation(draw, name); gl.enableVertexAttribArray(a); gl.vertexAttribPointer(a, size, gl.FLOAT, false, 24, from); gl.vertexAttribDivisor(a, 1); }
const uniform = Object.fromEntries(['view', 'camera'].map(n => [n, gl.getUniformLocation(draw, n)]));
gl.enable(gl.DEPTH_TEST);

// the view: the film as rows of stills, or as a map
const camera = {x: 0, y: 0, zoom: 1, size: 1}; let own = null; // own: moved by the visitor
const room = () => ({w: innerWidth, h: innerHeight - ($('desk').offsetHeight - 50) - 64, top: 64});
function aim() {
  const r = room(), used = new Set(shots.map(s => s.still)), hits = found && new Map(found.map((s, i) => [s, i]));
  const across = Math.max(1, Math.ceil(Math.sqrt(count * r.w / r.h / 2.38))), w = r.w * .96 / across, h = w / 2.38, rows = Math.ceil(count / across);
  let box = null;
  if (places) { // most of the map, without the few that are far out
    const xs = [], ys = []; for (let i = 0; i < count; i++) if (usable[i]) { xs.push(places[2 * i]); ys.push(places[2 * i + 1]); }
    xs.sort((a, b) => a - b); ys.sort((a, b) => a - b); const q = (v, p) => v[Math.floor(p * (v.length - 1))] ?? 0;
    box = [q(xs, .005), q(xs, .995), q(ys, .005), q(ys, .995)];
  }
  const big = Math.min(r.h / 15, r.w / 34);
  for (let i = 0; i < count; i++) {
    let x, y, size, light = i < looked ? .82 : .1, edge = 0;
    if (box) {
      x = ((places[2 * i] - box[0]) / (box[1] - box[0] || 1) - .5) * r.w * .92; y = ((places[2 * i + 1] - box[2]) / (box[3] - box[2] || 1) - .5) * r.h * .9; size = usable[i] ? big : big * .45; light = usable[i] ? .82 : .25;
    } else { x = (i % across - (across - 1) / 2) * w; y = (Math.floor(i / across) - (rows - 1) / 2) * h; size = h * .94; if (i < looked && i > looked - 40) { light = 1.2; edge = .6; } }
    if (hits) { const n = hits.get(i); light = n === undefined ? .06 : 1.1; if (n !== undefined && n < 12) { size *= 1.7; edge = .8; } }
    else if (used.has(i)) { size *= 2; light = 1.15; edge = 1; } else if (used.size && box) light *= .55;
    goal.set([x, y, size, light, edge], i * 5);
  }
}
let last = 0;
function frame(now) {
  requestAnimationFrame(frame); if (!$('theatre').hidden) return;
  const k = 1 - Math.exp(-Math.min(.1, (now - last) / 1000) * 7), ratio = Math.min(devicePixelRatio, 2), r = room(); last = now;
  if (stale) { stale = false; gl.bindTexture(gl.TEXTURE_2D, texture); gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, gl.RGBA, gl.UNSIGNED_BYTE, atlas); gl.generateMipmap(gl.TEXTURE_2D); }
  for (let i = 0; i < count; i++) { const s = i * 6, g = i * 5; for (let j = 0; j < 3; j++) spots[s + j] += (goal[g + j] - spots[s + j]) * k; spots[s + 3] = i; spots[s + 4] += (goal[g + 3] - spots[s + 4]) * k; spots[s + 5] += (goal[g + 4] - spots[s + 5]) * k; }
  const c = $('map'), w = Math.round(innerWidth * ratio), h = Math.round(innerHeight * ratio); if (c.width !== w || c.height !== h) { c.width = w; c.height = h; aim(); }
  const to = own ?? {x: 0, y: 0, zoom: 1}; camera.x += (to.x - camera.x) * k; camera.y += (to.y - camera.y) * k; camera.zoom += (to.zoom - camera.zoom) * k;
  gl.viewport(0, 0, w, h); gl.clearColor(.047, .035, .031, 1); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
  if (!count) return;
  gl.bufferSubData(gl.ARRAY_BUFFER, 0, spots.subarray(0, count * 6));
  gl.uniform2f(uniform.view, innerWidth, innerHeight); gl.uniform4f(uniform.camera, camera.x, camera.y - shift(r) / camera.zoom, camera.zoom, camera.zoom);
  gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, count);
}
const shift = r => r.top + r.h / 2 - innerHeight / 2;
const where = i => { const s = i * 6, r = room(), h = spots[s + 2] * camera.zoom; return {x: innerWidth / 2 + (spots[s] - camera.x) * camera.zoom, y: innerHeight / 2 + shift(r) + (spots[s + 1] - camera.y) * camera.zoom, w: h * 2.38, h}; };
const under = (x, y) => { let best = -1, light = 0; for (let i = 0; i < Math.min(count, looked); i++) { const p = where(i); if (Math.abs(p.x - x) < p.w / 2 && Math.abs(p.y - y) < p.h / 2 && spots[i * 6 + 4] >= light) { best = i; light = spots[i * 6 + 4]; } } return best; };
let drag = null;
$('map').onpointerdown = e => { drag = {x: e.clientX, y: e.clientY, from: own ?? {x: 0, y: 0, zoom: 1}}; $('map').setPointerCapture(e.pointerId); };
$('map').onpointerup = () => { drag = null; };
$('map').onpointermove = e => {
  if (drag) { own = {x: drag.from.x - (e.clientX - drag.x) / drag.from.zoom, y: drag.from.y - (e.clientY - drag.y) / drag.from.zoom, zoom: drag.from.zoom}; $('peek').hidden = true; return; }
  const i = under(e.clientX, e.clientY), peek = $('peek'); peek.hidden = i < 0; if (i < 0) return;
  if (peek.dataset.still !== String(i)) { peek.dataset.still = i; peek.src = thumb(i).toDataURL('image/jpeg', .9); }
  peek.style.left = Math.min(innerWidth - 336, e.clientX + 16) + 'px'; peek.style.top = Math.max(8, e.clientY - 150) + 'px';
};
$('map').onpointerleave = () => { $('peek').hidden = true; };
$('map').onwheel = e => { e.preventDefault(); const f = own ?? {x: 0, y: 0, zoom: 1}, zoom = Math.max(1, Math.min(12, f.zoom * Math.exp(-e.deltaY / 500))), r = room(), dx = e.clientX - innerWidth / 2, dy = e.clientY - innerHeight / 2 - shift(r); own = zoom === 1 ? null : {x: f.x + dx / f.zoom - dx / zoom, y: f.y + dy / f.zoom - dy / zoom, zoom}; };
$('map').addEventListener('wheel', () => {}, {passive: false});

// ---- films
async function reels() {
  films = await (await fetch('api/films')).json();
  $('films').replaceChildren(...films.map(f => Object.assign(document.createElement('button'), {textContent: f.there ? f.title : `${f.title} (${Math.round(f.progress * 100)}%)`, onclick: () => { ownFile = null; say('film', f.id); }})), (() => {
    const b = Object.assign(document.createElement('button'), {textContent: 'Your own video'}), pick = Object.assign(document.createElement('input'), {type: 'file', accept: 'video/*', hidden: true}); b.onclick = () => pick.click(); pick.onchange = () => pick.files[0] && yours(pick.files[0]); b.append(pick); return b; })());
  mark(); if (films.some(f => !f.there)) setTimeout(reels, 1500);
}
function mark() { [...$('films').children].forEach((b, i) => b.setAttribute('aria-pressed', films[i] ? !ownFile && films[i].title === status.film : Boolean(ownFile))); $('play').disabled = $('save').disabled = $('again').disabled = busy; const f = films.find(f => f.title === status.film); if (!ownFile && f && !f.there) $('play').disabled = $('save').disabled = true; }
async function stills(title) {
  const f = films.find(f => f.title === title); if (!f) return;
  film = f; pen.clearRect(0, 0, ...ATLAS);
  await Promise.all(Array.from({length: Math.ceil(f.stills / 100)}, async (_, s) => { const image = new Image(); image.src = `stills/${f.id}/${String(s + 1).padStart(2, '0')}.jpg`; await image.decode(); if (film === f) pen.drawImage(image, 0, 0, 3200, 1340, s % 2 * SHEET[0], Math.floor(s / 2) * SHEET[1], ...SHEET); }));
  refresh();
}
/** Takes stills out of a video of the visitor. It never leaves this computer. */
async function yours(file) {
  const url = URL.createObjectURL(file), eyes = await Promise.all([0, 1, 2].map(async () => { const v = document.createElement('video'); Object.assign(v, {src: url, muted: true, preload: 'auto'}); await new Promise((ok, no) => { v.onloadeddata = ok; v.onerror = () => no(new Error('This browser cannot play that file')); }); return v; })).catch(e => { hint(e.message); return null; });
  if (!eyes) return;
  const long = eyes[0].duration; if (!Number.isFinite(long) || long < 25) { hint('Choose a video of at least 25 seconds'); return; }
  const step = Math.max(.5, long / 700), n = Math.min(MOST, Math.floor(long / step));
  ownFile = {url, title: file.name.replace(/\.[^.]+$/, '').slice(0, 60)}; film = {id: null, title: ownFile.title, step, stills: n, credit: ''}; pen.clearRect(0, 0, ...ATLAS); refresh();
  say('own', ownFile.title, {stills: n, step});
  const square = Object.assign(document.createElement('canvas'), {width: SIDE, height: SIDE}).getContext('2d', {willReadFrequently: true}), ready = new Map(); let next = 0, sent = 0;
  const flush = () => { while (sent < n) { const size = Math.min(4, n - sent); for (let i = 0; i < size; i++) if (!ready.has(sent + i)) return; const m = new Uint8Array(8 + size * 3 * SIDE * SIDE); new DataView(m.buffer).setInt32(0, 1, true); for (let i = 0; i < size; i++) { m.set(ready.get(sent + i), 8 + i * 3 * SIDE * SIDE); ready.delete(sent + i); } socket.send(m); sent += size; } };
  const mine = ownFile;
  await Promise.all(eyes.map(async v => { while (next < n && ownFile === mine) {
    const i = next++; await new Promise(ok => { v.onseeked = ok; v.currentTime = i * step + .02; });
    square.drawImage(v, 0, 0, SIDE, SIDE); const d = square.getImageData(0, 0, SIDE, SIDE).data, rgb = new Uint8Array(3 * SIDE * SIDE); for (let a = 0, b = 0; a < d.length; a += 4) { rgb[b++] = d[a]; rgb[b++] = d[a + 1]; rgb[b++] = d[a + 2]; }
    const wide = v.videoWidth / v.videoHeight, cut = Math.min(1, wide / 2.388), h = v.videoHeight * cut; pen.drawImage(v, 0, (v.videoHeight - h) / 2, v.videoWidth, h, ...cell(i), ...CELL); if (i % 24 === 0 || i === n - 1) refresh();
    ready.set(i, rgb); flush();
  } }));
  refresh();
}
document.ondragover = e => e.preventDefault(); document.ondrop = e => { e.preventDefault(); const f = e.dataTransfer.files[0]; if (f?.type.startsWith('video/')) yours(f); };

// ---- the trailer
const slots = Array.from({length: SHOTS}, (_, i) => { const li = document.createElement('li'), b = Object.assign(document.createElement('button'), {ariaLabel: `Shot ${i + 1}`, onclick: () => edit(i)}); li.append(b); $('line').append(li); return li; });
function fill(i, shot, fly) {
  const li = slots[i], show = () => { const b = li.querySelector('button'); li.replaceChildren(thumb(shot.still + Math.floor(shot.stills / 2)), Object.assign(document.createElement('b'), {textContent: shot.say}), b); li.classList.add('full'); li.title = shot.see; };
  if (!fly) { show(); return; }
  const from = where(shot.still), to = li.getBoundingClientRect(), c = thumb(shot.still); c.className = 'fly'; const put = (x, y, w, h) => Object.assign(c.style, {left: x + 'px', top: y + 'px', width: w + 'px', height: h + 'px'});
  put(from.x - from.w, from.y - from.h, from.w * 2, from.h * 2); document.body.append(c); c.getBoundingClientRect(); put(to.x, to.y, to.width, to.height); setTimeout(() => { c.remove(); show(); }, 560);
}
const REMARK = /^(more|less|but|with|without|no|not|even|much|make it (more|less|\w+er\b)|\w+er$)/i; // "funnier" is about the trailer that is there
function start(text) {
  if (!text || busy || !status.ready || !status.director) return;
  text = shots.length && REMARK.test(text) ? `${wish.slice(0, 70)}, but ${text.replace(/^(but|make it) /i, '').toLowerCase()}` : text;
  wish = text; $('wish').value = text; found = null; $('find').value = ''; busy = true; own = null; shots = []; titles = null; $('edit').hidden = true; $('after').hidden = true; $('cut').disabled = true;
  slots.forEach(li => { li.classList.remove('full', 'now'); li.replaceChildren(li.querySelector('button')); li.title = ''; }); hint('The director is writing'); aim(); say('direct', text);
}
$('ask').onsubmit = e => { e.preventDefault(); start($('wish').value.trim() || $('wish').placeholder); };
$('moods').append(...MOODS.map(m => Object.assign(document.createElement('button'), {textContent: m.replace(/^an? /, ''), onclick: () => start(m)})));
$('again').onclick = () => start(wish);
for (const b of document.querySelectorAll('.remark')) b.onclick = () => start(b.textContent);
function edit(i) {
  if (!shots[i] || busy) return;
  editing = i; const s = shots[i]; slots.forEach((li, j) => li.classList.toggle('now', i === j)); $('edit').hidden = false; $('say').value = s.say; $('see').value = s.see;
  $('others').replaceChildren(...s.others.map(o => { const b = Object.assign(document.createElement('button'), {ariaLabel: 'Take this one'}); b.append(thumb(o + Math.floor(s.stills / 2))); b.onclick = () => { s.others = [s.still, ...s.others.filter(x => x !== o)]; s.still = o; fill(i, s); aim(); edit(i); }; return b; }));
}
$('say').oninput = () => { if (shots[editing]) { shots[editing].say = $('say').value.toUpperCase(); fill(editing, shots[editing]); } };
$('swap').onclick = () => { if (shots[editing] && $('see').value.trim()) say('replace', $('see').value, {number: editing, seconds: shots[editing].seconds, say: shots[editing].say, used: shots.filter((_, i) => i !== editing).map(s => s.still)}); };
$('see').onkeydown = e => { if (e.key === 'Enter') $('swap').click(); };
$('closeEdit').onclick = () => { $('edit').hidden = true; slots.forEach(li => li.classList.remove('now')); };
let typing; $('find').oninput = () => { clearTimeout(typing); const text = $('find').value.trim(); if (!text) { found = null; aim(); return; } typing = setTimeout(() => say('find', text), 120); };

const theatre = new Theatre($('screen'), {near: m => socket.readyState === 1 && socket.send(m), info: text => { $('depth').textContent = text; }, ended: () => {}});
const show = save => {
  if (!shots.length) return; $('edit').hidden = true; $('theatre').hidden = false; $('peek').hidden = true;
  theatre.play({url: ownFile ? ownFile.url : `films/${film.id}`, step: film.step, shots, style, credit: film.credit ? `Pictures from “${film.title}”, ${film.credit}. Changed.` : '', save: save ? `${(shots.at(-1).say || 'trailer').toLowerCase().replace(/[^a-z0-9]+/g, '-')}.webm` : null});
};
$('play').onclick = () => show(false); $('replay').onclick = () => show(false); $('save').onclick = () => show(true);
const leave = () => { theatre.stop(); $('theatre').hidden = true; }; $('stop').onclick = leave;
onkeydown = e => { if (e.key === 'Escape') { if (!$('theatre').hidden) leave(); $('edit').hidden = true; $('code').hidden = true; } };
for (const [id, key] of [['behind', 'behind'], ['sound', 'sound']]) $(id).onclick = () => { theatre.set(key, !theatre[key]); $(id).setAttribute('aria-pressed', theatre[key]); };

// ---- the server
const say = (kind, text, more = {}) => socket.readyState === 1 && socket.send(JSON.stringify({kind, text, ...more}));
const hint = text => { $('doing').textContent = text; };
const seconds = ms => `${(ms / 1000).toFixed(ms < 995 ? 2 : 1)} s`;
let first = 0;
function hear(m) {
  if (m.kind === 'status') {
    const before = status.film; status = m.status; count = status.stills || count;
    if (status.film !== before && status.film) { places = null; looked = 0; shots = []; found = null; own = null; $('after').hidden = true; $('edit').hidden = true; slots.forEach(li => { li.classList.remove('full', 'now'); li.replaceChildren(li.querySelector('button')); }); if (!ownFile || ownFile.title !== status.film) { ownFile = null; stills(status.film); } }
    hint(status.problem || (status.doing ? status.doing + (status.progress > 0 && status.progress < 1 ? `, ${Math.round(status.progress * 100)}%` : '') : '')); $('cut').disabled = busy || !status.ready || !status.director; mark(); aim(); facts();
  } else if (m.kind === 'looked') { looked = m.stills; if (!places) aim(); }
  else if (m.kind === 'shows') { usable = m.usable; }
  else if (m.kind === 'begin') { style = m.style; }
  else if (m.kind === 'titles') { titles = m; hint(m.name); [...m.titles, m.name].forEach(t => theatre.learn(t)); }
  else if (m.kind === 'shot') {
    const i = m.shot.number; if (!shots.length) first = m.millis; shots[i] = m.shot; aim(); fill(i, m.shot, true); if (i === editing && !$('edit').hidden) edit(i);
  } else if (m.kind === 'cut') {
    busy = false; $('cut').disabled = false; $('after').hidden = !m.shots; if (m.shots && titles && !shots.at(-1).say) { shots.at(-1).say = titles.name; fill(shots.length - 1, shots.at(-1)); } hint(m.shots ? '' : 'The director had no idea. Try it in other words.'); $('speed').textContent = `First shot after ${seconds(first)}, whole trailer after ${seconds(m.millis)}. Look and music: ${style}`; mark(); aim();
  } else if (m.kind === 'found') { if (m.text === $('find').value.trim()) { found = m.stills; aim(); } }
  else if (m.kind === 'problem') { busy = false; $('cut').disabled = false; hint(m.text); }
}
let server = null;
function facts() { if (server) $('server').innerHTML = `Quarkus ${server.version ?? ''} on Java ${server.java}, up in ${(server.startMillis / 1000).toFixed(2)} s${server.aotCache ? ' with a Leyden AOT cache' : ''}. jitNN has looked at ${(status.ready ? status.stills : looked).toLocaleString('en')} stills${status.lookMillis ? `, ${status.lookMillis.toFixed(1)} ms each` : ''}, jitLLM directs, TornadoVM moves the map${status.way ? `, with ${status.way}` : ''}. All on this ${status.device || 'computer'}. ${film?.credit ? `Film: “${film.title}” ${film.credit}` : ''}`; }
function connect() {
  socket = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/studio`); socket.binaryType = 'arraybuffer';
  socket.onmessage = e => { if (typeof e.data === 'string') { hear(JSON.parse(e.data)); return; } const kind = new DataView(e.data).getInt32(0, true); if (kind === 1) { places = new Float32Array(e.data, 4); aim(); } else theatre.depth(new DataView(e.data).getInt32(4, true), new Uint8Array(e.data, 8)); };
  socket.onclose = () => { hint('The server has stopped'); busy = false; status = {film: status.film}; setTimeout(connect, 1500); };
}
let code = null;
const colour = text => text.replace(/[&<>]/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;'})[c]).replace(/("""[\s\S]*?"""|"(?:[^"\\\n]|\\.)*")|(\/\*[\s\S]*?\*\/|\/\/[^\n]*)|(@\w+)|\b(static|void|float|int|for|if|else|return|new|var|final|boolean|double|true|false|private|public)\b/g, (all, s, c, a, k) => s ? `<span class="n">${s}</span>` : c ? `<span class="c">${c}</span>` : a ? `<span class="a">${a}</span>` : `<span class="k">${k}</span>`);
$('showCode').onclick = async () => { const box = $('code'); box.hidden = !box.hidden; if (box.hidden) return; code ??= await (await fetch('api/code')).json(); const open = name => { box.querySelector('pre').innerHTML = colour(code[name]); [...$('tabs').children].forEach(b => b.setAttribute('aria-pressed', b.textContent === name)); }; $('tabs').replaceChildren(...Object.keys(code).map(name => Object.assign(document.createElement('button'), {textContent: name, onclick: () => open(name)}))); open(Object.keys(code)[0]); };
await reels(); connect(); requestAnimationFrame(frame);
fetch('api/server').then(r => r.json()).then(s => { server = s; facts(); });
let idea = 0; setInterval(() => { $('wish').placeholder = `Make it ${MOODS[++idea % MOODS.length]}`; }, 3500);
addEventListener('resize', aim); window.studio = {theatre, state: () => ({count, looked, shots, busy, status})};
