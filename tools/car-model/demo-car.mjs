// 把 Khronos 的示例车整理成符合「车模规范」（docs/guide/car-model-spec.md）的演示模型：
//   node demo-car.mjs <CarConcept.glb>   →  assets/scene3d/demo_car/{model.glb,model.json}
// 做的事：转成 Y 轴朝上、车头朝 +Z；去掉商标贴图；车漆按面展开到一张贴图；合并并减少三角形；加地面阴影。
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { Document, NodeIO } from '@gltf-transform/core'
import { ALL_EXTENSIONS, KHRMaterialsClearcoat, KHRMaterialsUnlit } from '@gltf-transform/extensions'
import { MeshoptSimplifier } from 'meshoptimizer'
import sharp from 'sharp'

const OUT = fileURLToPath(new URL('../../assets/scene3d/demo_car/', import.meta.url))
const input = process.argv[2]
if (!input) throw new Error('用法：node demo-car.mjs <CarConcept.glb>，下载地址见 assets/scene3d/demo_car/LICENSE.md')

const io = new NodeIO().registerExtensions(ALL_EXTENSIONS)
const source = await io.readBinary(new Uint8Array(readFileSync(input)))
await MeshoptSimplifier.ready
MeshoptSimplifier.useExperimentalFeatures = true // 减面时照顾法线，不开不能用

// ---- 1. 可开合的部件：原模型节点 → 规范里的名字；角度为打开时绕轴转多少度 ----
const HINGES = {
  BodyDoorLColor1: { name: 'door_l', axis: [0, 1, 0], open: -62 },
  BodyDoorRColor1: { name: 'door_r', axis: [0, 1, 0], open: 62 },
  BodyHood: { name: 'hood', axis: [1, 0, 0], open: 42 },
  BodyRearPanelsColor1: { name: 'trunk', axis: [1, 0, 0], open: -38 },
}
const PAINT = 'Paint 1 Carmine'
const PAINT_NODES = ['BodyRoofPanel'] // 原来是黑色饰板，这里也做成可以涂装的车漆

// ---- 2. 读出所有三角形，转成 Y 轴朝上（原模型 Z 朝上、车头朝 -Y） ----
const up = ([x, y, z]) => [x, z, -y]
const groups = new Map() // "转轴|材质|面" → 顶点
const pivots = {}
const kindOf = (material) => {
  const n = material.getName()
  if (n.startsWith('Paint 1')) return 'paint'
  if (n.startsWith('Paint 2')) return 'trim'
  if (n === 'Glass') return 'glass'
  if (n === 'Mirror') return 'chrome'
  if (n === 'Headlight') return 'headlight'
  if (n === 'Brakelight') return 'taillight'
  if (n === 'Signallight') return 'signal'
  if (n === 'Rim1' || n === 'Hardware') return 'metal'
  if (n === 'Rim2' || n === 'Disc') return 'chrome'
  if (n === 'Brake') return 'brake'
  if (n.startsWith('Tire')) return 'rubber'
  if (n.startsWith('Interior 3')) return 'leather'
  if (n.startsWith('Interior') || n === 'Floormat' || n === 'Panel Sides') return 'interior'
  return 'black'
}

function walk(node, hinge, offset) {
  const own = HINGES[node.getName()]
  const at = node.getParentNode() ? node.getTranslation().map((v, i) => v + offset[i]) : [0, 0, 0]
  if (own) {
    hinge = own.name
    pivots[hinge] = up(at)
  }
  const mesh = node.getMesh()
  for (const prim of mesh?.listPrimitives() ?? []) {
    const kind = PAINT_NODES.includes(node.getName()) ? 'paint' : kindOf(prim.getMaterial())
    const pos = prim.getAttribute('POSITION'), nor = prim.getAttribute('NORMAL'), ao = prim.getAttribute('TEXCOORD_1')
    const idx = prim.getIndices()
    for (let t = 0; t < idx.getCount(); t += 3) {
      const tri = [0, 1, 2].map((k) => {
        const i = idx.getScalar(t + k)
        const p = pos.getElement(i, []), uv = ao ? ao.getElement(i, []) : [0, 0]
        return { p: up(p.map((v, a) => v + at[a])), n: up(nor.getElement(i, [])), uv }
      })
      const face = kind === 'paint' ? faceOf(hinge, node.getName(), tri) : ''
      const key = `${hinge}|${kind}|${face}`
      if (!groups.has(key)) groups.set(key, [])
      groups.get(key).push(tri)
    }
  }
  for (const c of node.listChildren()) walk(c, hinge, at)
}

