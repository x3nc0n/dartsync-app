import type { Settings } from "./store";

/** Times and lengths are in seconds. The pitch glides from `freq` to `to`. */
interface Note {
  freq: number;
  start: number;
  length: number;
  wave?: OscillatorType;
  gain?: number;
  to?: number;
  vibrato?: number;
}

const run = (freqs: number[], step: number, rest: Omit<Note, "freq" | "start">): Note[] =>
  freqs.map((freq, i) => ({ freq, start: i * step, ...rest }));

/** All effects are synthesised, so the app ships no audio files. The Android app plays the same notes. */
const EFFECTS = {
  bull: [
    { freq: 880, start: 0, length: 0.4, wave: "sine" },
    { freq: 1320, start: 0.02, length: 0.4, wave: "sine", gain: 0.3 },
  ],
  "double-bull": run([660, 880, 1320, 1760], 0.08, { length: 0.35, wave: "sine", gain: 0.4 }),
  miss: [{ freq: 200, start: 0, length: 0.25, wave: "square", gain: 0.2, to: 90 }],
  bust: [
    { freq: 150, start: 0, length: 0.22, wave: "sawtooth", gain: 0.35 },
    { freq: 110, start: 0.26, length: 0.45, wave: "sawtooth", gain: 0.35, to: 80 },
  ],
  "all-miss": [
    ...run([311, 294, 277], 0.32, { length: 0.3, wave: "sawtooth", gain: 0.3 }),
    { freq: 262, start: 0.96, length: 0.8, wave: "sawtooth", gain: 0.3, to: 247, vibrato: 6 },
  ],
  "all-triple": run([523, 659, 784, 1047, 784, 1047, 1319], 0.09, { length: 0.2, wave: "square", gain: 0.2 }),
  victory: [
    ...run([523, 523, 523, 698], 0.14, { length: 0.13, wave: "square", gain: 0.2 }),
    { freq: 880, start: 0.56, length: 0.9, wave: "square", gain: 0.2 },
    { freq: 440, start: 0.56, length: 0.9 },
    { freq: 523, start: 0.56, length: 0.9 },
  ],
  mark: [{ freq: 1900, start: 0, length: 0.14, wave: "sine", gain: 0.35, to: 2300, vibrato: 30 }],
} satisfies Record<string, Note[]>;

export type SoundName = keyof typeof EFFECTS;

let settings: Settings = { sound: true, voice: false, volume: 0.7 };
let audio: AudioContext | undefined;

export function configureSound(next: Settings) {
  settings = next;
}

function sound(notes: Note[], delay = 0) {
  try {
    audio ??= new AudioContext();
    void audio.resume();
    const now = audio.currentTime + delay;
    for (const { freq, start, length, wave = "triangle", gain = 0.5, to = freq, vibrato = 0 } of notes) {
      const from = now + start;
      const end = from + length;
      const peak = Math.max(gain * settings.volume, 0.0001);
      const osc = audio.createOscillator();
      const amp = audio.createGain();
      osc.type = wave;
      osc.frequency.setValueAtTime(freq, from);
      osc.frequency.linearRampToValueAtTime(to, end);
      // Short attack and an exponential tail avoid clicks.
      amp.gain.setValueAtTime(0, from);
      amp.gain.linearRampToValueAtTime(peak, from + 0.004);
      amp.gain.exponentialRampToValueAtTime(peak * 0.05, end - 0.01);
      amp.gain.linearRampToValueAtTime(0, end);
      osc.connect(amp).connect(audio.destination);
      if (vibrato) {
        const lfo = audio.createOscillator();
        const depth = audio.createGain();
        lfo.frequency.value = 6;
        depth.gain.value = vibrato;
        lfo.connect(depth).connect(osc.frequency);
        lfo.start(from);
        lfo.stop(end);
      }
      osc.start(from);
      osc.stop(end);
    }
  } catch {
    // Audio is optional.
  }
}

export function play(name: SoundName, times = 1) {
  if (!settings.sound) return;
  for (let i = 0; i < times; i++) sound(EFFECTS[name], i * 0.18);
}

/** Short click for ordinary hits, pitched and repeated by multiplier. */
export function blip(mult: number) {
  if (!settings.sound) return;
  sound(Array.from({ length: Math.max(mult, 1) }, (_, i) => ({ freq: 520 + i * 220, start: i * 0.07, length: 0.09, gain: 0.4 })));
}

export function say(text: string) {
  if (!settings.voice || !("speechSynthesis" in window)) return;
  speechSynthesis.cancel();
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.volume = settings.volume;
  speechSynthesis.speak(utterance);
}
