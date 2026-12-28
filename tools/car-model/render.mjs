// 在电脑上渲染车模出图，不用装 App：检查美术给的模型、预览涂装设计。用法见 docs/guide/car-model-spec.md
//   node render.mjs <Filament Linux 发布包目录> <场景.json> <输出.png>
// 场景.json：{ "model": "demo_car", "env": "studio", "background": "skybox" | "transparent" | "#101418", "size": [1200, 800],
//   "yaw": 35, "pitch": 12, "distance": 7, "open": ["door_l"], "color": "#C1121F",
//   "layers": [{ "panel": "door_l", "image": "a.png", "x": 0.5, "y": 0.5, "scale": 1, "rotation": 0 }] }
import { execFileSync } from 'node:child_process'
import { existsSync, mkdtempSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import sharp from 'sharp'

const [filament, sceneFile, output] = process.argv.slice(2)
if (!output) throw new Error('用法：node render.mjs <filament 目录> <场景.json> <输出.png>')
const root = fileURLToPath(new URL('../../', import.meta.url))
const scene = JSON.parse(readFileSync(sceneFile, 'utf8'))
const model = resolve(root, 'assets/scene3d', scene.model ?? 'demo_car'), env = resolve(root, 'assets/scene3d/env', scene.env ?? 'studio')
const manifest = JSON.parse(readFileSync(join(model, 'model.json'), 'utf8')), light = JSON.parse(readFileSync(join(env, 'env.json'), 'utf8'))
const tmp = mkdtempSync(join(tmpdir(), 'car-render-'))

/** 编译一次，源码没变就复用 */
function build() {
  const sources = ['tools/car-model/preview/main.cpp', 'iosApp/iosApp/Scene3D/Scene3DCore.cpp', 'iosApp/iosApp/Scene3D/Scene3DCore.h'].map((f) => join(root, f))
  const binary = join(root, 'build/car-model-preview')
  if (existsSync(binary) && sources.every((f) => statSync(f).mtimeMs < statSync(binary).mtimeMs)) return binary
  const libs = join(resolve(filament), 'lib/x86_64')
  const skip = /matdbg|viewer|civetweb|matp|filamat|imagediff|imageio|filameshio|refilter|libgltfio\.a/
  execFileSync('mkdir', ['-p', dirname(binary)])
  execFileSync('clang++', ['-std=c++20', '-stdlib=libc++', '-O1', `-I${resolve(filament)}/include`, `-I${root}iosApp/iosApp/Scene3D`, sources[0], sources[1], '-o', binary,
    '-Wl,--start-group', ...readdirSync(libs).filter((f) => f.endsWith('.a') && !skip.test(f)).map((f) => join(libs, f)), '-Wl,--end-group', '-lpthread', '-ldl', '-lm', '-lX11'], { stdio: 'inherit' })
  return binary
}

/** 与共享层 LiveryDesign 相同的算法：图片以「刚好盖满这个面」为 1 倍，再缩放、移动、旋转，超出这个面的裁掉 */
async function livery() {
  const size = manifest.paint.textureSize
  const canvas = []
  for (const layer of scene.layers ?? []) {
    const panel = manifest.panels.find((p) => p.id === layer.panel), [px, py, pw, ph] = panel.rect
    const file = resolve(dirname(sceneFile), layer.image), info = await sharp(file).metadata()
    const fit = Math.max((pw * size) / info.width, (ph * size) / info.height) * (layer.scale ?? 1)
    const scaled = await sharp(file).resize(Math.round(info.width * fit), Math.round(info.height * fit)).ensureAlpha().toBuffer()
    const image = await sharp(scaled).rotate(layer.rotation ?? 0, { background: '#00000000' }).png().toBuffer({ resolveWithObject: true })
    for (const { clip, shift } of panel.parts) {
      const [cx, cy, cw, ch] = clip.map((v) => Math.round(v * size))
      const left = Math.round((px + pw * (layer.x ?? 0.5) + shift[0]) * size - image.info.width / 2)
      const top = Math.round((py + ph * (layer.y ?? 0.5) + shift[1]) * size - image.info.height / 2)
      const x0 = Math.max(cx, left), y0 = Math.max(cy, top)
      const x1 = Math.min(cx + cw, left + image.info.width), y1 = Math.min(cy + ch, top + image.info.height)
      if (x1 <= x0 || y1 <= y0) continue
      canvas.push({ input: await sharp(image.data).extract({ left: x0 - left, top: y0 - top, width: x1 - x0, height: y1 - y0 }).toBuffer(), left: x0, top: y0 })
    }
  }
  const sheet = sharp({ create: { width: size, height: size, channels: 4, background: scene.color ?? '#C1121F' } }).composite(canvas)
  writeFileSync(join(tmp, 'livery.rgba'), await sharp(await sheet.png().toBuffer()).raw().toBuffer())
}

await livery()
const [width, height] = scene.size ?? [1200, 800]
const linear = (hex) => [1, 3, 5].map((i) => (parseInt(hex.slice(i, i + 2), 16) / 255) ** 2.2).join(' ')
const background = scene.background ?? 'skybox'
const commands = [
  `size ${width} ${height}`,
  `model ${model}/model.glb`,
  `env ${env} ${light.intensity} ${light.sun.direction} ${light.sun.color} ${light.sun.intensity}`,
  `background ${background.startsWith('#') ? `color ${linear(background)}` : background}`,
  `texture ${manifest.paint.material} ${manifest.paint.textureSize} ${tmp}/livery.rgba`,
  `camera ${scene.yaw ?? 35} ${scene.pitch ?? 12} ${scene.distance ?? 7} ${manifest.target.join(' ')}`,
  ...(scene.open ?? []).map((id) => manifest.parts.find((p) => p.id === id)).map((p) => `rotate ${p.node} ${p.axis.join(' ')} ${p.open}`),
  `shot ${tmp}/out.rgba`,
  ...(scene.pick ? [`pick ${scene.pick.join(' ')}`] : []),
  ...manifest.anchors.map((a) => `project ${a.position.join(' ')}`),
]
const log = execFileSync('xvfb-run', ['-a', '-s', '-screen 0 1280x1024x24', build()], { input: commands.join('\n') + '\n', stdio: ['pipe', 'pipe', 'ignore'] }).toString()
await sharp(readFileSync(join(tmp, 'out.rgba')), { raw: { width, height, channels: 4 } }).png().toFile(output)
console.log(log.trim())
rmSync(tmp, { recursive: true })
