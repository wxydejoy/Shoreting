/* 渲染工程师：逐帧确定性渲染 render(t) -> PNG -> ffmpeg 由外层调用 */
const puppeteer = require('puppeteer-core');
const fs = require('fs');
const path = require('path');

const CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const HTML = 'file://' + path.resolve(__dirname, process.argv[2] || 'src/index.html');
const OUT = path.join(__dirname, process.argv[4] || 'frames');
const FPS = 30, DUR = parseFloat(process.argv[3] || '15'), W = 1920, H = 1080;

(async () => {
  fs.mkdirSync(OUT, { recursive: true });
  const browser = await puppeteer.launch({
    executablePath: CHROME,
    headless: 'new',
    args: ['--no-sandbox', '--disable-gpu', '--allow-file-access-from-files', '--force-device-scale-factor=1',
      `--window-size=${W},${H}`, '--hide-scrollbars'],
  });
  const page = await browser.newPage();
  await page.setViewport({ width: W, height: H, deviceScaleFactor: 1 });
  await page.goto(HTML, { waitUntil: 'load', timeout: 60000 });
  await page.evaluate(() => document.fonts.ready);
  await page.evaluate(() => window.preloadVideo && window.preloadVideo());
  const total = FPS * DUR;
  for (let f = 0; f < total; f++) {
    const t = f / FPS;
    await page.evaluate(tt => window.seekTo && window.seekTo(tt), t);
    await page.evaluate(tt => window.render(tt), t);
    const name = path.join(OUT, String(f).padStart(4, '0') + '.png');
    await page.screenshot({ path: name, type: 'png', clip: { x: 0, y: 0, width: W, height: H } });
    if (f % 60 === 0) console.log(`frame ${f}/${total - 1} (t=${t.toFixed(2)}s)`);
  }
  await browser.close();
  console.log('DONE frames=' + total);
})().catch(e => { console.error(e); process.exit(1); });
