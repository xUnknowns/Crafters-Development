import { Capacitor } from "@capacitor/core";
import { Haptics, ImpactStyle } from "@capacitor/haptics";

function vibrate(pattern: number | number[]): void {
  try {
    if ("vibrate" in navigator) navigator.vibrate(pattern);
  } catch {
    // Vibration unsupported in this browser context.
  }
}

export function hapticTap(): void {
  if (Capacitor.isNativePlatform()) {
    void Haptics.impact({ style: ImpactStyle.Light }).catch(() => undefined);
    return;
  }
  vibrate(8);
}

export function hapticSuccess(): void {
  if (Capacitor.isNativePlatform()) {
    void Haptics.impact({ style: ImpactStyle.Medium }).catch(() => undefined);
    return;
  }
  vibrate([10, 40, 16]);
}

export function hapticWarning(): void {
  if (Capacitor.isNativePlatform()) {
    void Haptics.impact({ style: ImpactStyle.Heavy }).catch(() => undefined);
    return;
  }
  vibrate([24, 30, 24]);
}
