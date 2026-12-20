import test from 'node:test'
import assert from 'node:assert/strict'
import { decodeAdpcm, soft } from '../web/sync.js'

const STEPS = [7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767]
const IDX = [-1,-1,-1,-1,2,4,6,8]

function encode(pcm, index = 0) {
  const buf = new ArrayBuffer(972), v = new DataView(buf)
  let pred = pcm[0]
  v.setFloat64(0, 123.5, true); v.setInt16(8, pred, true); v.setUint8(10, index)
  for (let i = 0; i < 1920; i++) {
    const step = STEPS[index]
    let delta = pcm[i] - pred, code = 0
    if (delta < 0) { code = 8; delta = -delta }
    if (delta >= step) { code |= 4; delta -= step }
    if (delta >= step >> 1) { code |= 2; delta -= step >> 1 }
    if (delta >= step >> 2) code |= 1
    let diff = step >> 3
    if (code & 4) diff += step
    if (code & 2) diff += step >> 1
    if (code & 1) diff += step >> 2
    pred = Math.max(-32768, Math.min(32767, code & 8 ? pred - diff : pred + diff))
    index = Math.max(0, Math.min(88, index + IDX[code & 7]))
    const k = 12 + (i >> 1)
    v.setUint8(k, v.getUint8(k) | (i & 1 ? code << 4 : code))
  }
  return v
}

test('hand-computed vector', () => {
  const v = new DataView(new ArrayBuffer(972))
  v.setUint8(12, 0x07); v.setUint8(13, 0x8f) // codes 7,0,F,8
  const out = Array.from(decodeAdpcm(v).slice(0, 4), x => x * 32768)
  assert.deepEqual(out, [11, 13, -12, -15])
})

test('sine round trip SNR > 20 dB', () => {
  const pcm = Array.from({length: 1920}, (_, i) => Math.round(12000 * Math.sin(2 * Math.PI * 440 * i / 48000)))
  const out = decodeAdpcm(encode(pcm))
  let sig = 0, err = 0
  pcm.forEach((p, i) => { sig += p * p; err += (p - out[i] * 32768) ** 2 })
  assert.ok(10 * Math.log10(sig / err) > 20)
})

test('soft knee matches the master curve', () => {
  assert.equal(soft(.3), .3)
  assert.equal(soft(-.8), -soft(.8))
  assert.ok(soft(2) < 1 && soft(2) > .9)
  assert.ok(Math.abs(soft(.8) - (.5 + .5 * Math.tanh(.6))) < 1e-12)
})
