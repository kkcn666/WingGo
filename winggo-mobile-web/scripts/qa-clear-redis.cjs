/* eslint-disable no-console */
/**
 * QA 收尾小工具：通过 TCP 直连 Redis（避免经过 WSL 网络转发）删除 `winggo:*` 缓存键。
 * 仅用于真实联调后的清理；不修改数据库。用法：node scripts/qa-clear-redis.cjs [host] [port]
 */
const net = require('node:net')

const host = process.argv[2] || process.env.QA_REDIS_HOST || '127.0.0.1'
const port = Number(process.argv[3] || process.env.QA_REDIS_PORT || 6379)
const pattern = process.env.QA_REDIS_PATTERN || 'winggo:*'

// Lua：SCAN 风格地逐批清理 winggo:*（EVAL 内 KEYS 在本地演示 Redis 可接受）
const lua = [
  "local k = redis.call('keys', ARGV[1])",
  'for i = 1, #k do redis.call(\'del\', k[i]) end',
  'return #k',
].join('\n')

// EVAL lua numkeys(0) key... ; ARGV[1] = pattern
const payload = `*4\r\n$4\r\nEVAL\r\n$${Buffer.byteLength(lua)}\r\n${lua}\r\n$1\r\n0\r\n$${Buffer.byteLength(pattern)}\r\n${pattern}\r\n`

const socket = net.connect(port, host, () => socket.write(payload))
let data = ''
const timer = setTimeout(() => {
  console.error('redis clear timeout')
  process.exit(2)
}, 8000)
socket.on('data', (chunk) => {
  data += chunk.toString('utf8')
  if (data.includes('\r\n')) {
    clearTimeout(timer)
    const firstLine = data.split('\r\n')[0]
    console.log(`redis EVAL deleted ~${firstLine.replace(/^:/, '')} key(s) matching ${pattern} at ${host}:${port}`)
    socket.end()
  }
})
socket.on('error', (error) => {
  clearTimeout(timer)
  console.error('redis tcp error:', error.message)
  process.exit(1)
})
