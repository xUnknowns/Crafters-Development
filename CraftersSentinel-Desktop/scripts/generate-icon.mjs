// Renders the CraftersSentinel Desktop icon from vector primitives (no image deps).
// Output: assets/icon-source.png (1024px, input for `pnpm tauri icon`) and public/icon.png.
import { deflateSync } from 'node:zlib'
import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')

const PALETTE = {
  tileTop: [108, 240, 204],
  tileBottom: [47, 207, 164],
  shieldTop: [13, 23, 21],
  shieldBottom: [5, 10, 9],
  check: [112, 241, 207],
}

const SHIELD = { top: 0.2, shoulder: 0.5, bottom: 0.805, half: 0.25, corner: 0.085 }

const lerp = (a, b, t) => a + (b - a) * t
const mix = (a, b, t) => [lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)]

function insideRoundedSquare(x, y, radius) {
  const dx = Math.max(0, Math.abs(x - 0.5) - (0.5 - radius))
  const dy = Math.max(0, Math.abs(y - 0.5) - (0.5 - radius))
  return dx * dx + dy * dy <= radius * radius
}

function insideShield(x, y) {
  const { top, shoulder, bottom, half, corner } = SHIELD
  if (y < top || y > bottom) return false

  const dx = Math.abs(x - 0.5)
  if (dx > half) return false

  if (y <= shoulder) {
    const cornerStart = top + corner
    if (y < cornerStart && dx > half - corner) {
      const ox = dx - (half - corner)
      const oy = cornerStart - y
      return ox * ox + oy * oy <= corner * corner
    }
    return true
  }

  const t = (y - shoulder) / (bottom - shoulder)
  return dx <= half * Math.pow(1 - Math.pow(t, 1.6), 0.85)
}

function distanceToSegment(px, py, ax, ay, bx, by) {
  const vx = bx - ax
  const vy = by - ay
  const wx = px - ax
  const wy = py - ay
  const t = Math.max(0, Math.min(1, (wx * vx + wy * vy) / (vx * vx + vy * vy)))
  return Math.hypot(px - (ax + t * vx), py - (ay + t * vy))
}

function insideCheck(x, y) {
  const thickness = 0.029
  return (
    Math.min(
      distanceToSegment(x, y, 0.395, 0.5, 0.462, 0.568),
      distanceToSegment(x, y, 0.462, 0.568, 0.606, 0.418),
    ) <= thickness
  )
}

function render(size) {
  const rgba = Buffer.alloc(size * size * 4)
  const samples = 4
  const total = samples * samples

  for (let py = 0; py < size; py++) {
    for (let px = 0; px < size; px++) {
      let covered = 0
      let r = 0
      let g = 0
      let b = 0

      for (let sy = 0; sy < samples; sy++) {
        for (let sx = 0; sx < samples; sx++) {
          const x = (px + (sx + 0.5) / samples) / size
          const y = (py + (sy + 0.5) / samples) / size
          if (!insideRoundedSquare(x, y, 0.235)) continue

          let color
          if (insideShield(x, y)) {
            color = insideCheck(x, y)
              ? PALETTE.check
              : mix(PALETTE.shieldTop, PALETTE.shieldBottom, y)
          } else {
            color = mix(PALETTE.tileTop, PALETTE.tileBottom, (x + y) / 2)
          }

          covered += 1
          r += color[0]
          g += color[1]
          b += color[2]
        }
      }

      const offset = (py * size + px) * 4
      if (covered === 0) continue
      rgba[offset] = Math.round(r / covered)
      rgba[offset + 1] = Math.round(g / covered)
      rgba[offset + 2] = Math.round(b / covered)
      rgba[offset + 3] = Math.round((covered / total) * 255)
    }
  }

  return rgba
}

const CRC_TABLE = (() => {
  const table = new Uint32Array(256)
  for (let n = 0; n < 256; n++) {
    let c = n
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    table[n] = c >>> 0
  }
  return table
})()

function crc32(buffer) {
  let crc = 0xffffffff
  for (const byte of buffer) crc = CRC_TABLE[(crc ^ byte) & 0xff] ^ (crc >>> 8)
  return (crc ^ 0xffffffff) >>> 0
}

function pngChunk(type, data) {
  const length = Buffer.alloc(4)
  length.writeUInt32BE(data.length, 0)
  const typeBuffer = Buffer.from(type, 'ascii')
  const crc = Buffer.alloc(4)
  crc.writeUInt32BE(crc32(Buffer.concat([typeBuffer, data])), 0)
  return Buffer.concat([length, typeBuffer, data, crc])
}

function encodePng(width, height, rgba) {
  const stride = width * 4
  const raw = Buffer.alloc((stride + 1) * height)
  for (let y = 0; y < height; y++) {
    raw[y * (stride + 1)] = 0
    rgba.copy(raw, y * (stride + 1) + 1, y * stride, (y + 1) * stride)
  }

  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(width, 0)
  ihdr.writeUInt32BE(height, 4)
  ihdr[8] = 8
  ihdr[9] = 6

  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', deflateSync(raw, { level: 9 })),
    pngChunk('IEND', Buffer.alloc(0)),
  ])
}

function writePng(target, size) {
  const absolute = resolve(root, target)
  mkdirSync(dirname(absolute), { recursive: true })
  writeFileSync(absolute, encodePng(size, size, render(size)))
  console.log(`icon written: ${target} (${size}px)`)
}

writePng('assets/icon-source.png', 1024)
writePng('public/icon.png', 128)
