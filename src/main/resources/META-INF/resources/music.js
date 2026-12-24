// Music for a trailer, written by a few rules while you wait. Nothing is a recording. The cuts give the time.
const hz = n => 440 * 2 ** ((n - 69) / 12);
const MINOR = [0, 2, 3, 5, 7, 8, 10], MAJOR = [0, 2, 4, 5, 7, 9, 11];
// chords are steps of the scale; beat in seconds
const SONGS = {
  horror: {root: 38, scale: [0, 1, 3, 6, 7, 8, 11], chords: [0, 1, 0, 3], beat: 1.1, loud: .9}, noir: {root: 45, scale: MINOR, chords: [0, 3, 0, 4], beat: .62, loud: .9},
  romance: {root: 53, scale: MAJOR, chords: [0, 4, 5, 3], beat: .72, loud: .9}, comedy: {root: 55, scale: MAJOR, chords: [0, 3, 4, 0], beat: .46, loud: .9},
  war: {root: 38, scale: MINOR, chords: [0, 0, 5, 6], beat: .5, loud: 1}, epic: {root: 45, scale: MINOR, chords: [0, 5, 2, 6], beat: .66, loud: 1},
  space: {root: 40, scale: MINOR, chords: [0, 5, 3, 4], beat: .52, loud: .9}, nature: {root: 50, scale: MAJOR, chords: [0, 3, 5, 4], beat: .84, loud: .9},
  western: {root: 45, scale: MINOR, chords: [0, 6, 5, 4], beat: .6, loud: 1}, drama: {root: 48, scale: MINOR, chords: [0, 5, 2, 6], beat: .95, loud: .9}};
const strings = new Map();

