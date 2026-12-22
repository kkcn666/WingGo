#!/usr/bin/env node
/**
 * 翼递 WingGo · PC 端构建入口（npm run build）
 *
 * 依次执行与契约一致的构建链：
 *   1) vue-tsc --noEmit -p tsconfig.json        —— SFC + TS 全量类型检查
 *   2) tsc --noEmit -p tsconfig.node.json       —— vite.config.ts 类型检查
 *   3) vite build                               —— 生产构建（dist/）
 *
 * 环境说明：本机 Windows 的系统 %TEMP% 目录存在清理/防病毒策略，esbuild 在清理其临时文件时会偶发
 * `remove C:\Users\...\Temp\esbuild-xxx: Access is denied.`（与源码无关）。这里把 TEMP/TMP 隔离到工程内
 * `.tmp-build/` 后再执行完全相同的三条命令，保证构建可重复；在普通环境也可直接运行 `npm run build:raw`。
 */
import { spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, rmSync } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const localTmp = path.join(root, '.tmp-build')
mkdirSync(localTmp, { recursive: true })
const env = { ...process.env, TEMP: localTmp, TMP: localTmp }

const steps = [
  { name: 'vue-tsc 类型检查（src + SFC）', bin: 'node_modules/vue-tsc/bin/vue-tsc.js', args: ['--noEmit', '-p', 'tsconfig.json'] },
  { name: 'tsc 类型检查（vite.config.ts）', bin: 'node_modules/typescript/bin/tsc', args: ['--noEmit', '-p', 'tsconfig.node.json'] },
  { name: 'vite 生产构建', bin: 'node_modules/vite/bin/vite.js', args: ['build'] },
]

let code = 0
for (const step of steps) {
  const bin = path.join(root, step.bin)
  if (!existsSync(bin)) {
    console.error(`[build] 缺少依赖 ${step.bin}，请先执行 npm install`)
    code = 1
    break
  }
  console.log(`\n[build] ▶ ${step.name}`)
  const result = spawnSync(process.execPath, [bin, ...step.args], {
    cwd: root,
    env,
    stdio: 'inherit',
  })
  if (result.error) {
    console.error(`[build] ${step.name} 启动失败：${result.error.message}`)
    code = 1
    break
  }
  if (result.status !== 0) {
    code = result.status ?? 1
    break
  }
}

try {
  if (existsSync(localTmp)) rmSync(localTmp, { recursive: true, force: true })
} catch {
  /* 临时目录清理失败不影响构建结果 */
}

if (code !== 0) {
  console.error('\n[build] ✗ 构建失败，请查看上方错误信息')
  process.exit(code)
}
console.log('\n[build] ✓ 类型检查与生产构建全部通过，产物位于 dist/')
