// 打开工单详情抽屉并截图，验证：基础信息、对话、时间线、操作区都渲染出来。
import { chromium } from 'playwright'

const url = process.argv[2] ?? 'http://localhost:5173/'
const out = process.argv[3] ?? '../../docs/ticket-platform/ticket-detail.png'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1280, height: 1000 } })
const errors = []
page.on('console', (m) => m.type() === 'error' && errors.push(m.text()))
page.on('pageerror', (e) => errors.push(String(e)))

await page.goto(url, { waitUntil: 'networkidle' })
await page.getByText('详情').first().click()
await page.waitForSelector('text=时间线', { timeout: 10000 })
await page.waitForTimeout(1200)
await page.screenshot({ path: out })

console.log('saved', out)
console.log('console errors:', errors.length ? errors : 'none')
await browser.close()
