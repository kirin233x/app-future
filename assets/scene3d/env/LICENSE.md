# 场景

| 目录 | 来源 | 许可 |
|---|---|---|
| `studio` 影棚、`bright` 明亮影棚（灯光同影棚，背景接近浅色页面底色）、`night` 夜景 | `tools/car-model/environments.mjs` 生成 | 自有 |
| `road` 公路 | [Flower Road](https://polyhaven.com/a/flower_road)，HDRI Haven（现 Poly Haven） | CC0，不用署名 |

每个目录三个文件：`ibl.ktx` 环境光、`skybox.ktx` 天空盒、`env.json` 亮度、主光和环境光系数。重新生成：下载 [flower_road_no_sun_2k.hdr](https://raw.githubusercontent.com/google/filament/v1.72.0/third_party/environments/flower_road_no_sun_2k.hdr) 和 [Filament 1.72.0 的 Linux 或 Mac 发布包](https://github.com/google/filament/releases/tag/v1.72.0)，在 `tools/car-model` 执行 `npm i && npm run env -- <cmgen 路径> <hdr 文件>`。
