import { onScopeDispose } from 'vue'

export interface PollerOptions {
  /** 轮询间隔，默认 2000ms。 */
  interval?: number
  /** 每次轮询执行的任务；错误请自行捕获并更新页面状态。 */
  run: () => Promise<void>
  /** 动态判断是否继续：终态 / 无进行中订单 / 弹窗操作中 时返回 false。 */
  shouldRun: () => boolean
}

export interface PollerController {
  start: () => void
  stop: () => void
  /** 重置计时器（页面状态变化后调用，例如切 Tab、动作完成后）。 */
  restart: () => void
  /** 立即执行一次并重排计时器。 */
  trigger: () => void
  isActive: () => boolean
}

/**
 * 页面可见性感知的串行轮询器：
 * - 使用 setTimeout 链，上一次任务结束后才安排下一次，避免请求堆叠；
 * - `document.hidden` 时暂停并清除计时器，重新可见时立即补一次刷新后恢复；
 * - `shouldRun()` 变为 false 时自然停止；不会在组件卸载（作用域销毁）后继续。
 */
export function usePoller(options: PollerOptions): PollerController {
  const interval = options.interval ?? 2000
  let timer: ReturnType<typeof setTimeout> | null = null
  let active = false
  let busy = false
  let epoch = 0

  const clearTimer = (): void => {
    if (timer !== null) {
      clearTimeout(timer)
      timer = null
    }
  }

  const canPoll = (): boolean => active && !document.hidden && options.shouldRun()

  const schedule = (): void => {
    clearTimer()
    if (!canPoll()) return
    const currentEpoch = epoch
    timer = setTimeout(() => {
      timer = null
      if (active && currentEpoch === epoch) void tick()
    }, interval)
  }

  const tick = async (): Promise<void> => {
    if (!canPoll()) return
    if (busy) {
      schedule()
      return
    }
    const currentEpoch = epoch
    busy = true
    try {
      await options.run()
    } catch {
      // run 内部负责记录错误；轮询器保持节奏继续尝试
    } finally {
      busy = false
    }
    if (active && currentEpoch === epoch && !document.hidden) schedule()
  }

  const onVisibilityChange = (): void => {
    if (!active) return
    if (document.hidden) {
      clearTimer()
    } else if (options.shouldRun()) {
      clearTimer()
      void tick()
    }
  }

  const start = (): void => {
    if (active) return
    active = true
    epoch += 1
    document.addEventListener('visibilitychange', onVisibilityChange)
    schedule()
  }

  const stop = (): void => {
    if (!active) return
    active = false
    epoch += 1
    clearTimer()
    document.removeEventListener('visibilitychange', onVisibilityChange)
  }

  const restart = (): void => {
    if (!active) return
    epoch += 1
    clearTimer()
    schedule()
  }

  const trigger = (): void => {
    if (!active || document.hidden) return
    clearTimer()
    if (busy) {
      schedule()
      return
    }
    void tick()
  }

  onScopeDispose(stop)

  return { start, stop, restart, trigger, isActive: () => active }
}
