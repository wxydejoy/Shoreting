/* 冒烟测试：抽 6 个关键帧目检 */
const puppeteer = require('puppeteer-core');
const path = require('path');
const CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const HTML = 'file://' + path.resolve(__dirname, process.argv[2] || 'src/index.html');
const KEYS = process.argv[3] ? process.argv[3].split(',').map(Number)
  : [1.2, 4.6, 6.5, 7.8, 10.2, 14.6];
const PREFIX = process.argv[4] || 'key';

(async () => {
  const browser = await puppeteer.launch({
    executablePath: CHROME, headless: 'new',
    args: ['--no-sandbox', '--disable-gpu', '--allow-file-access-from-files', '--force-device-scale-factor=1', '--window-size=1920,1080', '--hide-scrollbars'],
  });
  const page = await browser.newPage();
  await page.setViewport({ width: 1920, height: 1080, deviceScaleFactor: 1 });
  page.on('pageerror', e => console.log('PAGE ERROR:', e.message));
  page.on('console', m => { if (m.type() === 'error') console.log('CONSOLE:', m.text()); });
  await page.goto(HTML, { waitUntil: 'load', timeout: 60000 });
  await page.evaluate(() => document.fonts.ready);
  await page.evaluate(() => window.preloadVideo && window.preloadVideo());
  for (const t of KEYS) {
    await page.evaluate(tt => window.seekTo && window.seekTo(tt), t);
    await page.evaluate(tt => window.render(tt), t);
    await page.screenshot({ path: path.join(__dirname, `${PREFIX}_${t.toFixed(1).replace('.', '_')}.png`), type: 'png', clip: { x: 0, y: 0, width: 1920, height: 1080 } });
    console.log('rendered t=' + t);
  }
  await browser.close();
})().catch(e => { console.error(e); process.exit(1); });
