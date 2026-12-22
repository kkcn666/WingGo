import { useRouter } from 'vue-router'

/**
 * 返回上一页；若当前是直接打开的深链（无站内历史），回退到指定页面。
 */
export function useBack(fallback = '/home'): () => void {
  const router = useRouter()
  return () => {
    const state = window.history.state as { back?: string | null } | null
    if (state && state.back) {
      router.back()
    } else {
      void router.replace(fallback)
    }
  }
}
