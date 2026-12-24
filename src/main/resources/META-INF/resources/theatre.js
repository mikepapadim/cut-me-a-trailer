// Plays a trailer: cuts between places in the film, puts titles behind the actors, and makes its own sound.
import {music} from './music.js';

const WIDE = 392, HIGH = 168, W = 1920, H = 804, END = 3.2;
const VERTEX = `#version 300 es
out vec2 at; void main() { vec2 c = vec2(gl_VertexID & 1, gl_VertexID >> 1); at = vec2(c.x, 1. - c.y); gl_Position = vec4(c * 2. - 1., 0., 1.); }`;
const FRAGMENT = `#version 300 es
precision highp float; in vec2 at; out vec4 colour;
uniform sampler2D film, words, near; uniform vec4 crop; uniform float title, limit, fade, flash, time, zoom, fly, sat, hard, dirt, split, lift; uniform vec2 push; uniform vec3 low, high;
float grain(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233)) + time) * 43758.5453); }
void main() {
  vec2 p = (at - .5) / zoom + .5, tp = at; float d = texture(near, p).r;
  if (fly > 0.) { // time stands still, and the camera moves: each ray looks for the first thing that it meets, from near to far
    vec2 o = p; float middle = max(limit, .3);
    for (int i = 0; i <= 56; i++) {
      float z = 1. - float(i) / 56., k = z - middle; vec2 q = (o - .5) / (1. + fly * k) + .5 - push * k; float there = texture(near, q).r;
      if (there >= z || i == 56) { p = q; d = z; break; }
    }
  }
  vec2 b = split * (at - .5); vec3 c = vec3(texture(film, crop.xy + (p + b) * crop.zw).r, texture(film, crop.xy + p * crop.zw).g, texture(film, crop.xy + (p - b) * crop.zw).b);
  c = 1. - pow(1. - clamp(c, 0., 1.), vec3(lift)); // a dark film becomes lighter, and white stays white
  float grey = dot(c, vec3(.3, .59, .11)); c = mix(vec3(grey), c, sat); c = mix(c, c * c * (3. - 2. * c), hard); c *= mix(low, high, smoothstep(0., .75, grey)); c *= 1. - .45 * smoothstep(.35, .95, length((at - .5) * vec2(1., .8)));
  vec4 w = texture(words, tp);
  float behind = limit < 0. ? 1. : 1. - smoothstep(limit - .012, limit + .012, d);
  c = mix(c, w.rgb, w.a * title * behind);
  c = c * fade + flash + (grain(at * 900.) - .5) * dirt; colour = vec4(c, 1.);
}`;

// colours of each kind of film: how colourful, how hard, dark and light parts, grain, and colours that part at the edge
const LOOKS = {
  horror: {sat: .5, hard: .75, low: [.62, .95, 1.02], high: [.92, 1.04, .95], dirt: .085}, noir: {sat: 0, hard: 1, low: [.85, .87, .95], high: [1.12, 1.11, 1.08], dirt: .1},
  romance: {sat: 1.08, hard: .15, low: [1.12, .95, 1.02], high: [1.1, 1, .93], dirt: .02}, comedy: {sat: 1.25, hard: .25, low: [1.08, 1.04, 1], high: [1.08, 1.06, 1], dirt: .015},
  war: {sat: .34, hard: .9, low: [.95, 1, 1.02], high: [1.1, 1.06, .96], dirt: .08}, epic: {sat: 1.05, hard: .6, low: [.8, .95, 1.15], high: [1.14, 1.03, .88], dirt: .03},
  space: {sat: .85, hard: .6, low: [.65, .95, 1.25], high: [1.08, 1, 1.05], dirt: .03, split: .006}, nature: {sat: 1.22, hard: .3, low: [.95, 1.02, 1], high: [1.05, 1.04, .98], dirt: .012},
  western: {sat: .55, hard: .6, low: [1.12, .9, .7], high: [1.22, 1.03, .76], dirt: .07}, drama: {sat: .6, hard: .3, low: [.88, .96, 1.12], high: [1.02, 1.01, 1], dirt: .04}};

// how fast the narrator speaks, slower is also deeper, and the last words
const VOICES = {
  horror: [.8, 'Do not watch it alone.'], noir: [.84, 'Trust nobody.'], romance: [.92, 'Bring somebody you love.'], comedy: [.98, 'Coming soon. Bring snacks.'], war: [.82, 'Coming soon.'],
  epic: [.82, 'The legend begins.'], space: [.84, 'Coming soon, to a planet near you.'], nature: [.9, 'Take only pictures.'], western: [.82, 'Coming soon, to a town near you.'], drama: [.88, 'Bring a handkerchief.']};

