export type Card = { type:string; id?:number; title:string; detail:string }
export type Message = { speaker:'user'|'assistant'; content:string; cards:Card[]; state?:string; order?:number }
export type Reply = { text:string; cards:Card[]; state:string }
const base = (import.meta.env.VITE_API_BASE || '/api/v1') + '/ai'

export function client(token:string) {
  const headers = { Authorization:'Bearer '+token, 'Content-Type':'application/json' }
  async function request<T>(path:string, method='GET') {
    const response = await fetch(base+path,{method,headers,cache:'no-store'})
    const body = await response.json()
    if (body.code !== 0) throw new Error(body.message || '服务暂不可用')
    return body.data as T
  }
  async function stream(payload:object, signal:AbortSignal, receive:(event:string,data:unknown)=>void) {
    const res = await fetch(base+'/chat/stream',{method:'POST',headers,signal,body:JSON.stringify(payload)})
    if (!res.ok || !res.body || !res.headers.get('content-type')?.includes('text/event-stream'))
      throw new Error('客服暂时不可用，请检查登录状态和网络。')
    const reader = res.body.getReader()
    const decoder = new TextDecoder()
    let buffer=''
    while (true) {
      const chunk = await reader.read()
      if (chunk.done) throw new Error('连接中断，请查看历史记录后再重试。')
      buffer += decoder.decode(chunk.value,{stream:true})
      const blocks = buffer.replace(/\r\n/g,'\n').split('\n\n')
      buffer = blocks.pop() || ''
      for (const block of blocks) {
        const [kind,line] = block.split('\n')
        if (!line?.startsWith('data:')) continue
        const event = kind.slice(6).trim(), data = JSON.parse(line.slice(5))
        if (event==='error') throw new Error(data)
        receive(event,data)
        if (event==='done') return
      }
    }
  }
  return {request,stream}
}

// Works on classroom LAN HTTP origins where crypto.randomUUID is unavailable.
export function requestId() {
  const bytes=crypto.getRandomValues(new Uint8Array(16))
  bytes[6]=(bytes[6]&15)|64
  bytes[8]=(bytes[8]&63)|128
  return Array.from(bytes,(v,i)=>([4,6,8,10].includes(i)?'-':'')+v.toString(16).padStart(2,'0')).join('')
}
