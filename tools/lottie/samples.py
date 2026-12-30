"""生成 assets/lottie/ 里的示例动画（自己画的，没有版权问题）。业务动画由设计师导出，不用这个脚本。用法：python3 tools/lottie/samples.py"""
import json
import pathlib

OUT = pathlib.Path(__file__).resolve().parents[2] / 'assets/lottie'
FPS = 60
GREEN, BLUE, RED, WHITE = [0.13, 0.72, 0.42, 1], [0.24, 0.48, 0.98, 1], [0.96, 0.32, 0.34, 1], [1, 1, 1, 1]


def fixed(v):
    return {'a': 0, 'k': v}


def keys(*frames, ease=(0.2, 0, 0.2, 1)):
    """frames：(帧, 值)…；ease 是贝塞尔曲线的四个数"""
    out = []
    for i, (t, v) in enumerate(frames):
        v = v if isinstance(v, list) else [v]
        k = {'t': t, 's': v}
        if i < len(frames) - 1:
            k['o'] = {'x': [ease[0]] * len(v), 'y': [ease[1]] * len(v)}
            k['i'] = {'x': [ease[2]] * len(v), 'y': [ease[3]] * len(v)}
        out.append(k)
    return {'a': 1, 'k': out}


def circle(d):
    return {'ty': 'el', 'p': fixed([0, 0]), 's': fixed([d, d]), 'd': 1}


def path(points, closed, i=None, o=None):
    zero = [[0, 0]] * len(points)
    return {'ty': 'sh', 'ks': fixed({'c': closed, 'v': points, 'i': i or zero, 'o': o or zero})}


def fill(color):
    return {'ty': 'fl', 'c': fixed(color), 'o': fixed(100), 'r': 1}


def stroke(color, width):
    return {'ty': 'st', 'c': fixed(color), 'o': fixed(100), 'w': fixed(width), 'lc': 2, 'lj': 2}


def trim(start, end):
    return {'ty': 'tm', 's': start, 'e': end, 'o': fixed(0), 'm': 1}


def layer(index, total, items, scale=None, opacity=None, rotate=None, position=None, start=0):
    group = {'ty': 'gr', 'nm': 'g', 'it': items + [{'ty': 'tr', 'p': fixed([0, 0]), 'a': fixed([0, 0]), 's': fixed([100, 100]), 'r': fixed(0), 'o': fixed(100)}]}
    return {
        'ddd': 0, 'ind': index, 'ty': 4, 'nm': f'l{index}', 'sr': 1, 'ao': 0, 'ip': start, 'op': total, 'st': 0, 'bm': 0,
        'ks': {'o': opacity or fixed(100), 'r': rotate or fixed(0), 'p': position or fixed([100, 100, 0]), 'a': fixed([0, 0, 0]), 's': scale or fixed([100, 100, 100])},
        'shapes': [group],
    }


def write(name, total, layers):
    """layers 从上到下"""
    data = {'v': '5.7.4', 'fr': FPS, 'ip': 0, 'op': total, 'w': 200, 'h': 200, 'nm': name, 'ddd': 0, 'assets': [], 'layers': layers}
    (OUT / f'{name}.json').write_text(json.dumps(data, separators=(',', ':')) + '\n', encoding='utf-8')


def size(v):
    return [v, v, 100]


def success():
    n = 75
    ticks = [layer(i + 3, n, [path([[0, -80], [0, -94]], False), trim(keys((30, 0), (55, 100)), keys((24, 0), (45, 100))), stroke(GREEN, 6)],
                   rotate=fixed(i * 45), start=24) for i in range(8)]
    write('success', n, [
        layer(1, n, [path([[-28, 2], [-8, 22], [30, -20]], False), trim(fixed(0), keys((18, 0), (38, 100))), stroke(WHITE, 12)], start=18),
        layer(2, n, [circle(130), fill(GREEN)], scale=keys((0, size(0)), (16, size(112)), (26, size(100)))),
    ] + ticks)


def charging():
    n = 120
    bolt = [[8, -46], [-28, 8], [-4, 8], [-8, 46], [28, -10], [4, -10]]
    write('charging', n, [
        layer(1, n, [path(bolt, True), fill(GREEN)], scale=keys((0, size(92)), (60, size(108)), (120, size(92)), ease=(0.4, 0, 0.6, 1))),
        layer(2, n, [circle(150), trim(fixed(0), fixed(28)), stroke(GREEN, 9)], rotate=keys((0, 0), (120, 360), ease=(0.5, 0.5, 0.5, 0.5))),
        layer(3, n, [circle(150), stroke(GREEN, 9)], opacity=fixed(18)),
    ])


def locating():
    n = 90
    k = 15.5
    pin = path([[0, 34], [-28, -14], [0, -42], [28, -14]], True,
               i=[[14, -14], [0, 14], [-k, 0], [0, -k]], o=[[-14, -14], [0, -k], [k, 0], [0, 14]])
    ring = lambda index, at: layer(index, n, [circle(60), stroke(BLUE, 4)], start=at, position=fixed([100, 138, 0]),
                                   scale=keys((at, [0, 0, 100]), (at + 50, [220, 80, 100])), opacity=keys((at, 90), (at + 50, 0)))
    write('locating', n, [
        layer(1, n, [circle(20), fill(WHITE)], position=keys((0, [100, 86, 0]), (20, [100, 66, 0]), (40, [100, 86, 0]), (90, [100, 86, 0]), ease=(0.4, 0, 0.6, 1))),
        layer(2, n, [pin, fill(RED)], position=keys((0, [100, 100, 0]), (20, [100, 80, 0]), (40, [100, 100, 0]), (90, [100, 100, 0]), ease=(0.4, 0, 0.6, 1))),
        ring(3, 38), ring(4, 28),
    ])


if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    success(), charging(), locating()
    print('\n'.join(str(f) for f in sorted(OUT.glob('*.json'))))
