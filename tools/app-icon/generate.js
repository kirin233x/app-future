// 生成三端 App 图标、启动图、通知图标。改图形或颜色只改这个文件，再运行：
//   node tools/app-icon/generate.js          （需要 playwright + chromium；预览图写到 tools/app-icon/preview.png）
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const root = path.join(__dirname, '../..');

// ---- 图形：低趴的车头，挡风玻璃里一颗星（车里有 AI）。画布 1024 ----
const BODY = 'M236 592 C236 556 262 536 296 528 L352 394 C370 348 404 324 454 320 Q512 316 570 320 C620 324 654 348 672 394 L728 528 C762 536 788 556 788 592 V694 C788 716 772 730 752 730 H728 C708 730 694 716 694 698 V684 H330 V698 C330 716 316 730 296 730 H272 C252 730 236 716 236 694Z';
const GLASS = 'M368 520 L412 408 C420 388 436 376 458 374 Q512 370 566 374 C588 376 604 388 612 408 L656 520 Q512 504 368 520Z';
const LAMPS = 'M286 588 L400 606 Q412 608 406 620 Q396 636 372 634 L316 628 Q286 624 286 600Z M738 588 L624 606 Q612 608 618 620 Q628 636 652 634 L708 628 Q738 624 738 600Z';
const star = (x, y, r) => { const q = r * 0.14, m = r * 0.32; return `M${x} ${y - r} C${x + q} ${y - m} ${x + m} ${y - q} ${x + r} ${y} C${x + m} ${y + q} ${x + q} ${y + m} ${x} ${y + r} C${x - q} ${y + m} ${x - m} ${y + q} ${x - r} ${y} C${x - m} ${y - q} ${x - q} ${y - m} ${x} ${y - r}Z`; };
const STAR = star(512, 446, 72);

const defs = `<defs>
<linearGradient id="bg" x1=".1" y1="0" x2=".9" y2="1"><stop offset="0" stop-color="#5B9BFF"/><stop offset=".5" stop-color="#2C62F6"/><stop offset="1" stop-color="#1733B8"/></linearGradient>
<linearGradient id="bgDark" x1=".1" y1="0" x2=".9" y2="1"><stop offset="0" stop-color="#22304F"/><stop offset="1" stop-color="#0B101C"/></linearGradient>
<radialGradient id="glow" cx=".72" cy=".18" r=".75"><stop offset="0" stop-color="#7FE3FF" stop-opacity=".7"/><stop offset="1" stop-color="#7FE3FF" stop-opacity="0"/></radialGradient>
<linearGradient id="white" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff"/><stop offset="1" stop-color="#D3E2FF"/></linearGradient>
<linearGradient id="blue" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5B9BFF"/><stop offset="1" stop-color="#2352E8"/></linearGradient>
<linearGradient id="spark" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fff"/><stop offset="1" stop-color="#9DEFFF"/></linearGradient>
</defs>`;
/** 图形。lamp 为 null 时车灯镂空（单色图标） */
const glyph = (body, spark, scale) => `<g transform="translate(512 512) scale(${scale}) translate(-512 -523)">
<path fill-rule="evenodd" fill="${body}" d="${BODY} ${GLASS} ${LAMPS}"/><path fill="${spark}" d="${STAR}"/></g>`;
const svg = (inner, size) => `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 1024 1024">${defs}${inner}</svg>`;
const rect = (fill, r = 0) => `<rect width="1024" height="1024" rx="${r}" fill="url(#${fill})"/>` + (fill === 'bg' ? `<rect width="1024" height="1024" rx="${r}" fill="url(#glow)"/>` : '');

const FULL = 1.16;       // 直接成品图标里图形的放大倍率
const LAYER = 0.8;       // 分层图标：系统会放大裁剪，图形要留在中间安全区
const color = (bg, r) => rect(bg, r) + glyph('url(#white)', 'url(#spark)', FULL);

const files = [];
const add = (p, inner, size, opaque = false) => files.push({ p, inner, size, opaque });

