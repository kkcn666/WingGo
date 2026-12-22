import { orderByMargin } from '../src/components/dispatch/marginSort.ts'
export async function verify() {
  const rows = Array.from({length: 5003}, (_,i) => ({
    eligible: i%3 !== 0, batteryPercent: i%101, requiredEnergy: i%17 + .25,
    remainingPayloadGrams: i%137, orderWeightGrams: 57
  }))
  const results = []
  for (const mode of ['battery','payload']) {
    const score = c => mode === 'battery' ? c.batteryPercent-c.requiredEnergy : c.remainingPayloadGrams-c.orderWeightGrams
    const expected = rows.slice().sort((a,b) => b.eligible-a.eligible || score(b)-score(a))
    const result = await orderByMargin(rows,mode)
    if (result.rows.length !== rows.length || expected.some((c,i) => result.rows[i] !== c)) throw Error(mode)
    results.push(mode+' '+result.backend)
  }
  return results
}
if (import.meta.main) console.log(await verify())
