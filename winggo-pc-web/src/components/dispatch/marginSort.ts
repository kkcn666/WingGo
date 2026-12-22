/// <reference types="@webgpu/types" />
import type { CandidateVO } from '../../api/types'

export type SortMode = 'rank' | 'battery' | 'payload'
export function margin(c: CandidateVO, mode: Exclude<SortMode, 'rank'>) {
  return mode === 'battery'
    ? Math.round((c.batteryPercent - c.requiredEnergy) * 1e6) / 1e6
    : c.remainingPayloadGrams - c.orderWeightGrams
}

// Each dispatch compares disjoint pairs. Dispatch boundaries synchronize stages.
const shader = `
struct Entry { eligible: u32, score: f32, idx: u32, pad: u32 }
@group(0) @binding(0) var<storage, read_write> rows: array<Entry>;
@group(0) @binding(1) var<uniform> stage: vec2u;
fn before(a: Entry, b: Entry) -> bool {
  if (a.eligible != b.eligible) { return a.eligible > b.eligible; }
  if (a.score != b.score) { return a.score > b.score; }
  return a.idx < b.idx;
}
@compute @workgroup_size(128)
fn main(@builtin(global_invocation_id) id: vec3u) {
  let i = id.x;
  let j = i ^ stage.y;
  if (j <= i || j >= arrayLength(&rows)) { return; }
  let a = rows[i];
  let b = rows[j];
  if (before(b,a) == ((i & stage.x) == 0u)) {
    rows[i] = b;
    rows[j] = a;
  }
}`

async function initialize() {
  const adapter = await navigator.gpu.requestAdapter()
  if (!adapter) throw Error('WebGPU unavailable')
  const device = await adapter.requestDevice()
  void device.lost.then(() => { engine = undefined })
  const layout = device.createBindGroupLayout({ entries: [
    { binding: 0, visibility: GPUShaderStage.COMPUTE, buffer: { type: 'storage' } },
    { binding: 1, visibility: GPUShaderStage.COMPUTE, buffer: { hasDynamicOffset: true } },
  ] })
  const pipeline = await device.createComputePipelineAsync({
    layout: device.createPipelineLayout({ bindGroupLayouts: [layout] }),
    compute: { module: device.createShaderModule({ code: shader }), entryPoint: 'main' },
  })
  return { device, pipeline, layout }
}
let engine: ReturnType<typeof initialize> | undefined

async function gpuOrder(rows: CandidateVO[], scores: number[]) {
  const { device, pipeline, layout } = await (engine ??= initialize())
  const n = 2 ** Math.ceil(Math.log2(rows.length))
  const data = new Uint32Array(n * 4)
  const floats = new Float32Array(data.buffer)
  rows.forEach((row, i) => {
    data[i*4] = row.eligible ? 2 : 1 // zero reserved for padding
    floats[i*4+1] = scores[i]
    data[i*4+2] = i
  })
  const stride = device.limits.minUniformBufferOffsetAlignment
  const stages: number[] = []
  for (let width = 2; width <= n; width *= 2) {
    for (let gap = width/2; gap; gap >>= 1) stages.push(width, gap)
  }
  const params = new Uint32Array(stages.length/2 * stride/4)
  stages.forEach((v,i) => { params[(i>>1)*stride/4 + i%2] = v })
  const buffers: GPUBuffer[] = []
  function allocate(size: number, usage: number) {
    const buffer = device.createBuffer({ size, usage })
    buffers.push(buffer)
    return buffer
  }
  try {
    const U = GPUBufferUsage
    const input = allocate(data.byteLength, U.STORAGE | U.COPY_DST | U.COPY_SRC)
    const output = allocate(data.byteLength, U.MAP_READ | U.COPY_DST)
    const uniform = allocate(params.byteLength, U.UNIFORM | U.COPY_DST)
    device.queue.writeBuffer(input, 0, data)
    device.queue.writeBuffer(uniform, 0, params)
    const group = device.createBindGroup({ layout, entries: [
      { binding: 0, resource: { buffer: input } },
      { binding: 1, resource: { buffer: uniform, size: 8 } },
    ] })
    const encoder = device.createCommandEncoder()
    const pass = encoder.beginComputePass()
    pass.setPipeline(pipeline)
    for (let i = 0; i < stages.length/2; i++) {
      pass.setBindGroup(0, group, [i*stride])
      pass.dispatchWorkgroups(Math.ceil(n/128))
    }
    pass.end()
    encoder.copyBufferToBuffer(input, 0, output, 0, data.byteLength)
    device.queue.submit([encoder.finish()])
    await output.mapAsync(GPUMapMode.READ)
    const result = new Uint32Array(output.getMappedRange())
    return rows.map((_,i) => result[i*4+2])
  } finally {
    buffers.forEach(buffer => buffer.destroy())
  }
}

export async function orderByMargin(rows: CandidateVO[], mode: Exclude<SortMode, 'rank'>) {
  const scores = rows.map(c => margin(c, mode))
  const compare = (i: number, j: number) =>
    Number(rows[j].eligible) - Number(rows[i].eligible) || scores[j] - scores[i] || i-j
  if (rows.length >= 4096 && rows.length <= 1048576 && globalThis.navigator?.gpu) {
    try {
      const ids = await gpuOrder(rows, scores)
      // Reject incomplete results and any float32 ordering differences.
      const seen = new Uint8Array(rows.length)
      if (ids.every((id,i) => {
        if (id >= rows.length || seen[id] || (i && compare(ids[i-1],id) > 0)) return false
        seen[id] = 1
        return true
      })) return { rows: ids.map(i => rows[i]), backend: 'WebGPU' }
    } catch { /* Device unavailable or lost. Use the same ordering locally. */ }
  }
  return { rows: rows.map((_,i) => i).sort(compare).map(i => rows[i]), backend: 'CPU' }
}