/** 这个三角形属于哪个可涂装的面 */
function faceOf(hinge, nodeName, tri) {
  if (hinge === 'door_l' || hinge === 'door_r' || hinge === 'hood') return hinge
  if (nodeName === 'BodyRoofPanel') return 'roof'
  return tri[0].p[0] + tri[1].p[0] + tri[2].p[0] > 0 ? 'side_l' : 'side_r'
}

/** 尾盖是一整块，分成顶、侧、后三个面。数值最大的面胜出，两个面相等的地方是平面，沿它切开三角形，边界才是干净的线 */
const TRUNK_FACES = [
  ['side', (p) => Math.abs(p[0])],
  ['trunk', (p) => 0.9 + (p[1] - 0.76) * 3],
  ['rear', (p) => 0.95 + (-1.98 - p[2]) * 1.2],
]
function splitTrunk() {
  const keys = ['side_l', 'side_r'].map((f) => `trunk|paint|${f}`)
  let tris = keys.flatMap((k) => groups.get(k))
  const lerp = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t)
  for (const [i, j] of [[0, 1], [1, 2], [0, 2]]) {
    const f = (v) => TRUNK_FACES[i][1](v.p) - TRUNK_FACES[j][1](v.p)
    tris = tris.flatMap((tri) => {
      const pos = [], neg = []
      tri.forEach((v, k) => {
        const w = tri[(k + 1) % 3], a = f(v), b = f(w)
        ;(a >= 0 ? pos : neg).push(v)
        if (a >= 0 !== b >= 0) {
          const t = a / (a - b), cut = { p: lerp(v.p, w.p, t), n: lerp(v.n, w.n, t), uv: lerp(v.uv, w.uv, t) }
          pos.push(cut)
          neg.push(cut)
        }
      })
      return [pos, neg].flatMap((poly) => poly.slice(2).map((_, k) => [poly[0], poly[k + 1], poly[k + 2]]))
    })
  }
  keys.forEach((k) => groups.set(k, []))
  for (const tri of tris) {
    const center = [0, 1, 2].map((a) => (tri[0].p[a] + tri[1].p[a] + tri[2].p[a]) / 3)
    let best = TRUNK_FACES.reduce((x, y) => (y[1](center) > x[1](center) ? y : x))[0]
    if (best === 'side') best = center[0] > 0 ? 'side_l' : 'side_r'
    const key = `trunk|paint|${best}`
    if (!groups.has(key)) groups.set(key, [])
    groups.get(key).push(tri)
  }
}
walk(source.getRoot().listScenes()[0].listChildren()[0], 'body', [0, 0, 0])
splitTrunk()

// ---- 3. 展开图：每个面在一张方形贴图里占一块，互不重叠；同比例，1 米在哪个面上都一样大 ----
const box = { min: [1e9, 1e9, 1e9], max: [-1e9, -1e9, -1e9] }
for (const tris of groups.values()) for (const t of tris) for (const v of t) for (let a = 0; a < 3; a++) {
  box.min[a] = Math.min(box.min[a], v.p[a])
  box.max[a] = Math.max(box.max[a], v.p[a])
}
const size = box.max.map((v, a) => v - box.min[a])
const smooth = (x, a, b) => { const t = Math.min(1, Math.max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t) }
const left = ({ p }) => [-p[2], -p[1]], right = ({ p }) => [p[2], -p[1]] // 站在车外看过去的方向，文字不会反
const top = ({ p }) => [p[0], p[2]]
const FACES = {
  // 引擎盖连着车头和翼子板：往下弯的部分把高度也算进去，图案不会被拉长
  hood: ({ p, n }) => [
    p[0] + Math.sign(p[0]) * smooth(Math.abs(n[0]), 0.45, 0.9) * Math.max(0, 0.72 - p[1]),
    p[2] + smooth(n[2], 0.3, 0.85) * Math.max(0, 0.5 - p[1]),
  ],
  roof: top, trunk: top, rear: ({ p }) => [-p[0], -p[1]],
  side_l: left, door_l: left, side_r: right, door_r: right,
}
const islands = {}
for (const [face, uv] of Object.entries(FACES)) {
  const r = [1e9, 1e9, -1e9, -1e9]
  for (const [key, tris] of groups) if (key.endsWith(`|paint|${face}`)) for (const t of tris) for (const v of t) {
    const [a, b] = uv(v)
    r[0] = Math.min(r[0], a); r[1] = Math.min(r[1], b); r[2] = Math.max(r[2], a); r[3] = Math.max(r[3], b)
  }
  islands[face] = { min: [r[0], r[1]], w: r[2] - r[0], h: r[3] - r[1] }
}
// 摆放：一行一行排，行内从左到右；各面之间留空，避免远看时颜色串到隔壁
const GAP = 0.05
const ROWS = [['side_l'], ['side_r'], ['hood', 'trunk'], ['rear', 'roof'], ['door_l', 'door_r']]
let y = GAP, widest = 0
for (const row of ROWS) {
  let x = GAP
  for (const face of row) { Object.assign(islands[face], { x, y }); x += islands[face].w + GAP }
  widest = Math.max(widest, x)
  y += Math.max(...row.map((f) => islands[f].h)) + GAP
}
const S = 1 / Math.max(widest, y)
const project = (face, v) => {
  const i = islands[face], [a, b] = FACES[face](v)
  return [(i.x + a - i.min[0]) * S, (i.y + b - i.min[1]) * S]
}

