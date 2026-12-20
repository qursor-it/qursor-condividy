// Soft knee above half scale, as AlarmPlayer.soft on the master.
export const soft = v => Math.abs(v) <= .5 ? v : Math.sign(v) * (.5 + .5 * Math.tanh((Math.abs(v) - .5) / .5))

export const pingInterval = count => count < 60 ? 10 : 80

export class Clock {
  samples = []
  offset = null
  rtt = null
  drift = 0

  serverTime(now) {
    return now + this.offset + (now - this.samples[this.samples.length - 1].time) * this.drift
  }

  add(t0, t1, t2, t3) {
    const rtt = (t3 - t0) - (t2 - t1)
    if (![t0, t1, t2, t3].every(Number.isFinite) || t2 < t1 || t3 < t0 ||
        rtt < -1 || rtt > 200) return
    this.samples.push({time:t3, upper:t1-t0, lower:t2-t3})
    while (this.samples[0].time < t3 - 60000) this.samples.shift()
    const age = t3 - this.samples[0].time
    if (this.samples.length < 5 || age < 350) return
    // Each direction bounds the offset independently. Remove drift before comparing delays.
    const bounds = (from, to) => {
      let high = Infinity, low = -Infinity
      for (let i=from; i<to; i++) {
        const s = this.samples[i]
        const correction = (t3 - s.time) * this.drift
        high = Math.min(high, s.upper + correction)
        low = Math.max(low, s.lower + correction)
      }
      return {offset:(high + low)/2, rtt:Math.max(0, high - low)}
    }
    const n = this.samples.length
    if (age > 5000 && n > 20) {
      const mid = Math.floor(n/2)
      const delta = bounds(mid,n).offset - bounds(0,mid).offset
      this.drift = Math.max(-.0004, Math.min(.0004, this.drift + .1 * delta / age))
    }
    const estimate = bounds(0,n)
    this.offset = estimate.offset
    this.rtt = estimate.rtt
  }
}


export class Scheduler {
  next = null
  bias = 0

  target(pts, server, audio, trim) {
    return audio + (pts + trim - server) / (1 + this.bias)
  }

  schedule(target, now) {
    if (!Number.isFinite(target) || target < now + 8 || target > now + 2000) return null
    // Integrate persistent phase error to track the audio oscillator within ±400 ppm.
    const start = this.next === null || this.next < now + 5 || target - this.next > 30
      ? target : this.next
    const error = start - target
    this.bias = Math.max(-.0004, Math.min(.0004, this.bias + error * .000002))
    const rate = 1 + Math.max(-.004, Math.min(.004, this.bias + error / 800))
    this.next = start + 40 / rate
    return {start, rate}
  }
}

const STEPS = [7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767]
const STEP_INDEX = [-1,-1,-1,-1,2,4,6,8]

// IMA ADPCM wire packet (972 bytes) -> 1920 float samples; see the contract for the layout.
export function decodeAdpcm(view) {
  let pred = view.getInt16(8, true)
  let index = Math.min(88, view.getUint8(10))
  const out = new Float32Array(1920)
  for (let i = 0; i < 1920; i++) {
    const byte = view.getUint8(12 + (i >> 1))
    const code = i & 1 ? byte >> 4 : byte & 15
    const step = STEPS[index]
    let diff = step >> 3
    if (code & 4) diff += step
    if (code & 2) diff += step >> 1
    if (code & 1) diff += step >> 2
    pred = Math.max(-32768, Math.min(32767, code & 8 ? pred - diff : pred + diff))
    index = Math.max(0, Math.min(88, index + STEP_INDEX[code & 7]))
    out[i] = pred / 32768
  }
  return out
}