// ---- Android ----
const res = 'androidApp/src/main/res';
for (const [d, k] of [['mdpi', 1], ['hdpi', 1.5], ['xhdpi', 2], ['xxhdpi', 3], ['xxxhdpi', 4]]) {
  add(`${res}/mipmap-${d}/ic_launcher.png`, color('bg', 230), 48 * k);
  add(`${res}/mipmap-${d}/ic_launcher_background.png`, rect('bg'), 108 * k, true);
  add(`${res}/mipmap-${d}/ic_launcher_foreground.png`, glyph('url(#white)', 'url(#spark)', LAYER), 108 * k);
  add(`${res}/mipmap-${d}/ic_launcher_monochrome.png`, glyph('#fff', '#fff', LAYER), 108 * k);
  add(`${res}/drawable-${d}/ic_stat_notify.png`, glyph('#fff', '#fff', 1.7), 24 * k);
}
add(`${res}/drawable-nodpi/splash_logo.png`, glyph('url(#blue)', '#2C62F6', 0.95), 576);
// ---- iOS ----
const xc = 'iosApp/iosApp/Assets.xcassets';
add(`${xc}/AppIcon.appiconset/icon.png`, color('bg'), 1024, true);
add(`${xc}/AppIcon.appiconset/icon_dark.png`, color('bgDark'), 1024, true);
add(`${xc}/AppIcon.appiconset/icon_tinted.png`, `<rect width="1024" height="1024" fill="#000"/>` + glyph('url(#white)', '#fff', FULL), 1024, true);
add(`${xc}/LaunchLogo.imageset/logo.png`, glyph('url(#blue)', '#2C62F6', 1.5), 360);
// ---- 鸿蒙 ----
for (const dir of ['ohosApp/AppScope/resources/base/media', 'ohosApp/entry/src/main/resources/base/media']) {
  add(`${dir}/icon_background.png`, rect('bg'), 1024, true);
  add(`${dir}/icon_foreground.png`, glyph('url(#white)', 'url(#spark)', LAYER), 1024);
}
add('ohosApp/entry/src/main/resources/base/media/start_icon.png', glyph('url(#blue)', '#2C62F6', 1.5), 288);

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage();
  for (const f of files) {
    const out = path.join(root, f.p);
    fs.mkdirSync(path.dirname(out), { recursive: true });
    await page.setViewportSize({ width: f.size, height: f.size });
    await page.setContent(`<body style="margin:0">${svg(f.inner, f.size)}</body>`);
    await page.screenshot({ path: out, omitBackground: !f.opaque });
  }
  // 预览：成品、圆形裁剪、深色、单色、启动图、小尺寸
  const cell = (inner, r, bg = 'none', s = 200) => `<div style="width:${s}px;height:${s}px;border-radius:${r};overflow:hidden;background:${bg}">${svg(inner, s)}</div>`;
  const zoom = (g) => `<g transform="translate(512 512) scale(1.5) translate(-512 -512)">${g}</g>`;
  await page.setViewportSize({ width: 1420, height: 520 });
  await page.setContent(`<body style="margin:0;padding:30px;background:#E9ECF2;display:flex;gap:26px;flex-wrap:wrap;align-items:center">
    ${cell(color('bg'), '46px')}${cell(rect('bg') + zoom(glyph('url(#white)', 'url(#spark)', LAYER)), '50%')}${cell(color('bgDark'), '46px')}
    ${cell('<rect width="1024" height="1024" fill="#C9D9F5"/>' + zoom(glyph('#1B3A7A', '#1B3A7A', LAYER)), '50%')}
    ${cell(glyph('url(#blue)', '#2C62F6', 0.95), '0', '#fff')}${cell(glyph('url(#blue)', '#2C62F6', 0.95), '0', '#0F1115')}
    ${cell(color('bg'), '14px', 'none', 60)}${cell(color('bg'), '9px', 'none', 40)}${cell(color('bg'), '6px', 'none', 29)}${cell(glyph('#fff', '#fff', 1.7), '0', '#444', 24)}${cell(glyph('#fff', '#fff', 1.7), '0', '#444', 48)}</body>`);
  await page.screenshot({ path: path.join(__dirname, 'preview.png') });
  await browser.close();
  console.log(`${files.length} 个文件`);
})();
