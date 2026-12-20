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
