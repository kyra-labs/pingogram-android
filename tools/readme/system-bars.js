#!/usr/bin/env node
// Draws an Android 17 status bar and gesture navigation bar for the README screenshots
// (tools/readme/screenshots.sh calls it; the screenshots themselves are composited there).
// Needs Node.js with Playwright and its Chromium: `require('playwright')` must work, and CHROMIUM=/path/to/chrome
// picks another browser binary. Icons come from AOSP's android17-release under tools/readme/system-bars/.
//
// Usage: node tools/readme/system-bars.js <jobs file> <output directory>
// Each line of the jobs file is tab-separated: name, width in dp, top-left pixel as RRGGBB, bottom-left pixel as
// RRGGBB, and the navigation bar's placement (append or overlay). For each line it writes <name>.status.png (40 dp
// tall, the top-left colour behind it) and <name>.nav.png (24 dp tall: the bottom-left colour behind the handle for
// append, transparent behind it for overlay), at 3 px per dp like the Roborazzi goldens.
'use strict'

const fs = require('fs')
const path = require('path')

let playwright
try {
  playwright = require('playwright')
} catch (e) {
  console.error("Node.js's Playwright is required (require('playwright') failed: " + e.message + ')')
  process.exit(1)
}

const root = path.resolve(__dirname, '../..')
const icons = path.join(__dirname, 'system-bars')
const font = path.join(root, 'core/ui/src/main/res/font/google_sans_flex.ttf')
const density = 3 // px per dp: the goldens are xxhdpi (1233 px = 411 dp)

// AOSP frameworks/base, android17-release: status_bar_height 40dp; navigation_bar_height 24dp with a 108dp × 4dp
// handle (radius 2dp) 10dp above the bottom; handle colours #99000000 on light and #EBFFFFFF on dark.
const status = { height: 40, clockStart: 28, clockSize: 14, iconsEnd: 20, iconGap: 6 }
const nav = { height: 24, handleWidth: 108, handleHeight: 4, handleBottom: 10 }

// The pathData of each <path> in an Android vector drawable, with its viewport.
function vector(file) {
  const xml = fs.readFileSync(path.join(icons, file), 'utf8')
  const attr = (name) => Number(xml.match(new RegExp('android:' + name + '="([0-9.]+)'))[1])
  const paths = [...xml.matchAll(/android:pathData="([^"]+)"/g)].map((m) => m[1])
  return { width: attr('viewportWidth'), height: attr('viewportHeight'), paths }
}

// An inline SVG of the vector drawn `height` dp tall in `color`.
function svg(v, height, color) {
  const width = (height * v.width) / v.height
  const body = v.paths.map((d) => `<path d="${d}"/>`).join('')
  return `<svg width="${width}" height="${height}" viewBox="0 0 ${v.width} ${v.height}" fill="${color}">${body}</svg>`
}

function battery(height, color) {
  const file = fs.readFileSync(path.join(icons, 'battery_full.svg'), 'utf8')
  const inner = file.slice(file.indexOf('<svg'))
  const viewBox = inner.match(/viewBox="0 0 ([0-9.]+) ([0-9.]+)"/)
  const width = (height * Number(viewBox[1])) / Number(viewBox[2])
  return inner
    .replace(/width="[0-9.]+" height="[0-9.]+"/, `width="${width}" height="${height}"`)
    .replaceAll('fill="#000"', `fill="${color}"`)
}

// WCAG relative luminance of an RRGGBB colour; above 0.179 black text has more contrast than white.
function isLight(hex) {
  const [r, g, b] = [0, 2, 4].map((i) => {
    const c = parseInt(hex.slice(i, i + 2), 16) / 255
    return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4)
  })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.179
}

function statusBar(width, background) {
  const fg = isLight(background) ? '#000000' : '#ffffff'
  const wifi = svg(vector('ic_wifi_3.xml'), 15, fg)
  const signal = svg(vector('ic_mobile_4_4_bar.xml'), 15, fg)
  return `<div style="position:relative;width:${width}px;height:${status.height}px;background:#${background};
      color:${fg};display:flex;align-items:center;justify-content:space-between;
      padding:0 ${status.iconsEnd}px 0 ${status.clockStart}px;box-sizing:border-box">
    <span style="font-family:'Google Sans Flex';font-size:${status.clockSize}px;line-height:1;
      font-variation-settings:'wght' 500,'opsz' ${status.clockSize},'ROND' 0,'GRAD' 0">10:30</span>
    <span style="display:flex;align-items:center;gap:${status.iconGap}px">${wifi}${signal}${battery(13, fg)}</span>
  </div>`
}

function navBar(width, background, placement) {
  const handle = isLight(background) ? 'rgba(0,0,0,0.6)' : 'rgba(255,255,255,0.92)'
  const fill = placement === 'append' ? `#${background}` : 'transparent'
  return `<div style="position:relative;width:${width}px;height:${nav.height}px;background:${fill}">
    <div style="position:absolute;left:${(width - nav.handleWidth) / 2}px;bottom:${nav.handleBottom}px;
      width:${nav.handleWidth}px;height:${nav.handleHeight}px;border-radius:${nav.handleHeight / 2}px;
      background:${handle}"></div>
  </div>`
}

async function main() {
  const [jobsFile, outDir] = process.argv.slice(2)
  if (!jobsFile || !outDir) {
    console.error('Usage: node tools/readme/system-bars.js <jobs file> <output directory>')
    process.exit(2)
  }
  const jobs = fs
    .readFileSync(jobsFile, 'utf8')
    .split('\n')
    .filter(Boolean)
    .map((line) => {
      const [name, width, top, bottom, placement] = line.split('\t')
      if (!/^[0-9a-fA-F]{6}$/.test(top) || !/^[0-9a-fA-F]{6}$/.test(bottom)) throw new Error('Bad colour: ' + line)
      if (placement !== 'append' && placement !== 'overlay') throw new Error('Bad placement: ' + line)
      return { name, width: Number(width), top, bottom, placement }
    })

  let browser
  try {
    browser = await playwright.chromium.launch(process.env.CHROMIUM ? { executablePath: process.env.CHROMIUM } : {})
  } catch (e) {
    console.error("Playwright's Chromium could not start (set CHROMIUM to a Chrome binary): " + e.message)
    process.exit(1)
  }
  const page = await browser.newPage({ deviceScaleFactor: density, viewport: { width: 1000, height: 100 } })
  const fontFace = `@font-face{font-family:'Google Sans Flex';src:url(data:font/ttf;base64,${fs
    .readFileSync(font)
    .toString('base64')})}`
  await page.setContent(`<html><head><style>${fontFace}html,body{margin:0;background:transparent}</style></head>
    <body></body></html>`)
  const loaded = await page.evaluate(async () => (await document.fonts.load("14px 'Google Sans Flex'")).length)
  if (!loaded) throw new Error('Google Sans Flex did not load')
  for (const job of jobs) {
    for (const [part, html] of [
      ['status', statusBar(job.width, job.top)],
      ['nav', navBar(job.width, job.bottom, job.placement)],
    ]) {
      await page.setViewportSize({ width: job.width, height: part === 'status' ? status.height : nav.height })
      await page.evaluate((body) => {
        document.body.innerHTML = body
      }, html)
      await page.evaluate(() => document.fonts.ready)
      await page.screenshot({ path: path.join(outDir, `${job.name}.${part}.png`), omitBackground: true })
    }
  }
  await browser.close()
}

main().catch((e) => {
  console.error(e.message)
  process.exit(1)
})
