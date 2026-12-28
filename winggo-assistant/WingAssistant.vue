<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import avatar from './winggo-assistant.png'
import { client, requestId, type Card, type Message, type Reply } from './api'
import { usePosition } from './position'

const props = defineProps<{token:string; uid?:number; role?:string; portal:string}>()
const route = useRoute(), router = useRouter()
const { request,stream } = client(props.token)
const open = ref(false), hidden = ref(false), broken = ref(false), historyMode = ref(false)
const available = ref(false), cloud = ref(false), busy = ref(false), done = ref(false)
const draft = ref(''), notice = ref(''), status = ref(''), conversation = ref('')
const messages = ref<Message[]>([]), sessions = ref<{id:string;title:string}[]>([])
const current = ref<number>(), questions = ref<string[]>([])
const launcher = ref<HTMLButtonElement>(), input = ref<HTMLTextAreaElement>(), log = ref<HTMLElement>()
const follow = ref(true)
const {activate,phone,spot,moving,hint,down,move,up,cancel,reset,chatStyle} = usePosition(
  () => [props.portal,props.uid,props.role].join(':'), () => route.fullPath,open,toggle)
const welcome = computed(() => props.role==='ADMIN'?'查看调度建议，还是了解今日运营？':
  props.role==='MERCHANT'?'想看待接订单，还是了解今天的经营情况？':'想查订单，还是看看今天吃什么？')
const examples = computed(() => !props.token ? ['如何登录？','怎样点餐？','如何查询订单？'] :
  questions.value.length ? questions.value : ['如何使用平台？'])
const paths:Record<string,string> = {home:'/home',orders:'/orders',address:'/address',work:'/merchant/workbench',
  shop:'/merchant/shop',dispatch:'/admin/dispatch',dashboard:'/admin/dashboard',fleet:'/admin/fleet',
  merchants:'/admin/merchants',dishes:'/admin/dishes',adminOrders:'/admin/orders',login:'/login'}
let controller:AbortController|undefined
let restoreScroll = ''
let alive=true
let nodTimer=0

watch(() => route.fullPath, () => {
  current.value = /^\/orders\/\d+$/.test(route.path) ? Number(route.params.id) :
    route.path==='/admin/dispatch' ? Number(route.query.orderId)||undefined : undefined
},{immediate:true})

