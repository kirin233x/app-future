// 生成场景（环境光 + 天空盒）：node environments.mjs <cmgen 路径> <公路全景.hdr>  →  assets/scene3d/env/*
// cmgen 在 Filament 官方发布包的 bin 目录里，版本要与宿主用的 Filament 一致（docs/DEPENDENCIES.md）。
// 影棚、明亮影棚、夜景由下面的代码画出来；公路来自 HDRI Haven（CC0），下载地址见 assets/scene3d/env/LICENSE.md。
import { execFileSync } from 'node:child_process'
import { cpSync, mkdirSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'

const [cmgen, road] = process.argv.slice(2)
if (!road) throw new Error('用法：node environments.mjs <cmgen> <road.hdr>')
const OUT = fileURLToPath(new URL('../../assets/scene3d/env/', import.meta.url))
const TMP = mkdtempSync(join(tmpdir(), 'carai-env-'))

/** 灯箱：方位角、仰角（度）、宽、高（度）、颜色；边缘柔和，反光才不会像贴纸 */
const panel = (yaw, pitch, w, h, color) => (y, p) => {
  const dy = Math.abs(((y - yaw + 540) % 360) - 180), dp = Math.abs(p - pitch)
  const edge = (d, half) => Math.min(1, Math.max(0, (half - d) / 5 + 0.5))
  const k = edge(dy, w / 2) * edge(dp, h / 2)
  return color.map((c) => c * k)
}
const mix = (a, b, t) => a.map((v, i) => v + (b[i] - v) * Math.min(1, Math.max(0, t)))
const SCENES = {
  studio: {
    base: (p) => (p < 0 ? mix([0.62, 0.63, 0.65], [0.34, 0.35, 0.37], -p / 60) : mix([0.62, 0.63, 0.65], [0.3, 0.31, 0.33], p / 70)),
    lights: [panel(90, 38, 90, 22, [5, 5, 5]), panel(270, 38, 90, 22, [5, 5, 5]), panel(0, 78, 360, 22, [6, 6, 6]), panel(0, 18, 40, 10, [3, 3, 3.1]), panel(180, 20, 50, 10, [2, 2, 2.1])],
    info: { intensity: 26000, sun: { direction: [-0.35, -1, -0.25], color: [1, 1, 1], intensity: 26000 } },
  },
  night: {
    base: (p) => (p < 0 ? [0.012, 0.014, 0.022] : mix([0.05, 0.055, 0.1], [0.006, 0.008, 0.02], p / 45)),
    lights: [panel(75, 20, 70, 5, [0.6, 2.6, 6]), panel(285, 20, 70, 5, [5, 0.7, 3.6]), panel(0, 62, 120, 7, [4, 4.2, 5]), panel(180, 62, 120, 7, [3.4, 3.6, 5]), panel(180, 12, 60, 4, [5, 1.6, 0.4])],
    info: { intensity: 62000, sun: { direction: [0.2, -1, 0.3], color: [0.75, 0.82, 1], intensity: 16000 } },
  },
  road: { file: road, info: { intensity: 78000, sun: { direction: [-0.4, -0.8, -0.5], color: [1, 0.96, 0.9], intensity: 50000 } } },
}

// 看得见的背景和照亮车的灯光分开（sky）：背景上要放文字，不能有灯箱和明显的地平线，车漆上的反光照旧
const dusk = (p) => mix([0.03, 0.034, 0.07], [0.006, 0.007, 0.012], Math.abs(p - 12) / 45)
SCENES.night.sky = { base: dusk, lights: [] }
// 明亮影棚：灯光和影棚一样，背景接近浅色页面的底色
SCENES.bright = { ...SCENES.studio, sky: { base: (p) => (p < 0 ? mix([4.2, 4.35, 4.7], [2.2, 2.3, 2.5], -p / 50) : [4.2, 4.35, 4.7]), lights: [] } }

/** Radiance .hdr，不压缩 */
function hdr(scene, w = 1024, h = 512) {
  const data = Buffer.alloc(w * h * 4)
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const p = 90 - ((y + 0.5) / h) * 180, yaw = ((x + 0.5) / w) * 360
    const c = [...scene.base(p)]
    for (const light of scene.lights) light(yaw, p).forEach((v, i) => (c[i] += v))
    const max = Math.max(...c), e = Math.ceil(Math.log2(Math.max(max, 1e-6)) + 1e-9), f = 256 / 2 ** e
    data.set([...c.map((v) => Math.min(255, Math.floor(v * f))), e + 128], (y * w + x) * 4)
  }
  return Buffer.concat([Buffer.from(`#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y ${h} +X ${w}\n`), data])
}

for (const [name, scene] of Object.entries(SCENES)) {
  const src = join(TMP, `${name}.hdr`)
  writeFileSync(src, scene.file ? readFileSync(scene.file) : hdr(scene))
  const out = join(OUT, name)
  mkdirSync(out, { recursive: true })
  const run = (size, file = src) => {
    const dir = join(TMP, `${size}${file === src ? '' : '-sky'}`, name) // cmgen 用目录名给输出文件命名
    mkdirSync(dir, { recursive: true })
    execFileSync(cmgen, ['--quiet', '--format=ktx', `--size=${size}`, `--deploy=${dir}`, file])
    return dir
  }
  const light = run(128)
  cpSync(join(light, `${name}_ibl.ktx`), join(out, 'ibl.ktx'))
  // 背景只要虚化的氛围，照片大一点
  let sky = scene.file ? run(256) : light
  if (scene.sky) {
    const file = join(TMP, `${name}-sky.hdr`)
    writeFileSync(file, hdr(scene.sky))
    sky = run(128, file)
  }
  cpSync(join(sky, `${name}_skybox.ktx`), join(out, 'skybox.ktx'))
  const sh = readFileSync(join(scene.sky ? light : sky, 'sh.txt'), 'utf8').split('\n').filter(Boolean)
    .map((line) => line.match(/\((.*?)\)/)[1].split(',').map(Number))
  writeFileSync(join(out, 'env.json'), JSON.stringify({ ...scene.info, sh }) + '\n')
}
