/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 生产 / 开发统一 API 前缀，默认 /api/v1 */
  readonly VITE_API_BASE?: string
  /** 仅开发环境：Vite 代理目标，默认 http://localhost:8080 */
  readonly VITE_API_TARGET?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
