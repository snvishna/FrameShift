// Draws the Google Play graphics from docs/screenshots, docs/brand and the app's fonts:
//   node docs/store/render.js      (needs Playwright with Chromium)
const { chromium } = require('playwright');
const path = require('path');
const { pathToFileURL } = require('url');

const root = path.resolve(__dirname, '../..');
const out = path.join(root, 'fastlane/metadata/android/en-US/images');
const url = (p) => pathToFileURL(path.join(root, p)).href;

const shots = [
  ['home', 'Your photos,<br>on every screen', 'warm'],
  ['lock-screen', 'Home and lock,<br>each its own', 'ink'],
  ['album', 'Albums from<br>photos you choose', 'warm'],
  ['photo', 'Back to the day<br>it was taken', 'ink'],
  ['storage', 'Light on<br>your storage', 'warm'],
  ['settings', 'Set it once,<br>then forget it', 'ink'],
];

const css = `
@font-face { font-family: Display; src: url(${url('app/src/main/res/font/playfair_display.ttf')}); font-weight: 400 900; }
@font-face { font-family: Body; src: url(${url('app/src/main/res/font/plus_jakarta_sans.ttf')}); font-weight: 200 800; }
* { box-sizing: border-box; margin: 0; }
body { overflow: hidden; }
h1 { font: 600 92px/1.08 Display; letter-spacing: -.01em; }
.warm { background: linear-gradient(160deg, #F58A4B, #C94F1F); color: #FFF6EA; }
.ink { background: linear-gradient(160deg, #2F365A, #141722); color: #FFF6EA; }
.device { border: 14px solid #0E1117; border-radius: 72px; overflow: hidden; background: #F7F4EF; box-shadow: 0 40px 90px rgba(10, 8, 20, .4); }
.device img { display: block; width: 100%; }
.shot { width: 1080px; height: 1920px; padding-top: 130px; text-align: center; }
.shot .device { width: 820px; margin: 90px auto 0; padding-top: 34px; }
/* This one starts with a dimmed screen, so it runs to the top edge. */
.photo .device { padding-top: 0; }
.feature { width: 1024px; height: 500px; position: relative; overflow: hidden; }
.feature .mark { position: absolute; left: 64px; top: 92px; width: 92px; }
.feature h1 { position: absolute; left: 64px; top: 196px; font-size: 80px; }
.feature p { position: absolute; left: 66px; top: 300px; width: 420px; font: 500 27px/1.4 Body; color: #E9DFD6; }
.feature .device { position: absolute; width: 260px; border-width: 7px; border-radius: 36px; padding-top: 0; }
.feature .screen { height: 540px; background-size: cover; background-position: center; }
`;
const page = (body) => `<!doctype html><meta charset="utf-8"><style>${css}</style>${body}`;
const phone = (photo, left, top) =>
  `<div class="device" style="left:${left}px;top:${top}px"><div class="screen" style="background-image:url(${url(`docs/sample-photos/${photo}.webp`)})"></div></div>`;

(async () => {
  const fs = require('fs');
  const browser = await chromium.launch();
  const tmp = path.join(require('os').tmpdir(), `frameshift-store-${process.pid}.html`);
  const render = async (html, width, height, file) => {
    fs.writeFileSync(tmp, html);
    const tab = await browser.newPage({ viewport: { width, height } });
    await tab.goto(pathToFileURL(tmp).href);
    await tab.evaluate(() => document.fonts.ready);
    fs.mkdirSync(path.dirname(path.join(out, file)), { recursive: true });
    await tab.screenshot({ path: path.join(out, file) });
    await tab.close();
  };
  for (const [i, [name, title, tone]] of shots.entries()) {
    const html = `<div class="shot ${tone} ${name}"><h1>${title}</h1><div class="device"><img src="${url(`docs/screenshots/${name}.webp`)}"></div></div>`;
    await render(page(html), 1080, 1920, `phoneScreenshots/${i + 1}_${name}.png`);
  }
  await render(
    page(`<div class="feature ink"><img class="mark" src="${url('docs/brand/mark.svg')}"><h1>FrameShift</h1>
      <p>Your photos, on your home and lock screens, always changing.</p>
      ${phone('puppy', 500, 44)}${phone('fjord', 748, 104)}</div>`),
    1024, 500, 'featureGraphic.png',
  );
  await browser.close();
  fs.unlinkSync(tmp);
})();
