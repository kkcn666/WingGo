// Run only against disposable schema.sql + seed.sql data. No cloud consent.
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
const base = process.env.WINGGO_API_BASE
assert.match(base || '', /^http:\/\/127\.0\.0\.1:\d+\/api\/v1$/)
async function call(token, path, data, method = data ? 'POST' : 'GET') {
  const result = await fetch(base+path, {method, headers:{'Content-Type':'application/json',
    ...(token ? {Authorization:'Bearer '+token} : {})}, body:JSON.stringify(data)})
  return result.json()
}
async function ok(...args) {
  const r = await call(...args)
  assert.equal(r.code,0,r.message)
  return r.data
}
async function login(account) {
  return (await ok('', '/auth/login',{account,password:'WingGo@2026'})).token
}
const [buyer,other,shop,second,admin]=await Promise.all(['customer1','customer2','merchant1','merchant2','admin'].map(login))
assert.notEqual((await call('','/ai/status')).code,0)
assert.notEqual((await call(buyer,'/admin/ai/usage')).code,0)
const chat='/ai/chat', sessions='/ai/conversations'
for (const [token,outsider,questions] of [
  [buyer,other,['我的订单到哪了？','20元内有什么午餐？','怎么改地址？']],
  [shop,second,['有几单待接？','今天卖得怎么样？','顾客常提什么问题？']],
  [admin,buyer,['生成今日运营简报','有哪些异常？','审核队列','哪些设备电量不足？']]
]) {
  const {id}=await ok(token,sessions,{}), path=sessions+'/'+id
  function q(message,orderId) { return {conversationId:id,requestId:randomUUID(),orderId,message} }
  try {
    for (const message of questions) {
      const reply=await ok(token,chat,q(message))
      assert.equal(reply.state,'LOCAL')
      assert.ok(reply.text)
      console.log(message,reply.text,reply.cards.length)
    }
    const payload=q('如何使用平台？')
    const responses=await Promise.all([call(token,chat,payload),call(token,chat,payload)])
    assert.equal(responses.filter(r=>r.code===0).length,1)
    assert.notEqual((await call(outsider,path+'/messages')).code,0)
    assert.notEqual((await call(outsider,chat,q('咨询订单'))).code,0)
    assert.notEqual((await call(outsider,path,undefined,'DELETE')).code,0)
    assert.notEqual((await call(token,chat,q('字'.repeat(1001)))).code,0)
    if (token===buyer) {
      const r=await ok(token,chat,q('配送轨迹',1))
      assert.equal(r.cards[0].id,1)
      assert.notEqual((await call(token,chat,q('配送轨迹',2))).code,0)
    }
    if (token===admin) {
      const pending=await ok(token,'/admin/dispatch/pending')
      assert.ok(pending.length,'need a pending order in the QA fixture')
      const r=await ok(token,chat,q('推荐候选机',pending[0].id))
      console.log(r.text)
      assert.ok(r.text.includes('WebGPU'))
      assert.ok((await ok(token,chat,q('推荐候选机',7))).text.includes('历史'))
    }
    assert.ok((await ok(token,path+'/messages')).length>=questions.length*2)
  } finally { await ok(token,path,undefined,'DELETE') }
  assert.notEqual((await call(token,path+'/messages')).code,0)
}
assert.ok((await ok(admin,'/admin/ai/usage')).length)
console.log('PASS: assistant API')
