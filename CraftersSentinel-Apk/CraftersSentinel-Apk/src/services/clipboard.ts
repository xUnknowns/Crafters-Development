import { Clipboard } from "@capacitor/clipboard";

export async function copyText(value: string): Promise<boolean> {
  try {
    await Clipboard.write({ string: value });
    return true;
  } catch {
    try {
      await navigator.clipboard.writeText(value);
      return true;
    } catch {
      return false;
    }
  }
}
