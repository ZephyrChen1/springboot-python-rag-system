// 用 Playwright 打开工单页并截图，确认页面真的渲染出来了（不是白屏）。
// 用法：node scripts/shot-ticket-page.mjs [url] [out]
import { chromium } from 'playwright'

const url = process.argv[2] ?? 'http://localhost:5173/'
const out = process.argv[3] ?? '../docs/ticket-platform/ticket-page.png'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1280, height: 900 } })

const errors = []
page.on('console', (m) => {
  if (m.type() === 'error') errors.push(m.text())
})
page.on('pageerror', (e) => errors.push(String(e)))

await page.goto(url, { waitUntil: 'networkidle' })
// 工单表格第一行出现，说明列表接口通了
await page.waitForSelector('text=工单工作台', { timeout: 15000 })
await page.waitForTimeout(1500)
await page.screenshot({ path: out, fullPage: true })

console.log('saved', out)
console.log('console errors:', errors.length ? errors : 'none')
await browser.close()
