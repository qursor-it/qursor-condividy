import test from 'node:test'
import assert from 'node:assert/strict'
import { Clock, Scheduler, pingInterval } from '../web/sync.js'

function simulate(seed, origin, cpuPPM, audioPPM, latency, reported, profile = {}) {
  function random() {
    seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0
    return seed / 2 ** 32
  }
  const delay = () => 2 + random() * (profile.jitter ?? 12) + (random() < .05 ? 140 : 0)
  const local = t => origin + t * (1 + cpuPPM / 1e6)
  const audioRate = 1 + audioPPM / 1e6
  const trim = reported - latency + (profile.residual ?? 0)
  const clock = new Clock()
  const scheduler = new Scheduler()
  const played = []
  let end
  let nextPing = 0, count = 0
  let received = 0
  const queue = []
  for (let t = 0; t < 600_000; t += 40) {
    // Pong e PCM condividono una connessione ordinata.
    while (nextPing <= t) {
      const t1 = nextPing + delay() + (profile.asymmetry ?? 0)
      queue.push({ t0: local(nextPing), t1, sent: t1 + random() * 2 })
      nextPing += pingInterval(++count)
    }
    queue.push({ sent: t, pts: t + 650 })
    queue.sort((a,b) => a.sent - b.sent)
    while (queue.length && queue[0].sent <= t) {
      const { sent, t0, t1, pts } = queue.shift()
      received = Math.max(received, sent + delay())
      if (!pts) {
        clock.add(t0, t1, sent, local(received))
        continue
      }
      if (t < 1000) continue
      assert.ok(Number.isFinite(clock.offset))
      const now = received * audioRate
      const stamp = now - reported + (profile.noise ?? 0) * Math.sin(t * .023)
      const target = scheduler.target(pts, clock.serverTime(local(received)), stamp, trim)
      const frame = scheduler.schedule(target, now)
      assert.ok(frame && frame.start >= now && frame.rate > 0)
      if (end !== undefined) assert.ok(Math.abs(frame.start - end) < .001)
      end = frame.start + 40 / frame.rate
      played.push(frame.start / audioRate + latency - pts)
    }
  }
  return played
}

test('10 minuti di PCM, quattro dispositivi calibrati, jitter e deriva indipendente', t => {
  const clients = [
    simulate(1, 0, 0, 0, 18, 18),
    simulate(2, 54000, 115, -80, 145, 0),
    simulate(3, 500, -120, 75, 92, 40),
    simulate(4, 800000, 55, 120, 65, 80),
  ]
  const spread = clients[0].map((_, i) => {
    const errors = clients.map(c => c[i])
    return Math.max(...errors) - Math.min(...errors)
  }).sort((a,b) => a - b)
  assert.equal(spread.length, 14975)
  t.diagnostic('Scarto tra primo e ultimo speaker (ms) ' +
    [.5, .95, .99, 1].map(q => 'p' + q * 100 + '=' + spread[Math.floor((spread.length-1)*q)].toFixed(2)).join(' '))
  assert.ok(spread.at(-1) < 1)
})

test('Altri 12 clock, jitter variabile e timestamp audio rumorosi', t => {
  for (const jitter of [4, 12, 24]) {
    const clients = [0,1,2,3].map(i => simulate(101+jitter+i, 3000*i, 100*i-150,
      120-80*i, 80, 50, {jitter, noise: 2}))
    const worst = Math.max(...clients[0].map((_, i) => {
      const times = clients.map(c => c[i])
      return Math.max(...times) - Math.min(...times)
    }))
    t.diagnostic(`Jitter ${jitter} ms, massimo ${worst.toFixed(2)} ms`)
    assert.ok(worst < 5)
  }
})

test('Il ritardo hardware residuo e le tratte asimmetriche restano misurabili', t => {
  const errors = simulate(81, 1000, 60, -95, 120, 55, {asymmetry: 6, residual: -2})
  const mean = errors.reduce((a,b) => a+b) / errors.length
  t.diagnostic(`Errore medio con 6 ms extra in salita e trim errato di −2 ms = ${mean.toFixed(2)} ms`)
  assert.ok(Math.abs(mean + 5) < .3)
})

test('offset positivo, tempo di elaborazione escluso e pong anomalo', () => {
  const clock = new Clock()
  for (let i = 0; i < 10; i++) {
    const t = i * 100
    clock.add(t, t + 505, t + 508, t + 13)
    if (i < 4) assert.equal(clock.offset, null)
  }
  assert.equal(clock.offset, 500)
  assert.equal(clock.rtt, 10)
  clock.add(1000, 1505, 1508, 1300)
  assert.equal(clock.offset, 500)
})

test('un blocco scaduto non compromette il successivo', () => {
  const scheduler = new Scheduler()
  assert.equal(scheduler.schedule(40, 200), null)
  assert.equal(scheduler.schedule(850, 200).start, 850)
})
