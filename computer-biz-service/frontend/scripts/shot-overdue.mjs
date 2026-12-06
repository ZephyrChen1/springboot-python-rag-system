import { chromium } from 'playwright'
const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1280, height: 900 } })
await page.goto('http://localhost:5173/', { waitUntil: 'networkidle' })
await page.getByRole('button', { name: '以该身份登录' }).nth(4).click()
await page.waitForTimeout(2000)
await page.screenshot({ path: 'shot-overdue.png' })
console.log('overdue tags:', await page.locator('.ant-tag:has-text("超时")').count())
await browser.close()