// ---- 4. 输出 ----
const doc = new Document()
doc.createBuffer()
const root = doc.createNode('car')
// 要声明默认场景，没声明时引擎可以什么都不画（glTF 规范）
doc.getRoot().setDefaultScene(doc.createScene('car').addChild(root))
const clearcoat = doc.createExtension(KHRMaterialsClearcoat)
const unlit = doc.createExtension(KHRMaterialsUnlit)

const aoSource = source.getRoot().listTextures().find((t) => t.getSize()?.[0] === 2048)
const ao = doc.createTexture('ao').setMimeType('image/jpeg')
  .setImage(await sharp(aoSource.getImage()).resize(1024, 1024).jpeg({ quality: 82 }).toBuffer())
// 车漆必须自带一张底图，运行时把它换成涂装贴图；没有底图的材质，两个引擎都没法在运行时加上
const white = doc.createTexture('livery').setMimeType('image/png')
  .setImage(await sharp({ create: { width: 4, height: 4, channels: 4, background: '#ffffff' } }).png().toBuffer())

const LOOK = {
  //          颜色（线性）            粗糙  金属  其他
  paint: [[1, 1, 1, 1], 0.38, 0.2],
  trim: [[0.022, 0.022, 0.024, 1], 0.32, 0],
  glass: [[0.012, 0.014, 0.016, 0.72], 0.02, 0],
  chrome: [[0.75, 0.75, 0.77, 1], 0.12, 1],
  metal: [[0.16, 0.165, 0.175, 1], 0.32, 1],
  black: [[0.02, 0.02, 0.021, 1], 0.6, 0],
  interior: [[0.035, 0.035, 0.037, 1], 0.75, 0],
  leather: [[0.16, 0.05, 0.022, 1], 0.6, 0],
  rubber: [[0.013, 0.013, 0.013, 1], 0.9, 0],
  brake: [[0.55, 0.02, 0.01, 1], 0.4, 0],
  headlight: [[0.9, 0.93, 1, 1], 0.3, 0],
  taillight: [[0.5, 0.004, 0.004, 1], 0.25, 0],
  signal: [[0.6, 0.18, 0.01, 1], 0.3, 0],
}
const materials = {}
for (const [name, [color, rough, metal]] of Object.entries(LOOK)) {
  const m = doc.createMaterial(name).setBaseColorFactor(color).setRoughnessFactor(rough).setMetallicFactor(metal)
  if (name === 'glass') m.setAlphaMode('BLEND').setDoubleSided(true)
  else if (name !== 'headlight') m.setDoubleSided(true)
  if (name === 'paint') {
    m.setBaseColorTexture(white).setExtension('KHR_materials_clearcoat', clearcoat.createClearcoat().setClearcoatFactor(1).setClearcoatRoughnessFactor(0.03))
  } else if (!['glass', 'trim', 'headlight', 'taillight', 'signal'].includes(name)) {
    m.setOcclusionTexture(ao)
  }
  if (name === 'headlight') m.setEmissiveFactor([0.9, 0.93, 1])
  if (name === 'taillight') m.setEmissiveFactor([0.35, 0, 0])
  materials[name] = m
}