async function settings() {
  if (!props.token) return
  try {
    const [mode,list] = await Promise.all([request<{available:boolean}>('/status'),request<string[]>('/suggestions')])
    available.value=mode.available
    questions.value=list
  } catch { available.value=false; cloud.value=false; notice.value='无法连接客服，请检查网络或重新登录。' }
}
function toggle() { if (open.value) close(); else show() }
function show() {
  if (open.value) return
  hidden.value=false
  open.value=true
  historyMode.value=false
  if (phone.value && !history.state?.wingHelp) history.pushState({...history.state,wingHelp:true},'')
  void settings()
  nextTick(() => { if (!phone.value) input.value?.focus(); latest() })
}
function close(back=true, target?:string) {
  open.value=false
  historyMode.value=false
  const navigate=()=>{ if (target) void router.push(target); else nextTick(()=>launcher.value?.focus({preventScroll:true})) }
  if (back && history.state?.wingHelp) {
    window.addEventListener('popstate',navigate,{once:true})
    history.back()
  } else navigate()
}
function pop() { if (open.value) close(false) }
function escape(e:KeyboardEvent) { if (e.key==='Escape' && open.value) close() }
function scrollLock(value:boolean) {
  if (value) { restoreScroll=document.body.style.overflow; document.body.style.overflow='hidden' }
  else document.body.style.overflow=restoreScroll
}
watch(()=>phone.value && open.value, scrollLock)
onMounted(()=>{
  window.addEventListener('popstate',pop)
  window.addEventListener('keydown',escape)
  window.addEventListener('winggo-help',show)
})
onUnmounted(()=>{
  alive=false
  controller?.abort()
  if (phone.value && open.value) scrollLock(false)
  window.removeEventListener('popstate',pop)
  window.removeEventListener('keydown',escape)
  window.removeEventListener('winggo-help',show)
  clearTimeout(nodTimer)
})
function changeMode() {
  cloud.value=!cloud.value && window.confirm('开启 DeepSeek 后，无法在本地回答的问题和近期已授权的 AI 对话会发送到第三方，可能产生费用。请勿输入姓名、地址或账号凭据。是否开启？')
}
function latest() {
  follow.value=true
  nextTick(()=>{ if (log.value) log.value.scrollTop=log.value.scrollHeight })
}
function onScroll() {
  const el=log.value
  if (el) follow.value=el.scrollHeight-el.scrollTop-el.clientHeight<48
}
function fresh() {
  conversation.value=''
  messages.value=[]
  draft.value=''
  historyMode.value=false
  notice.value=''
}
async function historyList() {
  historyMode.value=!historyMode.value
  notice.value=''
  if (historyMode.value && props.token) {
    try { sessions.value=await request('/conversations') }
    catch { notice.value='历史暂不可用。' }
  } else latest()
}
async function load(id:string) {
  try {
    const rows=await request<(Omit<Message,'cards'> & {cards:string})[]>('/conversations/'+id+'/messages')
    if (!historyMode.value || busy.value) return
    messages.value=rows.map(row=>({...row,cards:JSON.parse(row.cards)}))
    conversation.value=id
    historyMode.value=false
    draft.value=''
    latest()
  } catch { notice.value='无法读取该会话。' }
}
async function remove(id?:string) {
  if (!window.confirm(id?'删除此会话？':'清空所有历史记录？此操作无法撤销。')) return
  try {
    do {
      for (const item of sessions.value.filter(s=>!id || s.id===id)) {
        await request('/conversations/'+item.id,'DELETE')
        if (conversation.value===item.id) { fresh(); historyMode.value=true }
      }
      sessions.value=await request('/conversations')
    } while (!id && sessions.value.length)
  } catch { notice.value='删除未完成，请刷新历史记录。' }
}
function stop() { controller?.abort() }
function keydown(e:KeyboardEvent) {
  if (e.key==='Enter' && !phone.value && !e.shiftKey && !e.isComposing && e.keyCode!==229) {
    e.preventDefault()
    void send()
  }
}
function publicHelp(text:string) {
  return text.includes('点餐') ? '从点餐首页进入商家菜单，选择菜品加入购物车，登录后核对地址并模拟支付。' :
    text.includes('订单') ? '登录消费者账号后，打开「订单」查看当前状态和模拟配送轨迹。' :
    '消费者请在点餐端登录，商家和管理员请在工作台登录。登录后可以查询本人权限内的数据。'
}
async function send(value=draft.value, order=current.value) {
  const text=value.trim()
  if (!text || busy.value || text.length>1000) return
  notice.value=''
  draft.value=''
  status.value=/订单|到哪/.test(text)?'正在查询订单':'正在整理回答'
  messages.value.push({speaker:'user',content:text,cards:[],order},{speaker:'assistant',content:'',cards:[]})
  const reply=messages.value[messages.value.length-1]
  latest()
  if (!props.token) {
    reply.content=publicHelp(text)
    reply.cards=[{type:'login',title:'前往登录',detail:'登录后查询个人数据'}]
    return
  }
  busy.value=true
  const action=new AbortController()
  controller=action
  try {
    if (!conversation.value) conversation.value=(await request<{id:string}>('/conversations','POST')).id
    if (!alive || action.signal.aborted) throw new Error()
    await stream({conversationId:conversation.value,requestId:requestId(),message:text,orderId:order,allowCloud:cloud.value},
      action.signal,(event,data)=>{
        if (event==='delta') reply.content+=String(data)
        if (event==='card') reply.cards.push(data as Card)
        if (event==='status') status.value=String(data)
        if (event==='done') {
          const final=data as Reply
          reply.state=final.state
          reply.content=final.text
          reply.cards=final.cards
          if (!['LOCAL','CLOUD'].includes(final.state)) cloud.value=false
          done.value=true
          nodTimer=window.setTimeout(()=>done.value=false,550)
        }
        if (follow.value) latest()
      })
  } catch (e) {
    reply.state='ERROR'
    reply.content=action.signal.aborted?'已停止生成。':e instanceof Error && e.message && !/fetch|network/i.test(e.message)?
      e.message:'网络连接失败。请检查网络，重新连接后再查询。'
  } finally { busy.value=false; controller=undefined; if (follow.value) latest() }
}
async function copy(text:string) {
  try { await navigator.clipboard.writeText(text); notice.value='已复制' }
  catch { notice.value='请长按或选中文字复制。' }
}
function cardClick(card:Card, index:number) {
  const id=Number(card.id)
  if (['select','candidate'].includes(card.type) && Number.isSafeInteger(id)) {
    current.value=id
    void send(messages.value[index-1].content,id)
    return
  }
  let path=paths[card.type]
  if (Number.isSafeInteger(id) && id>0) {
    if (card.type==='order') path='/orders/'+id
    if (card.type==='dish') path='/dish/'+id
    if (card.type==='dispatch') path+=('?orderId='+id)
  }
  if (path?.startsWith('/')) close(true,path)
}
</script>