export class Theatre {
  constructor(canvas, {near, info, ended}) {
    Object.assign(this, {canvas, ask: near, info, ended, behind: true, sound: true, run: 0, number: 0, waiting: null, times: [], lift: 1, spoken: new Map()}); this.glance = Object.assign(document.createElement('canvas'), {width: 32, height: 14}).getContext('2d', {willReadFrequently: true});
    const gl = this.gl = canvas.getContext('webgl2', {alpha: false, preserveDrawingBuffer: true}), p = gl.createProgram();
    for (const [type, text] of [[gl.VERTEX_SHADER, VERTEX], [gl.FRAGMENT_SHADER, FRAGMENT]]) { const s = gl.createShader(type); gl.shaderSource(s, text); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s)); gl.attachShader(p, s); }
    gl.linkProgram(p); gl.useProgram(p); this.u = Object.fromEntries(['film', 'words', 'near', 'crop', 'title', 'limit', 'fade', 'flash', 'time', 'zoom', 'fly', 'push', 'sat', 'hard', 'low', 'high', 'dirt', 'split', 'lift'].map(n => [n, gl.getUniformLocation(p, n)]));
    this.t = ['film', 'words', 'near', 'held'].map(() => { const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t); for (const k of [gl.TEXTURE_WRAP_S, gl.TEXTURE_WRAP_T]) gl.texParameteri(gl.TEXTURE_2D, k, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); return t; });
    gl.uniform1i(this.u.film, 0); gl.uniform1i(this.u.words, 1); gl.uniform1i(this.u.near, 2); gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
    this.small = Object.assign(document.createElement('canvas'), {width: WIDE, height: HIGH}).getContext('2d', {willReadFrequently: true});
    this.words = Object.assign(document.createElement('canvas'), {width: W, height: H}).getContext('2d', {willReadFrequently: true});
    this.videos = [0, 1].map(() => Object.assign(document.createElement('video'), {preload: 'auto', playsInline: true}));
  }
  set(key, value) { this[key] = value; if (this.out) this.out.gain.setTargetAtTime(this.sound ? 1 : 0, this.audio.currentTime, .02); }
  stop() { this.run++; this.videos.forEach(v => v.pause()); this.out?.gain.setTargetAtTime(0, this.audio.currentTime, .03); if (this.recorder?.state === 'recording') { this.keep = false; this.recorder.stop(); } }

  upload(slot, source) { const gl = this.gl; gl.activeTexture(gl.TEXTURE0 + (slot === 3 ? 0 : slot)); gl.bindTexture(gl.TEXTURE_2D, this.t[slot]); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, source); }
  /** The part of the video that has the shape of the screen. */
  crop(v) { const wide = v.videoWidth / v.videoHeight / (W / H); return wide > 1 ? [(1 - 1 / wide) / 2, 0, 1 / wide, 1] : [0, (1 - wide) / 2, 1, wide]; }
  write(text, last) {
    const c = this.words; c.clearRect(0, 0, W, H); this.box = null; if (!text) { this.upload(1, c.canvas); return; }
    const parts = text.split(/\s+/); let lines = [text]; if (text.length > 13 && parts.length > 1) { let best = 1e9; for (let i = 1; i < parts.length; i++) { const a = parts.slice(0, i).join(' '), b = parts.slice(i).join(' '); if (Math.max(a.length, b.length) < best) { best = Math.max(a.length, b.length); lines = [a, b]; } } }
    let size = last ? 330 : 270; const font = s => `900 ${s}px "Arial Narrow", "Liberation Sans Narrow", Impact, "Ubuntu Condensed", sans-serif`; c.font = font(size); const widest = Math.max(...lines.map(l => c.measureText(l).width)); size = Math.floor(Math.min(size, size * W * .9 / widest, H * .74 / lines.length / .95)); c.font = font(size);
    c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillStyle = last ? '#ff5a36' : '#fff4e6'; lines.forEach((l, i) => c.fillText(l, W / 2, H / 2 + (i - (lines.length - 1) / 2) * size * .95));
    const shade = () => { c.globalCompositeOperation = 'destination-over'; c.shadowColor = '#000'; c.shadowBlur = 60; c.fillStyle = '#000a'; lines.forEach((l, i) => c.fillText(l, W / 2, H / 2 + (i - (lines.length - 1) / 2) * size * .95)); c.shadowBlur = 0; c.shadowColor = 'transparent'; c.globalCompositeOperation = 'source-over'; };
    const a = c.getImageData(0, 0, W, H).data; this.box = []; for (let y = 0; y < HIGH; y++) for (let x = 0; x < WIDE; x++) if (a[(Math.floor((y + .5) * H / HIGH) * W + Math.floor((x + .5) * W / WIDE)) * 4 + 3] > 100) this.box.push(y * WIDE + x);
    shade(); this.upload(1, c.canvas);
  }
  /** The depth of a picture is back. It is shown together with the picture that it belongs to. */
  depth(number, near) {
    if (!near.length) { this.flat = true; this.info('No depth: the GPU has no memory left. The titles stand in front.'); return; }
    if (this.waiting?.number !== number) return;
    const gl = this.gl, took = performance.now() - this.waiting.asked; this.waiting = null; this.times.push(took); if (this.times.length > 30) this.times.shift();
    [this.t[0], this.t[3]] = [this.t[3], this.t[0]]; this.held = true;
    gl.activeTexture(gl.TEXTURE2); gl.bindTexture(gl.TEXTURE_2D, this.t[2]); gl.texImage2D(gl.TEXTURE_2D, 0, gl.R8, WIDE, HIGH, 0, gl.RED, gl.UNSIGNED_BYTE, near);
    if (this.box?.length) { // the title stands where at most a fifth of it is hidden
      const all = this.box.map(i => near[i]).sort((a, b) => a - b), q = p => all[Math.floor(p * (all.length - 1))]; let gap = 0, best = q(.9);
      for (let p = .8; p < .96; p += .02) { const g = q(Math.min(1, p + .04)) - q(p); if (g > gap) { gap = g; best = (q(p) + q(Math.min(1, p + .04))) / 2; } }
      const limit = best / 255; this.limit = this.limit < 0 ? limit : this.limit + (limit - this.limit) * .15;
    }
    this.info(`Depth of each picture in ${(this.times.reduce((a, b) => a + b) / this.times.length).toFixed(0)} ms, there and back`);
  }
  paint({title = 0, fade = 1, flash = 0, zoom = 1, crop = [0, 0, 1, 1], masked = false, fly = 0, push = [0, 0], lift = 1, plain = false}) {
    const gl = this.gl, u = this.u; gl.viewport(0, 0, W, H); this.t.slice(0, 3).forEach((t, i) => { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, t); });
    gl.uniform4f(u.crop, ...crop); gl.uniform1f(u.title, title); gl.uniform1f(u.limit, masked ? this.limit : -1); gl.uniform1f(u.fade, fade); gl.uniform1f(u.flash, flash); gl.uniform1f(u.time, performance.now() % 1000 / 1000); gl.uniform1f(u.zoom, zoom); gl.uniform1f(u.fly, fly); gl.uniform2f(u.push, ...push); gl.uniform1f(u.lift, lift);
    const look = plain ? {sat: 1, hard: 0, low: [1, 1, 1], high: [1, 1, 1], dirt: .03} : this.look; for (const k of ['sat', 'hard', 'dirt']) gl.uniform1f(u[k], look[k]); gl.uniform1f(u.split, look.split ?? 0); gl.uniform3f(u.low, ...look.low); gl.uniform3f(u.high, ...look.high); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  }

  /** How much lighter the picture has to be, so that one can see it. */
  expose(v, [x, y, w, h], at_once) {
    const s = this.glance; s.drawImage(v, x * v.videoWidth, y * v.videoHeight, w * v.videoWidth, h * v.videoHeight, 0, 0, 32, 14); const d = s.getImageData(0, 0, 32, 14).data; let sum = 0;
    for (let i = 0; i < d.length; i += 4) sum += .3 * d[i] + .59 * d[i + 1] + .11 * d[i + 2];
    const mean = Math.min(.9, Math.max(.02, sum / 448 / 255)), want = Math.min(3.2, Math.max(1, Math.log(1 - .36) / Math.log(1 - mean))); this.lift = at_once ? want : this.lift + (want - this.lift) * .12;
  }

  // ---- the narrator: a network on the CPU of the server says the titles
  learn(text) {
    if (!text) return null; if (this.spoken.size > 80) this.spoken.clear();
    if (!this.spoken.has(text)) this.spoken.set(text, fetch('api/voice?say=' + encodeURIComponent(text)).then(r => r.ok ? r.arrayBuffer() : null).then(b => b?.byteLength > 44 ? new OfflineAudioContext(1, 1, 48000).decodeAudioData(b) : null).catch(() => null));
    return this.spoken.get(text);
  }
  /** @param room how many seconds there are: a long line is said a bit faster */
  tell(sound, at, room) {
    if (!sound) return; const a = this.audio, s = a.createBufferSource(), low = a.createBiquadFilter(), g = a.createGain(), hall = a.createGain(), rate = Math.min(1.15, Math.max(VOICES[this.style][0], sound.duration / room)), end = at + sound.duration / rate;
    s.buffer = sound; s.playbackRate.value = rate; low.type = 'lowshelf'; low.frequency.value = 220; low.gain.value = 7; g.gain.value = 1.9; hall.gain.value = .22; s.connect(low); low.connect(g); g.connect(this.out); g.connect(hall); hall.connect(this.hall); s.start(at); this.made.push(s);
    const m = this.band.gain; m.setTargetAtTime(.38, at - .08, .05); m.setTargetAtTime(1, end, .18);
  }

  // ---- sound, made here: no recording, no licence
  open() {
    if (this.audio) { this.audio.resume(); return; }
    const a = this.audio = new AudioContext(); this.out = a.createGain(); const press = a.createDynamicsCompressor(); this.out.connect(press); press.connect(a.destination); this.tape = a.createMediaStreamDestination(); press.connect(this.tape);
    this.band = a.createGain(); this.band.connect(this.out); this.hall = a.createConvolver(); this.hall.connect(this.out); const echo = a.createBuffer(2, a.sampleRate * 1.8, a.sampleRate); for (const c of [0, 1]) { const e = echo.getChannelData(c); for (let i = 0; i < e.length; i++) e[i] = (Math.random() * 2 - 1) * Math.exp(-i / a.sampleRate * 3.4); } this.hall.buffer = echo;
    this.voice = this.videos.map(v => { const g = a.createGain(); g.gain.value = 0; a.createMediaElementSource(v).connect(g); g.connect(this.out); return g; });
    const n = a.createBuffer(1, a.sampleRate * 4, a.sampleRate), d = n.getChannelData(0); for (let i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1; this.noise = n;
  }
  boom(at, strong = 1) {
    const a = this.audio, o = a.createOscillator(), g = a.createGain(); o.frequency.setValueAtTime(95, at); o.frequency.exponentialRampToValueAtTime(28, at + 1.1); g.gain.setValueAtTime(.0001, at); g.gain.exponentialRampToValueAtTime(.95 * strong, at + .012); g.gain.exponentialRampToValueAtTime(.0001, at + 1.9); o.connect(g); g.connect(this.band); o.start(at); o.stop(at + 2);
    const s = a.createBufferSource(), f = a.createBiquadFilter(), h = a.createGain(); s.buffer = this.noise; f.type = 'lowpass'; f.frequency.setValueAtTime(1800, at); f.frequency.exponentialRampToValueAtTime(90, at + .8); h.gain.setValueAtTime(.4 * strong, at); h.gain.exponentialRampToValueAtTime(.0001, at + .9); s.connect(f); f.connect(h); h.connect(this.band); s.start(at); s.stop(at + 1);
    this.made.push(o, s);
  }
  rise(from, to) {
    const a = this.audio, g = a.createGain(), s = a.createBufferSource(), f = a.createBiquadFilter(); s.buffer = this.noise; s.loop = true; f.type = 'bandpass'; f.Q.value = 5; f.frequency.setValueAtTime(180, from); f.frequency.exponentialRampToValueAtTime(5200, to); g.gain.setValueAtTime(.0001, from); g.gain.exponentialRampToValueAtTime(.4, to - .05); g.gain.linearRampToValueAtTime(0, to); s.connect(f); f.connect(g); g.connect(this.band); s.start(from); s.stop(to); this.made.push(s);
    for (const tone of [55, 82.4]) { const o = a.createOscillator(), h = a.createGain(); o.type = 'sawtooth'; o.frequency.setValueAtTime(tone, from); o.frequency.exponentialRampToValueAtTime(tone * 2, to); h.gain.setValueAtTime(.0001, from); h.gain.exponentialRampToValueAtTime(.09, to - .05); h.gain.linearRampToValueAtTime(0, to); o.connect(h); h.connect(this.band); o.start(from); o.stop(to); this.made.push(o); }
  }
  score(shots, begin, said) {
    let t = begin; const starts = shots.map(s => { const a = t; t += s.seconds; return a; }); shots.forEach((s, i) => { if (s.say || i > shots.length - 6) this.boom(starts[i] + (s.say ? .3 : 0), i === shots.length - 1 ? 1 : s.say ? .75 : .45); });
    const last = starts.at(-1); if (shots.length > 4) this.rise(Math.max(begin, last - 4), last - .25); this.boom(t, 1); this.made.push(...music(this.audio, this.band, this.style, starts, t));
    this.band.gain.cancelScheduledValues(0); this.band.gain.setValueAtTime(1, begin); shots.forEach((s, i) => this.tell(said[i], starts[i] + .4, s.seconds - .55)); this.tell(said[shots.length], t + .5, END - .7); return t;
  }

  async seek(v, url, time) {
    const full = new URL(url, location.href).href; if (v.src !== full) { v.src = full; await new Promise((ok, no) => { v.onloadedmetadata = ok; v.onerror = () => no(new Error('The film cannot be played')); }); }
    v.pause(); if (Math.abs(v.currentTime - time) < .001 && v.readyState >= 2) return; await new Promise(ok => { v.onseeked = ok; v.currentTime = time; });
  }
  async play({url, step, shots, style, credit, save}) {
    this.style = style in LOOKS ? style : 'drama'; this.look = LOOKS[this.style];
    this.stop(); const run = ++this.run, on = () => this.run === run; this.open(); this.made?.forEach(n => { try { n.stop(); } catch { /* it had ended */ } }); this.made = []; this.info(''); this.flat = false;
    shots = shots.filter(Boolean); const time = s => s.still * step + .06;
    try { await Promise.all([this.seek(this.videos[0], url, time(shots[0])), shots[1] && this.seek(this.videos[1], url, time(shots[1]))]); } catch (e) { this.info(e.message); return; }
    const patient = new Promise(ok => setTimeout(ok, 2500)), said = await Promise.all([...shots.map(s => s.say), VOICES[this.style][1]].map(t => Promise.race([this.learn(t), patient])));
    if (!on()) return;
    this.out.gain.cancelScheduledValues(0); this.out.gain.value = this.sound ? 1 : 0;
    if (save) this.record(save);
    const now = () => this.audio.currentTime, begin = now() + .15; this.score(shots, begin, said); let start = begin; const ready = [null, null];
    for (let i = 0; i < shots.length && on(); i++) {
      const shot = shots[i], v = this.videos[i % 2], g = this.voice[i % 2].gain, end = start + shot.seconds, last = i === shots.length - 1; await ready[i % 2]; const crop = this.crop(v); this.write(shot.say, last); this.held = false; this.limit = -1; this.waiting = null; this.expose(v, crop, true); let frames = 0;
      await v.play().catch(() => {}); g.cancelScheduledValues(0); g.setTargetAtTime(.5, now(), .04); g.setTargetAtTime(0, end - .12, .05);
      let stopped = 0;
      await new Promise(done => { const tick = () => {
        if (!on()) { done(); return; } const t = now() - start, left = end - now(); if (left <= 0) { done(); return; }
        const masked = this.behind && !this.flat && Boolean(shot.say);
        if (masked) { if (!this.waiting && !stopped) this.send(v, crop); else if (this.waiting && performance.now() - this.waiting.asked > 400) this.waiting = null; } 
        const fits = masked && this.held; if (!fits) this.upload(0, v); if (!stopped && ++frames % 6 === 0) this.expose(v, crop);
        const still = last && fits && t > shot.seconds * .3; if (still && !stopped) { stopped = now(); v.pause(); this.waiting = {number: -1, asked: Infinity}; this.boom(now(), .5); }
        const f = stopped ? now() - stopped : 0, ease = f ? 1 - Math.exp(-f * 1.1) : 0;
        const slow = i < shots.length - 5, fly = .2 * ease, push = [.075 * Math.sin(f * 1.25) * ease, .02 * Math.sin(f * .8) * ease], m = Math.max(this.limit, .3), wide = Math.max(Math.abs(push[0]), Math.abs(push[1])), safe = Math.max(.5 / ((.5 - wide * m) * (1 - fly * m)), .5 / (.5 - wide * (1 - m)),1), // no ray leaves the picture
          title = shot.say ? Math.min(1, Math.max(0, (t - .3) / .25)) * Math.min(1, last ? 1 : Math.max(0, left / .25)) : 0;
        if (t >= 0) this.paint({crop: crop, title: masked && !fits ? 0 : title, masked: fits, fade: slow || last ? Math.min(1, t / .22, last ? 1 : left / .16) : 1, flash: !slow && !last ? Math.max(0, .4 - t * 3.2) : 0, zoom: (1 + .035 * (stopped ? stopped - start : t) / shot.seconds) * safe, fly: stopped ? .001 + fly : 0, push, lift: this.lift});
        requestAnimationFrame(tick); }; tick(); });
      v.pause(); if (shots[i + 2] && on()) ready[i % 2] = this.seek(v, url, time(shots[i + 2])).catch(() => {}); start = end;
    }
    if (!on()) return; this.card(shots.at(-1)?.say || 'THE END', credit, VOICES[this.style][1]); const until = now() + END;
    await new Promise(done => { const tick = () => { const left = until - now(); if (!on() || left <= 0) { done(); return; } this.upload(0, this.words.canvas); this.paint({plain: true, fade: Math.min(1, (END - left) / .3, left / .4)}); requestAnimationFrame(tick); }; tick(); });
    if (on()) { if (this.recorder?.state === 'recording') this.recorder.stop(); this.ended(); }
  }
  send(v, crop) {
    const s = this.small, [x, y, w, h] = crop; s.drawImage(v, x * v.videoWidth, y * v.videoHeight, w * v.videoWidth, h * v.videoHeight, 0, 0, WIDE, HIGH); this.upload(3, v);
    const d = s.getImageData(0, 0, WIDE, HIGH).data, m = new Uint8Array(8 + 3 * WIDE * HIGH), head = new DataView(m.buffer); head.setInt32(0, 2, true); head.setInt32(4, ++this.number, true); for (let a = 0, b = 8; a < d.length; a += 4) { m[b++] = d[a]; m[b++] = d[a + 1]; m[b++] = d[a + 2]; }
    this.waiting = {number: this.number, asked: performance.now()}; this.ask(m);
  }
  card(name, credit, last) {
    this.write(name, true); const c = this.words, picture = c.canvas; const copy = document.createElement('canvas'); copy.width = W; copy.height = H; copy.getContext('2d').drawImage(picture, 0, 0);
    c.fillStyle = '#070504'; c.fillRect(0, 0, W, H); c.drawImage(copy, W * .15, H * .06, W * .7, H * .7); c.textAlign = 'center'; c.fillStyle = '#e9dace'; c.font = '600 34px "Segoe UI", Ubuntu, sans-serif'; c.fillText(last, W / 2, H * .79); c.fillStyle = '#d6c4b8'; c.font = '27px "Segoe UI", Ubuntu, sans-serif'; c.fillText('Java cut this trailer on the GPU, and spoke it on the CPU', W / 2, H * .865); c.fillStyle = '#b5a397'; c.font = '25px "Segoe UI", Ubuntu, sans-serif'; c.fillText(credit, W / 2, H * .925); this.gl.activeTexture(this.gl.TEXTURE1); this.gl.bindTexture(this.gl.TEXTURE_2D, this.t[1]); this.gl.texImage2D(this.gl.TEXTURE_2D, 0, this.gl.RGBA8, 1, 1, 0, this.gl.RGBA, this.gl.UNSIGNED_BYTE, new Uint8Array(4));
  }
  record(name) {
    const stream = new MediaStream([...this.canvas.captureStream(30).getVideoTracks(), ...this.tape.stream.getAudioTracks()]), type = ['video/webm;codecs=vp9,opus', 'video/webm', 'video/mp4'].find(t => MediaRecorder.isTypeSupported(t)), r = this.recorder = new MediaRecorder(stream, {mimeType: type, videoBitsPerSecond: 9e6}), parts = []; this.keep = true;
    r.ondataavailable = e => parts.push(e.data); r.onstop = () => { if (!this.keep) return; const a = Object.assign(document.createElement('a'), {href: URL.createObjectURL(new Blob(parts, {type})), download: type.includes('mp4') ? name.replace('webm', 'mp4') : name}); a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 10000); this.info('Saved'); }; r.start();
  }
}
