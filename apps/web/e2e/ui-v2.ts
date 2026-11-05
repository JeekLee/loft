import { fileURLToPath } from "node:url";
import { loadEnv } from "vite";

// Resolve exactly as the development-mode Vite servers do, then pass the value explicitly.
export const uiV2Flag = loadEnv("development", fileURLToPath(new URL("..", import.meta.url)), "VITE_").VITE_FEATURE_UI_V2 ?? "false";
