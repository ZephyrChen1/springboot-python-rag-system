// 客服「小周」打开 TK202611280002，点 AI 建议，等引用出现后截图。
import { chromium } from 'playwright'

const url = process.argv[2] ?? 'http://localhost:5173/'
const out = process.argv[3] ?? '../../docs/ticket-platform/ticket-ai.png'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1280, height: 1100 } })
const errors = []
page.on('console', (m) => m.type() === 'error' && errors.push(m.text()))
page.on('pageerror', (e) => errors.push(String(e)))

await page.addInitScript(() => localStorage.setItem('ticket.identity.key', 'a5'))
await page.goto(url, { waitUntil: 'networkidle' })
await page.getByText('详情').first().click()
await page.waitForSelector('text=时间线', { timeout: 15000 })
await page.getByRole('button', { name: 'AI 建议' }).click()

// 等「依据：」出现（说明 sources 事件到了），最多 150 秒
await page.waitForSelector('text=依据：', { timeout: 150000 }).catch(() => null)
await page.waitForTimeout(2000)
await page.screenshot({ path: out })

console.log('saved', out)
console.log('console errors:', errors.length ? errors : 'none')
await browser.close()
