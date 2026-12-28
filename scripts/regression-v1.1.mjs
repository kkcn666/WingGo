// Disposable seed data only. This creates, approves and publishes a test dish.
import { chromium } from '../winggo-mobile-web/node_modules/playwright-core/index.mjs'
import { strict as assert } from 'node:assert'
import { mkdirSync } from 'node:fs'

const root = process.env.WINGGO_UI_BASE
assert.match(root || '', /^http:\/\/127\.0\.0\.1:\d+$/)
assert.equal(process.env.WINGGO_TEST_FIXTURE, 'disposable')
const out = process.env.WINGGO_UI_OUT || 'runtime/release/proof'
mkdirSync(out, {recursive:true})
const browser = await chromium.launch({executablePath:process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe'})
const page = await browser.newPage({viewport:{width:1440,height:900}})
page.setDefaultTimeout(8500)
const base = root+'/api/v1'
async function call(path, token, data, method = 'POST') {
  const response=await fetch(base+path,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},body:JSON.stringify(data)})
  const body=await response.json()
  assert.equal(body.code,0,body.message)
  return body.data
}
async function login(account) {
  return (await call('/auth/login',null,{account,password:'WingGo@2026'})).token
}
async function pcLogin(name) {
  await page.goto(root+'/login')
  await page.locator('.demo-item').filter({hasText:name}).first().click()
  await page.locator('button.login-submit').click()
  await page.waitForURL(name==='admin'?'**/admin/overview':'**/merchant/workbench')
}
try {
  await pcLogin('admin')
  await page.goto(root+'/admin/orders')
  await page.locator('.el-date-editor').first().click()
  await page.locator('.el-date-table td.today').first().waitFor()
  assert.ok(await page.locator('.el-date-table td.disabled').count()>0)
  await page.screenshot({path:out+'/calendar.png'})
  await page.goto(root+'/m/login')
  await page.locator('.demo-card__fill').click()
  await page.locator('button[type=submit]').click()
  await page.waitForURL('**/m/home')
  await page.goto(root+'/m/profile')
  await page.locator('a[href*="switch=1"]').click()
  await page.waitForURL(root+'/login')
  assert.equal(await page.evaluate(()=>localStorage.getItem('winggo_pc_token')),null)
  assert.equal(await page.locator('input').first().inputValue(),'')
  console.log('PASS calendar and stale admin session')
  await pcLogin('merchant1')
  await page.goto(root+'/merchant/dishes')
  await page.getByRole('button',{name:'新增菜品'}).first().click()
  const result=page.waitForResponse(r=>r.url().endsWith('/merchant/dish-images') && r.request().method()==='POST')
  await page.locator('input[type=file]').setInputFiles('winggo-assistant/winggo-assistant.png')
  const body=await (await result).json()
  assert.equal(body.code,0,body.message)
  const {imageUrl}=body.data
  assert.match(imageUrl,/^\/api\/v1\/dish-images\/[a-f0-9-]+\.jpg$/)
  await page.locator('img[src="'+imageUrl+'"]').first().waitFor()
  await page.screenshot({path:out+'/upload.png'})
  const [seller,admin,buyer]=await Promise.all(['merchant1','admin','customer1'].map(login))
  for (const [token,expected] of [[buyer,403],[seller,400]]) {
    const data=new FormData()
    data.append('file',new Blob(['invalid'],{type:'image/png'}),'dish.png')
    const response=await fetch(base+'/merchant/dish-images',{method:'POST',headers:{Authorization:'Bearer '+token},body:data})
    assert.equal(response.status,expected)
  }
  const dish=await call('/merchant/dishes',seller,{name:'验收菜品'+Date.now(),categoryId:1,description:'仅隔离验收库',price:12,weightGrams:250,imageUrl})
  assert.equal(dish.auditStatus,'PENDING')
  await call('/admin/dishes/'+dish.id+'/audit',admin,{approved:true})
  await call('/merchant/dishes/'+dish.id+'/status',seller,{status:'ON_SALE'},'PATCH')
  await page.goto(root+'/m/dish/'+dish.id)
  await page.locator('img[src="'+imageUrl+'"]').first().waitFor()
  assert.ok(await page.locator('img[src="'+imageUrl+'"]').first().evaluate(img=>img.naturalWidth>0))
  console.log('PASS upload, invalid bytes, wrong role, approval and consumer display')
  await page.goto(root+'/merchant/workbench')
  await page.locator('.user-chip').click()
  await page.getByText('消费者点餐',{exact:true}).last().click()
  await page.waitForURL(root+'/m/login')
  assert.equal(await page.evaluate(()=>localStorage.getItem('winggo_mobile_token')),null)
  console.log('PASS stale customer session')
  await page.setViewportSize({width:375,height:812})
  await page.goto(root+'/m/register')
  for (const [id,value] of Object.entries({username:'newqa09',phone:'13800000001',password:'WingGo@2026',confirm:'WingGo@2026'}))
    await page.locator('#reg-'+id).fill(value)
  await page.locator('button[type=submit]').click()
  await page.locator('.field__error').filter({hasText:'该手机号已注册'}).waitFor()
  await page.screenshot({path:out+'/duplicate.png'})
  console.log('PASS duplicate phone')
} catch(e) {
  await page.screenshot({path:out+'/error.png'})
  throw e
} finally { await browser.close() }