/** Plays from the first cut to the last. Before the name of the film there is a moment of silence, and then one chord. */
export function music(a, to, style, starts, end) {
  const song = SONGS[style], made = [], bus = a.createGain(), last = starts.at(-1), begin = starts[0]; bus.connect(to);
  bus.gain.setValueAtTime(.0001, begin); bus.gain.exponentialRampToValueAtTime(.32 * song.loud, begin + 1.2); bus.gain.linearRampToValueAtTime(.62 * song.loud, last - .5); bus.gain.linearRampToValueAtTime(0, last - .28); bus.gain.setValueAtTime(.7, last); bus.gain.setValueAtTime(.7, end - .5); bus.gain.linearRampToValueAtTime(0, end + 2.6);
  const note = step => song.root + 12 * Math.floor(step / song.scale.length) + song.scale[(step % song.scale.length + song.scale.length) % song.scale.length];
  const envelope = (t, up, hold, down, loud) => { const g = a.createGain(); g.gain.setValueAtTime(.0001, t); g.gain.linearRampToValueAtTime(loud, t + up); g.gain.setValueAtTime(loud, t + up + hold); g.gain.exponentialRampToValueAtTime(.0001, t + up + hold + down); g.connect(bus); return g; };
  const wave = (type, f, t, stop, into, off = 0) => { const o = a.createOscillator(); o.type = type; o.frequency.value = f; o.detune.value = off; o.connect(into); o.start(t); o.stop(stop); made.push(o); return o; };
  const play = {
    /** Many bows: detuned, slow, not too bright. */
    bows(n, t, d, v = .1, bright = 1100) { const g = envelope(t, Math.min(.5, d * .35), d * .5, d * .5 + .3, v), f = a.createBiquadFilter(); f.type = 'lowpass'; f.frequency.value = bright; f.connect(g); for (const off of [-9, 0, 8]) wave('sawtooth', hz(n), t, t + d * 1.35 + .6, f, off); },
    brass(n, t, d, v = .16) { const g = envelope(t, .05, d * .5, d * .5, v), f = a.createBiquadFilter(); f.type = 'lowpass'; f.frequency.setValueAtTime(200, t); f.frequency.linearRampToValueAtTime(1500, t + .12); f.frequency.linearRampToValueAtTime(500, t + d); f.connect(g); for (const off of [-6, 6]) wave('sawtooth', hz(n), t, t + d + .1, f, off); },
    keys(n, t, v = .3) { [1, .35, .14, .06].forEach((part, i) => wave(i ? 'sine' : 'triangle', hz(n) * (i + 1) * (1 + .0004 * i * i), t, t + 2.4, envelope(t, .004, 0, 2.3 / (1 + i * .7), v * part))); },
    bell(n, t, v = .12) { const g = envelope(t, .003, 0, 2.6, v), o = wave('sine', hz(n), t, t + 2.7, g), depth = a.createGain(); depth.gain.setValueAtTime(hz(n) * 2.2, t); depth.gain.exponentialRampToValueAtTime(1, t + 1.5); depth.connect(o.frequency); wave('sine', hz(n) * 3.51, t, t + 2.7, depth); },
    whistle(n, t, d, v = .13) { const g = envelope(t, .07, d * .7, d * .3, v), o = wave('sine', hz(n), t, t + d + .1, g), w = a.createGain(); w.gain.value = hz(n) * .012; w.connect(o.frequency); wave('sine', 5.6, t, t + d + .1, w); },
    synth(n, t, v = .09) { const g = envelope(t, .004, .03, .2, v), f = a.createBiquadFilter(); f.type = 'lowpass'; f.Q.value = 7; f.frequency.setValueAtTime(2600, t); f.frequency.exponentialRampToValueAtTime(300, t + .22); f.connect(g); wave('sawtooth', hz(n), t, t + .3, f); },
    /** A plucked string: noise that runs in a circle and gets softer (Karplus and Strong, 1983). */
    pluck(n, t, v = .5, long = 1.6) { const key = `${n} ${long}`; if (!strings.has(key)) { const r = a.sampleRate, b = a.createBuffer(1, r * long, r), d = b.getChannelData(0), p = Math.round(r / hz(n)); for (let i = 0; i < d.length; i++) d[i] = i < p ? Math.random() * 2 - 1 : (d[i - p] + (i > p ? d[i - p - 1] : 0)) * .4985; strings.set(key, b); } const s = a.createBufferSource(); s.buffer = strings.get(key); s.connect(envelope(t, .002, long * .3, long * .6, v)); s.start(t); made.push(s); },
    drum(t, f = 70, v = .7, d = .35) { const o = wave('sine', f, t, t + d + .05, envelope(t, .003, 0, d, v)); o.frequency.setValueAtTime(f * 2, t); o.frequency.exponentialRampToValueAtTime(f * .6, t + d); },
    brush(t, f = 5000, v = .12, d = .08) { const key = 'noise'; if (!strings.has(key)) { const b = a.createBuffer(1, a.sampleRate, a.sampleRate), x = b.getChannelData(0); for (let i = 0; i < x.length; i++) x[i] = Math.random() * 2 - 1; strings.set(key, b); } const s = a.createBufferSource(), h = a.createBiquadFilter(); s.buffer = strings.get(key); h.type = 'highpass'; h.frequency.value = f; s.connect(h); h.connect(envelope(t, .002, 0, d, v)); s.start(t, Math.random() * .5, d + .1); made.push(s); }};
  const b = song.beat, beats = Math.floor((last - .3 - begin) / b);
  for (let i = 0; i < beats; i++) {
    const t = begin + i * b, bar = Math.floor(i / 4), beat = i % 4, c = song.chords[bar % 4], up = i / beats, chord = [c, c + 2, c + 4];
    if (style === 'horror') { if (!beat) { play.bows(note(0), t, b * 4, .16, 500); play.bows(note(c + 14), t, b * 4, .035 + .05 * up, 3000); play.bows(note(c + 15), t, b * 4, .035 + .05 * up, 3000); } play.drum(t, 48, .6); play.drum(t + .24, 44, .4); if (i % 3 === 2) play.bell(note(14 + (i * 5) % 9), t + b / 2, .07); }
    else if (style === 'noir') { play.pluck(note([c, c + 2, c + 4, c + 6][beat]) - 12, t, .75, 1); play.brush(t, 6000, .07, .16); play.brush(t + b * .66, 7500, .09); if (beat === 1 || (beat === 3 && bar % 2)) [...chord, c + 6].forEach(n => play.keys(note(n) + 12, t + b * .66, .09)); if (beat === 2) play.keys(note(c + 9 + bar % 3) + 12, t, .16); }
    else if (style === 'romance') { [0, 2, 4, 2].forEach((n, j) => j % 2 === 0 || up > .3 ? play.keys(note(c + n + (beat % 2 ? 7 : 0)), t + j * b / 4, .15) : 0); if (!beat) { chord.forEach(n => play.bows(note(n), t, b * 4, .03 + .05 * up)); play.keys(note(c) - 12, t, .3); } if (beat % 2 === 0) play.keys(note(c + [11, 9, 8, 9][(bar + beat / 2) % 4]), t, .2); }
    else if (style === 'comedy') { play.pluck(note(beat % 2 ? c + 4 : c) - 12, t, .7, .5); chord.forEach(n => play.pluck(note(n), t + b / 2, .3, .35)); play.pluck(note([7, 9, 11, 9, 12, 11, 9, 8][i % 8] + (c % 3)) + 12, t, .32, .4); play.brush(t + b / 2, 3000, .1, .04); if (!beat) play.drum(t, 75, .5, .2); }
    else if (style === 'war') { for (let j = 0; j < 4; j++) if (j !== 1 || up > .4) play.brass(note(c) - (j % 2 ? 0 : 12), t + j * b / 4, b / 4, .1 + .08 * up); play.drum(t, 62, .8); if (up > .25) play.drum(t + b * .75, 85, .5, .2); if (up > .5) for (let j = 0; j < 4; j++) play.brush(t + j * b / 4, 1500, .1 + .12 * up, .07); if (!beat) chord.forEach(n => play.brass(note(n), t, b * 3.6, .06 + .07 * up)); }
    else if (style === 'epic') { if (!beat) { chord.forEach(n => { play.bows(note(n), t, b * 4, .07); if (up > .4) play.brass(note(n), t, b * 3.7, .09); }); play.bows(note(c) - 12, t, b * 4, .13, 600); } [0, 2, 4, 2].forEach((n, j) => play.bows(note(c + n + 7), t + j * b / 4, b / 5, .05 + .05 * up, 2200)); if (up > .3 || !beat) play.drum(t, 55, .8, .5); if (up > .6) play.drum(t + b / 2, 70, .5); }
    else if (style === 'space') { for (let j = 0; j < 4; j++) play.synth(note(c + [0, 4, 7, 9, 11, 7, 4, 2][(i * 4 + j) % 8]) + 12, t + j * b / 4, .05 + .07 * up); if (!beat) { chord.forEach(n => play.bows(note(n) + 12, t, b * 4, .04, 1500)); play.bows(note(c), t, b * 4, .14, 350); } if (up > .3) play.drum(t, 52, .8); if (up > .5) play.brush(t + b / 2, 8000, .1, .05); }
    else if (style === 'nature') { if (!beat) { chord.forEach(n => play.bows(note(n), t, b * 4, .06)); play.bows(note(c) - 12, t, b * 4, .08, 500); } play.bell(note(c + [7, 11, 9, 14][beat]), t, .06); if (up > .3) play.keys(note(c + [4, 2, 7, 9][beat]), t + b / 2, .13); }
    else if (style === 'western') { [0, 4, 7, 4].forEach((n, j) => (j < 1 || beat !== 3) && play.pluck(note(c + n), t + j * b / 4, .42, 1.6)); if (beat === 0) play.pluck(note(c) - 12, t, .7, 1.8); const tune = [7, 11, 10, 9, 7, 8, 9, 4]; if (bar > 0 && beat % 2 === 0) play.whistle(note(tune[(i / 2) % 8]) + 12, t, b * 1.8); if (up > .5) play.drum(t, 60, .6); if (up > .5) play.drum(t + b * .5, 80, .3, .15); }
    else { play.keys(note([c, c + 4, c + 9, c + 7][beat]), t, .26); if (!beat) play.keys(note(c) - 12, t, .3); if (up > .35 && !beat) chord.forEach(n => play.bows(note(n), t, b * 4, .06 + .03 * up)); }
  }
  // the name of the film
  const home = [0, 2, 4, 7];
  if (style === 'horror') { [14, 15, 17].forEach(n => play.bows(note(n) + 12, last, 2.6, .09, 4000)); play.bows(note(0) - 12, last, 4, .3, 400); }
  else if (style === 'comedy') { home.forEach((n, i) => play.pluck(note(n), last + i * .07, .6, 1.2)); play.bell(note(14), last + .32, .2); }
  else if (style === 'western') { home.forEach((n, i) => play.pluck(note(n), last + i * .05, .6, 2.4)); play.whistle(note(11) + 12, last + .3, 2.4, .16); }
  else if (['war', 'epic', 'space'].includes(style)) home.forEach(n => { play.brass(note(n), last, 3, .17); play.bows(note(n) + 12, last, 3.4, .07, 2000); });
  else home.forEach((n, i) => { play.keys(note(n), last + i * .06, .35); play.bows(note(n), last, 3.2, .06); });
  return made;
}