<template>
  <Teleport to="body">
    <div v-if="!hidden" class="wg-ai">
      <button v-show="!open || !phone" ref="launcher" type="button" class="wg-bot" :class="{moving,open}"
        aria-label="翼小递 AI 客服" :aria-expanded="open" :style="{left:spot.x+'px',top:spot.y+'px'}"
        @pointerdown="down($event)" @pointermove="move" @pointerup="up" @pointercancel="cancel"
        @lostpointercapture="cancel" @click="activate" @contextmenu.prevent>
        <img v-if="!broken" :src="avatar" alt="" draggable="false" @error="broken=true"/>
        <span v-else>AI 客服</span>
        <span v-if="!open && !moving" class="wg-tip" :class="{hint,right:spot.x<160}">点我咨询，拖我换位置</span>
      </button>
      <section v-if="open" class="wg-chat" role="dialog" aria-label="翼小递客服" :style="chatStyle">
        <header @pointerdown="down($event,true)" @pointermove="move" @pointerup="up" @pointercancel="cancel" @lostpointercapture="cancel">
          <button v-if="phone" aria-label="返回" class="wg-x" @click="close()">‹</button>
          <img v-if="!broken" :src="avatar" alt="" :class="{nod:done}" draggable="false"/>
          <div class="wg-name"><b>翼小递 <small>AI 助手</small></b>
            <button :disabled="!available || busy" @click="changeMode">{{ cloud?'DeepSeek 已开启':available?'本地帮助 · 开启 AI':'本地帮助模式' }}</button>
          </div>
          <button :disabled="busy" aria-label="新会话" title="新会话" class="wg-x" @click="fresh">＋</button>
          <button aria-label="历史记录与设置" :disabled="busy" @click="historyList">{{ historyMode?'对话':'历史' }}</button>
          <button v-if="!phone" aria-label="收起" class="wg-x" @click="close()">×</button>
        </header>
        <div v-if="historyMode" class="wg-scroll">
          <div class="wg-row"><b>近期对话 · 30 天</b><button v-if="sessions.length" @click="remove()">清空记录</button></div>
          <p v-if="!sessions.length">暂无历史对话</p>
          <div v-for="s in sessions" :key="s.id" class="wg-row">
            <button class="wg-session" @click="load(s.id)">{{ s.title }}</button>
            <button @click="remove(s.id)">删除</button>
          </div>
          <div class="wg-row"><button @click="reset">恢复默认位置</button>
            <button v-if="token" @click="close();hidden=true">暂时隐藏</button></div>
          <p v-if="token">隐藏后可从{{ role==='CUSTOMER'?'「我的」':'账号菜单' }}重新打开。</p>
        </div>
        <div v-else ref="log" class="wg-scroll" aria-live="polite" @scroll.passive="onScroll">
          <div v-if="!messages.length" class="wg-welcome">
            <img v-if="!broken" :src="avatar" alt="" />
            <strong>你好，我是翼小递</strong>
            <p>{{ welcome }}</p>
            <button v-for="q in examples" :key="q" @click="send(q)">{{ q }} <span>↗</span></button>
          </div>
          <article v-for="(m,i) in messages" :key="i" :class="m.speaker">
            <div class="wg-text"><template v-for="(part,k) in (m.content||status).split(/(\*\*[^*\n]+\*\*)/g)" :key="k"><strong v-if="k%2">{{ part.slice(2,-2) }}</strong><template v-else>{{ part }}</template></template></div>
            <button v-for="(card,j) in m.cards" :key="j" class="wg-card" :disabled="busy" @click="cardClick(card,i)">
              <b>{{ card.title }}</b><span>{{ card.detail }}</span>
              <em>{{ ({order:'查看订单与轨迹',dish:'查看菜品',select:'咨询此单',candidate:'查看推荐',dispatch:'查看候选机'} as Record<string,string>)[card.type] || '打开页面' }} →</em>
            </button>
            <div v-if="m.speaker==='assistant' && m.content && !busy" class="wg-tools">
              <span>{{ m.state==='CLOUD'?'DeepSeek':m.state==='LOCAL'?'平台帮助':'' }}</span>
              <button @click="copy(m.content)">复制</button>
              <button v-if="i===messages.length-1 && i>0" @click="send(messages[i-1].content,messages[i-1].order)">{{ m.state==='ERROR'?'重试':'重新生成' }}</button>
            </div>
          </article>
        </div>
        <button v-if="!follow && !historyMode" class="wg-latest" @click="latest">↓ 回到最新</button>
        <button v-if="notice" class="wg-notice" @click="notice=''">{{ notice }} ×</button>
        <footer v-if="!historyMode">
          <button v-if="current" class="wg-order" @click="current=undefined">正在咨询订单 #{{ current }} ×</button>
          <div class="wg-compose">
            <textarea ref="input" v-model="draft" maxlength="1000" rows="2" placeholder="给翼小递发消息…" aria-label="咨询内容" @keydown="keydown"></textarea>
            <button v-if="busy" @click="stop">停止</button>
            <button v-else :disabled="!draft.trim()" @click="send()">发送</button>
          </div>
          <small>{{ cloud?'AI 回答仅供参考，请勿输入个人信息':'仅查询与解释，业务操作需本人确认' }}</small>
        </footer>
      </section>
    </div>
  </Teleport>
</template>
<style scoped src="./assistant.css"></style>
