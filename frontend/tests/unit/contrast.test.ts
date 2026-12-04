// @vitest-environment node
import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

const css = readFileSync(
  new URL("../../src/app/globals.css", import.meta.url),
  "utf8",
);
const palettes = [
  ...css.matchAll(/:root(?:\[data-theme="dark"\])?\s*\{([^}]+)\}/g),
].map(([, body]) =>
  Object.fromEntries(
    [...body.matchAll(/--([a-z-]+):\s*(#[\da-f]{6})/gi)].map(
      ([, name, color]) => [name, color],
    ),
  ),
);

function luminance(color: string) {
  const rgb = [1, 3, 5].map((offset) => {
    const value = parseInt(color.slice(offset, offset + 2), 16) / 255;
    return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  });
  return rgb[0] * 0.2126 + rgb[1] * 0.7152 + rgb[2] * 0.0722;
}

it("meets the WCAG AA contrast ratios for the defined text and focus pairs", () => {
  expect(palettes).toHaveLength(2);
  const pairs = [
    ["text", "canvas", 4.5],
    ["text", "surface", 4.5],
    ["muted", "surface", 4.5],
    ["muted", "canvas", 4.5],
    ["on-brand", "brand", 4.5],
    ["brand", "canvas", 4.5],
    ["error", "surface", 4.5],
    ["focus", "surface", 3],
    ["focus", "canvas", 3],
  ] as const;
  for (const palette of palettes) {
    for (const [foreground, background, minimum] of pairs) {
      const a = luminance(palette[foreground]);
      const b = luminance(palette[background]);
      expect(
        (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
        `${foreground} on ${background}`,
      ).toBeGreaterThanOrEqual(minimum);
    }
  }
});