// 每种材质保留多少三角形：车漆决定反光是否顺滑，尽量不动；看不清的地方多减
const KEEP = { paint: 0.7, trim: 0.5, glass: 0.6, black: 0.22, interior: 0.35, leather: 0.45, metal: 0.4, chrome: 0.3, rubber: 1, brake: 0.2 }
const nodes = { body: root }
for (const [src, h] of Object.entries(HINGES)) {
  if (!pivots[h.name]) throw new Error(`原模型里没有 ${src}`)
  nodes[h.name] = doc.createNode(h.name).setTranslation(pivots[h.name])
  root.addChild(nodes[h.name])
}

let triangles = 0
const faceNodes = {}
for (const [key, tris] of groups) {
  const [hinge, kind, face] = key.split('|')
  const pivot = pivots[hinge] ?? [0, 0, 0]
  const index = new Map(), P = [], N = [], T = [], I = []
  for (const tri of tris) for (const v of tri) {
    const uv = kind === 'paint' ? project(face, v) : v.uv
    const id = [...v.p, ...v.n, ...uv].map((x) => Math.round(x * 5000)).join()
    let i = index.get(id)
    if (i === undefined) {
      index.set(id, (i = P.length / 3))
      P.push(...v.p.map((x, a) => x - pivot[a]))
      N.push(...v.n)
      T.push(...uv)
    }
    I.push(i)
  }
  const target = Math.floor((I.length / 3) * (KEEP[kind] ?? 1)) * 3
  const [simple] = MeshoptSimplifier.simplifyWithAttributes(
    new Uint32Array(I), new Float32Array(P), 3, new Float32Array(N), 3, [0.6, 0.6, 0.6], null, target, kind === 'paint' ? 0.002 : 0.02,
  )
  // 去掉减面后不再用到的顶点
  const remap = new Map(), use = []
  const indices = Array.from(simple, (i) => {
    if (!remap.has(i)) { remap.set(i, use.length); use.push(i) }
    return remap.get(i)
  })
  triangles += indices.length / 3
  const pick = (src, n) => new Float32Array(use.flatMap((i) => src.slice(i * n, i * n + n)))
  const prim = doc.createPrimitive().setMaterial(materials[kind])
    .setIndices(doc.createAccessor().setType('SCALAR').setArray(use.length < 65536 ? new Uint16Array(indices) : new Uint32Array(indices)))
    .setAttribute('POSITION', doc.createAccessor().setType('VEC3').setArray(pick(P, 3)))
    .setAttribute('NORMAL', doc.createAccessor().setType('VEC3').setArray(pick(N, 3)))
  // 没有贴图的材质不带 UV，省体积
  if (kind === 'paint' || materials[kind].getOcclusionTexture()) prim.setAttribute('TEXCOORD_0', doc.createAccessor().setType('VEC2').setArray(pick(T, 2)))
  const name = kind === 'paint' ? `paint_${face}${hinge === 'body' || hinge === face ? '' : `_${hinge}`}` : `${hinge}_${kind}`
  if (kind === 'paint') (faceNodes[face] ??= []).push(name)
  nodes[hinge].addChild(doc.createNode(name).setMesh(doc.createMesh(name).addPrimitive(prim)))
}

// 地面阴影：把整车投到地面，模糊后存成一张带透明度的图
const SH = 256, PAD = 0.6
const w = size[0] + PAD * 2, l = size[2] + PAD * 2
const mask = new Uint8Array(SH * SH)
for (const tris of groups.values()) for (const [a, b, c] of tris) for (let k = 0; k <= 6; k++) for (let m = 0; m <= 6 - k; m++) {
  const u = k / 6, v = m / 6, q = [0, 2].map((i) => a.p[i] * (1 - u - v) + b.p[i] * u + c.p[i] * v)
  const px = Math.floor(((q[0] - box.min[0] + PAD) / w) * SH), pz = Math.floor(((q[1] - box.min[2] + PAD) / l) * SH)
  mask[pz * SH + px] = 235
}
const blurred = await sharp(mask, { raw: { width: SH, height: SH, channels: 1 } }).blur(9).toColourspace('b-w').raw().toBuffer()
const rgba = Buffer.alloc(SH * SH * 4)
for (let i = 0; i < SH * SH; i++) rgba[i * 4 + 3] = blurred[i]
const shadowTexture = doc.createTexture('shadow').setMimeType('image/png')
  .setImage(await sharp(rgba, { raw: { width: SH, height: SH, channels: 4 } }).png().toBuffer())
