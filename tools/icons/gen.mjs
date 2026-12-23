// 由 icons.json 生成 shared-uikit 的 AppIcons.kt。用法见 docs/modules/icons.md：cd tools/icons && npm i && npm run gen
import { readFileSync, writeFileSync } from 'node:fs'
import svgpath from 'svgpath'

const spec = JSON.parse(readFileSync('icons.json', 'utf8'))
const OUT = '../../shared-uikit/src/commonMain/kotlin/com/carai/app/uikit/icons/AppIcons.kt'
const GRID = 24

// 归一化到 24×24，只留 M L C Q Z 绝对坐标：圆弧、相对坐标、简写都在这里展开，运行时解析保持简单
function normalize(d, box) {
  const p = svgpath(d).scale(GRID / box).abs().unarc().unshort()
  let x = 0, y = 0
  const out = []
  p.iterate((s, _i, cx, cy) => {
    x = cx; y = cy
    const f = (...n) => n.map(v => String(Math.round(v * 100) / 100)).join(' ')
    switch (s[0]) {
      case 'H': out.push('L' + f(s[1], y)); break
      case 'V': out.push('L' + f(x, s[1])); break
      case 'Z': case 'z': out.push('Z'); break
      case 'M': case 'L': case 'C': case 'Q': out.push(s[0] + f(...s.slice(1))); break
      default: throw new Error('未支持的指令 ' + s[0])
    }
  })
  return out.join('')
}
const paths = svg => [...svg.matchAll(/<path[^>]*\sd="([^"]+)"/g)].map(m => m[1]).filter(d => d !== 'M0 0h24v24H0z').join(' ')
const phosphor = (style, name) =>
  paths(readFileSync(`node_modules/@phosphor-icons/core/assets/${style}/${name}${style === 'fill' ? '-fill' : ''}.svg`, 'utf8'))

const lines = []
const groups = []
for (const [group, icons] of Object.entries(spec)) {
  if (typeof icons === 'string') continue
  lines.push('', `    // ---- ${group} ----`)
  for (const [name, src] of Object.entries(icons)) {
    const value = src.slice(2)
    let args
    if (src.startsWith('p:')) args = `"${normalize(phosphor('regular', value), 256)}", "${normalize(phosphor('fill', value), 256)}"`
    else if (src.startsWith('t:')) args = `"${normalize(paths(readFileSync(`node_modules/@tabler/icons/icons/outline/${value}.svg`, 'utf8')), 24)}", stroke = true`
    else args = `"${normalize(value, 24)}", stroke = true`
    lines.push(`    val ${name} = IconData("${name.toLowerCase()}", ${args})`)
  }
  groups.push(`        "${group}" to listOf(${Object.keys(icons).join(', ')}),`)
}

writeFileSync(OUT, `package com.carai.app.uikit.icons

/*
 * 自动生成，不要手改：改 tools/icons/icons.json 后运行 cd tools/icons && npm run gen。
 * 图形来自 Phosphor Icons（MIT）与 Tabler Icons（MIT），少量车控图标自绘；许可见 tools/icons/LICENSES.md。
 */

/** 全部图标（24×24 网格，视觉大小统一）。用法：\`AppIcon(AppIcons.LOCK, size = 24.dp)\`，选中态 \`filled = true\` */
object AppIcons {${lines.join('\n').replace(/^\n/, '\n')}

    /** 按分类列出（工具箱图标页用） */
    val groups: List<Pair<String, List<IconData>>> by lazy { listOf(
${groups.join('\n')}
    ) }

    private val byName: Map<String, IconData> by lazy { groups.flatMap { it.second }.associateBy { it.name } }

    /** 服务端下发的图标 key（常量名小写，如 "charge"）→ 图标；不认识的 key 返回 [GRID]，老版本 App 遇到新入口不会空白 */
    fun of(key: String): IconData = byName[key.lowercase()] ?: GRID
}
`)
console.log('ok', groups.length, 'groups')
