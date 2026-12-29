// 把填充轮廓的图标变细：整个图形向内收，再把收完的多边形拟合回曲线。造型不变，只有线宽变
import ClipperLib from 'clipper-lib'
import paper from 'paper/dist/paper-core.js'

paper.setup(new paper.Size(24, 24))
const SCALE = 1e5
/** 相邻两段转过这么多算尖角，拟合时断开，不会被磨圆 */
const CORNER = Math.PI / 6
/** 比这长的边一定是直线，原样保留（展平以后，圆弧上的边都比它短） */
const STRAIGHT = 0.35
/** 拟合曲线允许偏 0.02，paper 要的是平方 */
const FIT = 0.02 * 0.02
const FLAT = 0.0005

/** @param d 路径（24×24） @param inset 每边收多少；线宽减少它的两倍 */
export function thin(d, inset) {
  const shape = new paper.CompoundPath(d)
  shape.flatten(FLAT)
  const rings = shape.children.filter(p => p.segments.length > 2)
    .map(p => p.segments.map(s => ({ X: Math.round(s.point.x * SCALE), Y: Math.round(s.point.y * SCALE) })))
  shape.remove()
  const { ClipType, PolyType, PolyFillType, JoinType, EndType } = ClipperLib
  const clipper = new ClipperLib.Clipper()
  clipper.AddPaths(rings, PolyType.ptSubject, true)
  const merged = new ClipperLib.Paths()
  clipper.Execute(ClipType.ctUnion, merged, PolyFillType.pftNonZero, PolyFillType.pftNonZero)
  const offset = new ClipperLib.ClipperOffset(2, FLAT * SCALE)
  offset.AddPaths(merged, JoinType.jtRound, EndType.etClosedPolygon)
  const result = new ClipperLib.Paths()
  offset.Execute(result, -inset * SCALE)
  return result.filter(r => Math.abs(ClipperLib.Clipper.Area(r)) > 0.05 * SCALE * SCALE).map(smooth).join('')
}

const turn = (a, b, c) => {
  const t = Math.atan2(c.y - b.y, c.x - b.x) - Math.atan2(b.y - a.y, b.x - a.x)
  return Math.abs(Math.atan2(Math.sin(t), Math.cos(t)))
}

function smooth(ring) {
  const all = ring.map(p => ({ x: p.X / SCALE, y: p.Y / SCALE }))
  // 挨得太近的点方向不准，会误判成尖角
  const points = all.filter((p, i) => { const q = all[(i + 1) % all.length]; return Math.hypot(p.x - q.x, p.y - q.y) > 0.004 })
  const n = points.length
  const at = i => points[(i + n) % n]
  const long = i => Math.hypot(at(i).x - at(i + 1).x, at(i).y - at(i + 1).y) > STRAIGHT
  let corners = points.map((_, i) => i).filter(i => long(i) || long(i - 1) || turn(at(i - 1), at(i), at(i + 1)) > CORNER)
  // 圆：随便找两个对着的点断开
  if (corners.length === 0) corners = [0, n >> 1]
  let out = `M${at(corners[0]).x} ${at(corners[0]).y}`
  corners.forEach((from, k) => {
    const to = k + 1 < corners.length ? corners[k + 1] : corners[0] + n
    const piece = new paper.Path(Array.from({ length: to - from + 1 }, (_, i) => new paper.Point(at(from + i).x, at(from + i).y)))
    if (piece.segments.length > 2) piece.simplify(FIT)
    for (const c of piece.curves) {
      const [a, b, p, q] = [c.point1, c.point2, c.point1.add(c.handle1), c.point2.add(c.handle2)]
      const flat = new paper.Line(a, b, false)
      out += Math.max(flat.getDistance(p), flat.getDistance(q)) < 0.01 || a.getDistance(b) < 0.02 ? `L${b.x} ${b.y}` : `C${p.x} ${p.y} ${q.x} ${q.y} ${b.x} ${b.y}`
    }
    piece.remove()
  })
  return out + 'Z'
}