const shadowMaterial = doc.createMaterial('shadow').setBaseColorTexture(shadowTexture).setAlphaMode('BLEND').setExtension('KHR_materials_unlit', unlit.createUnlit())
const [x0, x1, z0, z1] = [box.min[0] - PAD, box.max[0] + PAD, box.min[2] - PAD, box.max[2] + PAD]
const ground = box.min[1] + 0.004
root.addChild(doc.createNode('shadow').setMesh(doc.createMesh('shadow').addPrimitive(doc.createPrimitive().setMaterial(shadowMaterial)
  .setIndices(doc.createAccessor().setType('SCALAR').setArray(new Uint16Array([0, 2, 1, 1, 2, 3])))
  .setAttribute('POSITION', doc.createAccessor().setType('VEC3').setArray(new Float32Array([x0, ground, z0, x1, ground, z0, x0, ground, z1, x1, ground, z1])))
  .setAttribute('NORMAL', doc.createAccessor().setType('VEC3').setArray(new Float32Array([0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0])))
  .setAttribute('TEXCOORD_0', doc.createAccessor().setType('VEC2').setArray(new Float32Array([0, 0, 1, 0, 0, 1, 1, 1]))))))

// ---- 5. 清单 ----
const round = (v) => Math.round(v * 10000) / 10000
const rectOf = (i) => [i.x, i.y, i.w, i.h].map((v) => round(v * S))
/**
 * 面 → 清单。rect 是图片摆放的范围；parts 是它在贴图里的落点：clip 之内才画，画之前先平移 shift。
 * 整侧由「侧围」和「车门」两块拼成，图案跨过门缝也是连续的。
 */
const panelOf = (id, faces) => {
  const main = islands[faces[0]]
  const parts = faces.map((f) => {
    const i = islands[f]
    return { clip: rectOf(i), shift: [i.x - i.min[0] - (main.x - main.min[0]), i.y - i.min[1] - (main.y - main.min[1])].map((v) => round(v * S)) }
  })
  const boxes = parts.map(({ clip: [x, y, w, h], shift: [dx, dy] }) => [x - dx, y - dy, x - dx + w, y - dy + h])
  const r = [0, 1, 2, 3].map((k) => Math[k < 2 ? 'min' : 'max'](...boxes.map((b) => b[k])))
  return { id, nodes: faceNodes[id], rect: [r[0], r[1], r[2] - r[0], r[3] - r[1]].map(round), parts }
}
const middle = (box.max[1] + box.min[1]) / 2
const manifest = {
  version: 1,
  bounds: { min: box.min.map(round), max: box.max.map(round) },
  target: [0, round(middle * 0.9), round((box.min[2] + box.max[2]) / 2)],
  paint: { material: 'paint', textureSize: 2048 },
  parts: Object.values(HINGES).map((h) => ({ id: h.name, node: h.name, axis: h.axis, open: h.open })),
  panels: [
    ...['hood', 'roof', 'trunk', 'rear', 'door_l', 'door_r'].map((id) => panelOf(id, [id])),
    panelOf('side_l', ['side_l', 'door_l']),
    panelOf('side_r', ['side_r', 'door_r']),
  ],
  anchors: [
    { id: 'door_l', position: [box.max[0] * 0.98, 0.72, -0.05] },
    { id: 'door_r', position: [box.min[0] * 0.98, 0.72, -0.05] },
    { id: 'hood', position: [0, 0.78, 1.75] },
    { id: 'trunk', position: [0, 0.98, -1.55] },
    { id: 'window_l', position: [0.78, 0.98, -0.45] },
    { id: 'window_r', position: [-0.78, 0.98, -0.45] },
    { id: 'cabin', position: [0, 1.16, 0.3] },
  ].map((a) => ({ ...a, position: a.position.map(round) })),
}
mkdirSync(OUT, { recursive: true })
const glb = await io.writeBinary(doc)
writeFileSync(OUT + 'model.glb', glb)
writeFileSync(OUT + 'model.json', JSON.stringify(manifest, null, 1) + '\n')
console.log(`三角形 ${triangles}，文件 ${(glb.length / 1e6).toFixed(2)} MB，尺寸 ${size.map(round)}`, pivots)
console.log(JSON.stringify(manifest.panels))
