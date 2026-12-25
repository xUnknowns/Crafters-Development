import type { CapacitorConfig } from "@capacitor/cli";

const config: CapacitorConfig = {
  appId: "com.craftersdevelopment.sentinel",
  appName: "CraftersSentinel",
  webDir: "dist",
  server: {
    androidScheme: "https",
  },
  android: {
    backgroundColor: "#070a0f",
    // Keeps the WebView clear of the Android 15 system bars, which are
    // enforced edge-to-edge for targetSdk 35.
    adjustMarginsForEdgeToEdge: "auto",
  },
};

export default config;
