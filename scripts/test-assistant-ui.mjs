import { chromium } from '../winggo-mobile-web/node_modules/playwright-core/index.mjs'
import assert from 'node:assert/strict'
import { mkdirSync } from 'node:fs'
const root = process.env.WINGGO_UI_BASE
assert.match(root || '', /^http:\/\/127\.0\.0\.1:\d+$/)
const dir=process.env.WINGGO_UI_OUT || 'runtime/assistant-ui'
mkdirSync(dir,{recursive:true})
const browser=await chromium.launch({executablePath:process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe'})
try {
  for (const width of [375,1440]) for (const role of ['customer1','merchant1','admin']) {
    const mobile=width===375, buyer=role==='customer1'
    const page=await browser.newPage({viewport:{width,height:mobile?812:900},hasTouch:mobile,isMobile:mobile,reducedMotion:'reduce'})
    page.setDefaultTimeout(6500)
    const bot=page.locator('.wg-bot'), chat=page.locator('.wg-chat')
    const click=async el=>mobile?el.tap():el.click()
    const shot=label=>page.screenshot({path:dir+'/'+role+'-'+width+'-'+label+'.png'})
    page.on('pageerror',e=>console.log(e.message.slice(0,150)))
    try {
      await page.goto(root+(buyer?'/m/login':'/login'))
      if (buyer) {
        await page.locator('.demo-card__fill').click()
        await page.locator('button[type=submit]').click()
        await page.waitForURL('**/m/home')
      } else {
        await page.locator('.demo-item').filter({hasText:role}).first().click()
        await page.locator('button.login-submit').click()
        await page.waitForURL(role==='admin'?/\/admin\//:/\/merchant\//)
      }
      await page.waitForTimeout(650)
      await shot('entry')
      const b=await bot.boundingBox(), x=b.x+30,y=b.y+30
      if (mobile) {
        const cdp=await page.context().newCDPSession(page)
        for(const [type,px,py] of [['touchStart',x,y],['touchMove',140,510],['touchMove',40,430],['touchEnd',0,0]])
          await cdp.send('Input.dispatchTouchEvent',{type,touchPoints:px?[{x:px,y:py}]:[]})
      } else {
        await page.mouse.move(x,y); await page.mouse.down()
        await page.mouse.move(40,430,{steps:6}); await page.mouse.up()
      }
      await page.waitForTimeout(300)
      assert.equal(await chat.count(),0)
      assert.ok((await bot.boundingBox()).x<=14)
      await page.reload()
      await page.waitForTimeout(700)
      assert.ok((await bot.boundingBox()).x<=14)
      await click(bot)
      await chat.waitFor()
      await page.locator('.wg-welcome button').nth(3).waitFor()
      await shot('welcome')
      await click(page.locator('.wg-welcome button').nth(buyer?1:role==='admin'?3:1))
      const card=page.locator('.wg-card').first()
      await card.waitFor()
      await page.waitForTimeout(180)
      assert.equal(await page.evaluate(()=>document.querySelector('.wg-chat').scrollWidth>innerWidth),false)
      await shot('answer')
      await click(card)
      await chat.waitFor({state:'hidden'})
      await page.waitForURL(buyer?/\/dish\//:role==='admin'?/\/dashboard/:/\/workbench/)
      await page.waitForTimeout(300)
      await click(bot)
      await card.waitFor()
      await click(page.locator('.wg-chat [aria-label="历史记录与设置"]'))
      await click(page.locator('.wg-session').first())
      await card.waitFor()
      await page.locator('.wg-compose textarea').fill('测试草稿')
      if (mobile) {
        await page.goBack()
        await chat.waitFor({state:'hidden'})
        await page.setViewportSize({width:812,height:375})
        await page.waitForTimeout(300)
        const pos=await bot.boundingBox()
        assert.ok(pos.y+pos.height<=375)
        await page.setViewportSize({width,height:812})
      } else await page.keyboard.press('Escape')
      await click(bot)
      assert.equal(await page.locator('.wg-compose textarea').inputValue(),'测试草稿')
      console.log('PASS',role,width)
    } catch(e) {
      await shot('failed')
      console.error(role,width,e.message.slice(0,400))
      process.exitCode=1
    } finally { await page.close() }
  }
} finally { await browser.close() }
