import type { Settings } from "./store";

export type SoundName = "bull" | "double-bull" | "dart-miss" | "game-over" | "goat" | "horse" | "sifflet" | "victory";

let settings: Settings = { sound: true, voice: false, volume: 0.7 };
let audio: AudioContext | undefined;
const clips = new Map<SoundName, HTMLAudioElement>();

export function configureSound(next: Settings) {
  settings = next;
}

export function play(name: SoundName, times = 1) {
  if (!settings.sound) return;
  for (let i = 0; i < times; i++) {
    setTimeout(() => {
      let clip = clips.get(name);
      // Overlapping whistles need their own element.
      if (!clip || i > 0) {
        clip = new Audio(`./assets/songs/${name}.mp3`);
        clips.set(name, clip);
      }
      clip.volume = settings.volume;
      clip.currentTime = 0;
      void clip.play().catch(() => {});
    }, i * 180);
  }
}

/** Short synthesised click for ordinary hits, pitched by multiplier. */
export function blip(mult: number) {
  if (!settings.sound) return;
  try {
    audio ??= new AudioContext();
    void audio.resume();
    const now = audio.currentTime;
    for (let i = 0; i < Math.max(mult, 1); i++) {
      const osc = audio.createOscillator();
      const gain = audio.createGain();
      const start = now + i * 0.07;
      osc.type = "triangle";
      osc.frequency.value = 520 + i * 220;
      gain.gain.setValueAtTime(settings.volume * 0.35, start);
      gain.gain.exponentialRampToValueAtTime(0.001, start + 0.09);
      osc.connect(gain).connect(audio.destination);
      osc.start(start);
      osc.stop(start + 0.1);
    }
  } catch {
    // Audio is optional.
  }
}

export function say(text: string) {
  if (!settings.voice || !("speechSynthesis" in window)) return;
  speechSynthesis.cancel();
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.volume = settings.volume;
  speechSynthesis.speak(utterance);
}
