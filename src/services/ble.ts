import { BUTTON, MISS, type SegmentId } from "../core/segments";

export const GRANBOARD_SERVICE = "442f1570-8a00-9a28-cbe1-e1d4212d53eb";

/** ASCII notification sent for each segment, indexed by SegmentId. */
const CODES: (string | null)[] = [
  "2.3@", "2.4@", "2.5@", "2.6@", "9.1@", "9.0@", "9.2@", "8.2@", "7.1@", "7.0@", "7.2@", "8.4@",
  "0.1@", "0.3@", "0.5@", "0.6@", "5.1@", "5.2@", "5.4@", "4.6@", "1.0@", "1.1@", "1.3@", "4.4@",
  "11.1@", "11.2@", "11.4@", "8.6@", "6.2@", "6.4@", "6.5@", "6.6@", "9.3@", "9.4@", "9.5@", "9.6@",
  "2.0@", "2.1@", "2.2@", "4.3@", "7.3@", "7.4@", "7.5@", "7.6@", "5.0@", "5.3@", "5.5@", "5.6@",
  "0.0@", "0.2@", "0.4@", "4.5@", "10.3@", "10.4@", "10.5@", "10.6@", "3.0@", "3.1@", "3.2@", "4.2@",
  "11.0@", "11.3@", "11.5@", "11.6@", "10.1@", "10.0@", "10.2@", "8.3@", "1.2@", "1.4@", "1.5@", "1.6@",
  "6.1@", "6.0@", "6.3@", "8.5@", "3.3@", "3.4@", "3.5@", "3.6@",
  "8.0@", "4.0@",
];
const BUTTON_CODE = "BTN@";

const BY_CODE = new Map<string, SegmentId>(CODES.flatMap((code, id) => (code ? [[code, id] as const] : [])));
BY_CODE.set(BUTTON_CODE, BUTTON);

/** Unrecognised notifications are treated as a miss, as the board reports them for the outer ring. */
export const decodeHit = (bytes: Uint8Array): SegmentId => BY_CODE.get(String.fromCharCode(...bytes)) ?? MISS;

export type LinkState = "unsupported" | "disconnected" | "connecting" | "connected" | "reconnecting";

const WARMUP_MS = 1500;
/** The same segment reported twice this quickly is one dart bouncing on the contacts. */
const DEBOUNCE_MS = 250;
const RETRY_DELAYS = [1000, 2000, 4000, 8000, 15000, 30000];

class BoardLink {
  state: LinkState = typeof navigator !== "undefined" && "bluetooth" in navigator ? "disconnected" : "unsupported";
  error = "";
  private device?: BluetoothDevice;
  private characteristic?: BluetoothRemoteGATTCharacteristic;
  private readyAt = 0;
  private lastHit = { id: -1, at: 0 };
  private retry = 0;
  private timer?: ReturnType<typeof setTimeout>;
  private stateListeners = new Set<() => void>();
  private hitListeners: ((id: SegmentId) => void)[] = [];

  subscribe(listener: () => void) {
    this.stateListeners.add(listener);
    return () => void this.stateListeners.delete(listener);
  }

  /** Only the most recent subscriber receives hits, so a dialog can take over the board. */
  onHit(listener: (id: SegmentId) => void) {
    this.hitListeners.push(listener);
    return () => {
      this.hitListeners = this.hitListeners.filter((l) => l !== listener);
    };
  }

  private set(state: LinkState, error = "") {
    this.state = state;
    this.error = error;
    this.stateListeners.forEach((l) => l());
  }

  /** Show the browser's device picker. Must be called from a tap. */
  async connect() {
    if (this.state === "unsupported") return;
    try {
      this.set("connecting");
      const device = await navigator.bluetooth.requestDevice({ filters: [{ services: [GRANBOARD_SERVICE] }] });
      await this.open(device);
    } catch (e) {
      const cancelled = e instanceof DOMException && e.name === "NotFoundError";
      this.set("disconnected", cancelled ? "" : String((e as Error).message ?? e));
    }
  }

  /** Reconnect to a previously approved board without a tap, where the browser allows it. */
  async autoConnect() {
    if (this.state !== "disconnected" || !navigator.bluetooth.getDevices) return;
    try {
      const device = (await navigator.bluetooth.getDevices()).find((d) => d.name?.toLowerCase().includes("gran"));
      if (!device) return;
      this.set("connecting");
      await this.open(device);
    } catch {
      this.set("disconnected");
    }
  }

  private async open(device: BluetoothDevice) {
    if (this.device !== device) {
      this.device?.removeEventListener("gattserverdisconnected", this.handleDrop);
      this.device = device;
      device.addEventListener("gattserverdisconnected", this.handleDrop);
    }
    const server = await device.gatt!.connect();
    const service = await server.getPrimaryService(GRANBOARD_SERVICE);
    const characteristic = (await service.getCharacteristics()).find((c) => c.properties.notify);
    if (!characteristic) throw new Error("This device has no dartboard notifications");
    this.characteristic?.removeEventListener("characteristicvaluechanged", this.handleValue);
    this.characteristic = characteristic;
    characteristic.addEventListener("characteristicvaluechanged", this.handleValue);
    await characteristic.startNotifications();
    this.readyAt = Date.now() + WARMUP_MS;
    this.retry = 0;
    this.set("connected");
  }

  disconnect() {
    clearTimeout(this.timer);
    this.device?.removeEventListener("gattserverdisconnected", this.handleDrop);
    this.characteristic?.removeEventListener("characteristicvaluechanged", this.handleValue);
    this.device?.gatt?.disconnect();
    this.device = this.characteristic = undefined;
    if (this.state !== "unsupported") this.set("disconnected");
  }

  private handleDrop = () => {
    this.set("reconnecting");
    this.scheduleRetry();
  };

  private scheduleRetry() {
    clearTimeout(this.timer);
    const delay = RETRY_DELAYS[this.retry];
    if (delay === undefined) return this.set("disconnected", "Lost the board. Tap to reconnect.");
    this.retry++;
    this.timer = setTimeout(async () => {
      if (!this.device) return;
      try {
        await this.open(this.device);
      } catch {
        this.scheduleRetry();
      }
    }, delay);
  }

  private handleValue = (event: Event) => {
    const value = (event.target as BluetoothRemoteGATTCharacteristic).value;
    const now = Date.now();
    if (!value || now < this.readyAt) return;
    const id = decodeHit(new Uint8Array(value.buffer, value.byteOffset, value.byteLength));
    if (id === this.lastHit.id && now - this.lastHit.at < DEBOUNCE_MS) return;
    this.lastHit = { id, at: now };
    this.hitListeners.at(-1)?.(id);
  };
}

export const board = new BoardLink();
