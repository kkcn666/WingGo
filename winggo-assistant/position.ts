import { computed, nextTick, onMounted, onUnmounted, ref, watch, type Ref } from 'vue'

type Point = { x: number; y: number }
const clamp = (v: number, max: number, min = 12) => Math.max(min, Math.min(v, max))
const obstacles = '.cart-fab,.dish-card__add,.el-dialog,.el-drawer,.van-popup,.wg-btn--primary,.tabbar-wrap,.dispatch-jump,.leaflet-control,.od-bar,.cart-bar,.checkout-bar,.review-bar,.address-bar,.dish-bar,.van-submit-bar,.el-backtop'

export function usePosition(identity: () => string, route: () => string, open: Ref<boolean>, toggle: () => void) {
  const phone = ref(innerWidth < 768)
  const size = computed(() => phone.value ? 60 : 80)
  const box = ref({ w: innerWidth, h: innerHeight, top: 0 })
  const spot = ref({ x: 0, y: 0 })
  const panel = ref<Point>()
  const moving = ref(false)
  const hint = ref(false)
  const key = computed(() => 'winggo:help:' + identity() + (phone.value ? ':phone' : ':pc'))
  let drag: { id:number; start:Point; origin:Point; title:boolean } | undefined
  let ignoreClick = false
  function activate(event: MouseEvent) {
    if (!event.detail || !ignoreClick) toggle()
    ignoreClick=false
  }
  let timer = 0
  let frame = 0
  const panelSize = computed(() => ({ w: Math.min(400, box.value.w - 24), h: Math.min(608, box.value.h - 24) }))
  function fit(p: Point, title: boolean) {
    const { w, h } = title ? panelSize.value : { w: size.value, h: size.value }
    return { x: clamp(p.x, box.value.w - w - 12), y: clamp(p.y, box.value.h - h - 12) }
  }
  const chatStyle = computed(() => {
    const { w,h,top } = box.value
    if (phone.value) return { left:'0', top:top+'px', width:w+'px', height:h+'px' }
    const x = spot.value.x > w/2 ? spot.value.x - panelSize.value.w - 10 : spot.value.x + size.value + 10
    const p = fit(panel.value ?? { x, y:spot.value.y+size.value-panelSize.value.h }, true)
    return { left:p.x+'px', top:(top+p.y)+'px', width:panelSize.value.w+'px', height:panelSize.value.h+'px' }
  })
  function free(p: Point) {
    const s = size.value
    const blocks = Array.from(document.querySelectorAll(obstacles), el => el.getBoundingClientRect()).filter(r => r.width && r.height)
    const candidates = [fit(p,false)]
    for (const r of blocks) {
      candidates.push(...[{x:p.x,y:r.top-s-12},{x:p.x,y:r.bottom+12},{x:r.left-s-12,y:p.y},{x:r.right+12,y:p.y}].map(v => fit(v,false)))
    }
    const distance = (v:Point) => Math.hypot(v.x-p.x,v.y-p.y)
    return candidates.sort((a,b) => distance(a)-distance(b)).find(v =>
      !blocks.some(r => v.x+s+4>r.left && v.x-4<r.right && v.y+s+4>r.top && v.y-4<r.bottom)) ?? fit(p,false)
  }
  function layout() {
    if (drag) return
    phone.value = innerWidth < 768
    const v = window.visualViewport
    const w = v?.width ?? innerWidth, h = v?.height ?? innerHeight
    box.value = { w, h, top:v?.offsetTop ?? 0 }
    let p = { x:w-size.value-18, y:h-size.value-(phone.value ? 108 : 36) }
    try {
      const pos = JSON.parse(localStorage.getItem(key.value) || 'null')
      if (Number.isFinite(pos?.x) && Number.isFinite(pos?.y)) p = {x:pos.x*w,y:pos.y*h}
    } catch { /* storage may be disabled */ }
    spot.value = free(p)
  }
  function refresh() { cancelAnimationFrame(frame); frame = requestAnimationFrame(layout) }
  function reset() {
    try { localStorage.removeItem(key.value) } catch { /* private browsing */ }
    panel.value = undefined
    layout()
  }
  function down(e:PointerEvent, title=false) {
    if (drag || !e.isPrimary || e.button !== 0 || (title && (phone.value || (e.target as Element).closest('button')))) return
    ignoreClick=false
    hint.value = false
    const el = e.currentTarget as HTMLElement
    el.setPointerCapture(e.pointerId)
    const rect = el.getBoundingClientRect()
    drag = {id:e.pointerId,start:{x:e.clientX,y:e.clientY},origin:title ? {x:rect.left,y:rect.top-box.value.top} : spot.value,title}
  }
  function move(e:PointerEvent) {
    if (!drag || e.pointerId !== drag.id) return
    const dx = e.clientX-drag.start.x, dy = e.clientY-drag.start.y
    if (!moving.value && Math.hypot(dx,dy)<=6) return
    moving.value = true
    ignoreClick=true
    const p = fit({x:drag.origin.x+dx,y:drag.origin.y+dy},drag.title)
    if (drag.title) panel.value=p
    else spot.value=p
  }
  function cancel(e?:PointerEvent) {
    if (e && e.pointerId !== drag?.id) return
    drag=undefined
    moving.value=false
    refresh()
  }
  function up(e:PointerEvent) {
    if (!drag || drag.id !== e.pointerId) return
    move(e)
    if (!drag.title && moving.value) {
      const { w,h } = box.value
      const p = spot.value
      if (p.x<=24) p.x=12
      if (p.x+size.value>=w-24) p.x=w-size.value-12
      spot.value=free(p)
      try { localStorage.setItem(key.value,JSON.stringify({x:spot.value.x/w,y:spot.value.y/h})) } catch { /* session only */ }
      panel.value=undefined
    }
    moving.value=false
    drag=undefined
  }
  const observer = new MutationObserver(records => {
    if (records.some(r => !(r.target as Element).closest?.('.wg-ai'))) refresh()
  })
  watch([key,route], () => nextTick(refresh))
  onMounted(() => {
    layout()
    observer.observe(document.body,{subtree:true,childList:true})
    try {
      if (!localStorage.getItem('winggo:help:seen') && !open.value) {
        localStorage.setItem('winggo:help:seen','1')
        hint.value=true
        timer=window.setTimeout(() => hint.value=false,3500)
      }
    } catch { /* optional hint */ }
    window.addEventListener('resize',refresh)
    window.addEventListener('scroll',refresh,true)
    window.visualViewport?.addEventListener('resize',refresh)
    window.visualViewport?.addEventListener('scroll',refresh)
    window.addEventListener('blur',cancelBlur)
  })
  function cancelBlur() { cancel() }
  onUnmounted(() => {
    observer.disconnect()
    cancelAnimationFrame(frame)
    clearTimeout(timer)
    window.removeEventListener('resize',refresh)
    window.removeEventListener('scroll',refresh,true)
    window.visualViewport?.removeEventListener('resize',refresh)
    window.visualViewport?.removeEventListener('scroll',refresh)
    window.removeEventListener('blur',cancelBlur)
  })
  return { activate, phone, spot, moving, hint, down, move, up, cancel, reset, chatStyle }
}
