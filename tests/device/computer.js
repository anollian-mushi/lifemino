// The computer's side of the phone test: a real browser that uses the page the phone hands out.
// Usage: node computer.js <address> <code> <folder for pictures>
const { chromium } = require('playwright-core')
const [address, code, folder] = process.argv.slice(2)
;(async () => {
  const browser = await chromium.launch(process.env.BROWSER ? { executablePath: process.env.BROWSER, args: ['--no-sandbox'] } : { channel: 'chrome' })
  const page = await (await browser.newContext({ viewport: { width: 1360, height: 850 } })).newPage(), wrong = []
  page.setDefaultTimeout(15000); page.on('pageerror', e => wrong.push(e.message)); page.on('dialog', d => d.accept())
  const nav = name => page.click(`nav button:has-text("${name}")`), shot = name => page.screenshot({ path: `${folder}/${name}.png` })
  try {
    await page.goto(address); await page.fill('.code', code); await page.click('text=Connect'); await page.waitForSelector('text=Good'); await page.waitForTimeout(500); await shot('computer-1-today')
    await page.fill('#quick', 'Typed on the computer'); await page.keyboard.press('Enter'); await page.waitForSelector('.row:has-text("Typed on the computer")')
    await nav('Diary'); await page.waitForSelector('.item:has-text("A walk by the lake")'); await page.click('.item:has-text("A walk by the lake")'); await page.waitForSelector('.pictures img'); await page.waitForTimeout(800); await shot('computer-2-diary')
    await page.click('text=New entry'); await page.fill('textarea.words', 'Written with ten fingers'); await page.setInputFiles('input[type=file]', 'tests/device/picture.jpg'); await page.waitForSelector('.pictures img'); await page.click('text=Keep it'); await page.waitForSelector('.item[aria-current]:has-text("Written with ten")')
    await nav('Money'); await page.waitForSelector('.big'); await shot('computer-3-money')
    await nav('Notes'); await page.waitForSelector('.title-field'); await page.click('text=New note'); await page.fill('.title-field', 'From the computer'); await page.fill('.words', 'A long text'); await page.keyboard.press('Control+s'); await page.waitForSelector('.item[aria-current]:has-text("From the computer")')
    await nav('Prayer'); await page.waitForSelector('.item:has-text("For my family")'); await shot('computer-4-prayer')
    if (wrong.length) throw new Error(wrong.join('; '))
    console.log('computer ok')
  } catch (e) { await shot('FAILED-computer'); console.log('computer failed: ' + e.message.slice(0, 500)); process.exitCode = 1 } finally { await browser.close() }
})()
