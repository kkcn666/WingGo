// Optional single paid probe for this computer's local demo backend.
// Explicit flag required. No secrets are read, printed or passed to the browser.
import { randomUUID } from 'node:crypto'
if (!process.argv.includes('--confirm-paid')) {
  console.error('需要明确同意一次可能计费的问答，请追加 --confirm-paid。')
  process.exit(2)
}
const base='http://127.0.0.1:8081/api/v1'
const headers={'Content-Type':'application/json'}
async function api(path,body,method=body?'POST':'GET') {
  const response=await fetch(base+path,{headers,method,body:JSON.stringify(body),redirect:'error',signal:AbortSignal.timeout(150000)})
  const result=await response.json()
  if (result.code!==0) throw new Error('本机演示接口不可用，请检查服务和演示账号。')
  return result.data
}
try {
  const session=await api('/auth/login',{account:'customer1',password:'WingGo@2026'})
  headers.Authorization='Bearer '+session.token
  if (!(await api('/ai/status')).available) throw new Error('后端未开启外部问答，请先用智能客服启动文件启动。')
  const {id}=await api('/ai/conversations',{})
  try {
    const result=await api('/ai/chat',{conversationId:id,requestId:randomUUID(),allowCloud:true,message:'请用四个字向新用户问好。'})
    if (result.state!=='CLOUD') throw new Error('未取得完整模型回答，状态为 '+result.state+'。请先核对用量，脚本不会自动重试。')
    console.log('已收到 DeepSeek 的完整回答。账单与实际费用请在服务商控制台核对。')
  } finally { await api('/ai/conversations/'+id,undefined,'DELETE') }
} catch (e) {
  console.error(e.message)
  process.exitCode=1
}
