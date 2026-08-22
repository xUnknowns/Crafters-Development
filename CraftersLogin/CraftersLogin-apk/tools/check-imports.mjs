import fs from "node:fs";
import path from "node:path";

const root = process.cwd();
const packageJson = JSON.parse(fs.readFileSync(path.join(root, "package.json"), "utf8"));
const declared = new Set([
  ...Object.keys(packageJson.dependencies || {}),
  ...Object.keys(packageJson.devDependencies || {}),
]);

const sourceFiles = [];
function walk(directory) {
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    if (["node_modules", ".git", "dist", "android"].includes(entry.name)) continue;
    const full = path.join(directory, entry.name);
    if (entry.isDirectory()) walk(full);
    else if (/\.(js|jsx|mjs|ts|tsx)$/.test(entry.name)) sourceFiles.push(full);
  }
}
walk(path.join(root, "src"));

const missingInternal = [];
const missingPackages = [];
const importPattern = /(?:import|export)\s+(?:[\s\S]*?\s+from\s+)?["']([^"']+)["']|import\s*\(\s*["']([^"']+)["']\s*\)/g;
const candidates = ["", ".js", ".jsx", ".mjs", ".ts", ".tsx", "/index.js", "/index.jsx", "/index.ts", "/index.tsx"];

function resolveInternal(specifier, file) {
  const base = specifier.startsWith("@/")
    ? path.join(root, "src", specifier.slice(2))
    : path.resolve(path.dirname(file), specifier);
  return candidates.some((suffix) => fs.existsSync(base + suffix));
}

for (const file of sourceFiles) {
  const text = fs.readFileSync(file, "utf8");
  for (const match of text.matchAll(importPattern)) {
    const specifier = match[1] || match[2];
    if (!specifier) continue;
    if (specifier.startsWith("@/") || specifier.startsWith("./") || specifier.startsWith("../")) {
      if (!resolveInternal(specifier, file)) missingInternal.push(`${path.relative(root, file)} -> ${specifier}`);
    } else {
      const packageName = specifier.startsWith("@") ? specifier.split("/").slice(0, 2).join("/") : specifier.split("/")[0];
      if (!declared.has(packageName) && !specifier.startsWith("node:")) {
        missingPackages.push(`${path.relative(root, file)} -> ${specifier} (package ${packageName})`);
      }
    }
  }
}

if (missingInternal.length || missingPackages.length) {
  if (missingInternal.length) console.error("Missing internal imports:\n" + missingInternal.join("\n"));
  if (missingPackages.length) console.error("Undeclared external packages:\n" + missingPackages.join("\n"));
  process.exit(1);
}
console.log(`Import check passed for ${sourceFiles.length} source files.`);
