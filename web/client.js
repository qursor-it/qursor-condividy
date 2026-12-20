import {Clock, Scheduler, pingInterval, decodeAdpcm, soft} from './sync.js'

const params = new URLSearchParams(location.search)
const join = document.querySelector('#join')
const state = document.querySelector('#state')
const stats = document.querySelector('#stats')
const slider = document.querySelector('#trim')
const value = document.querySelector('#value')
const pending = new Set()
const wave = document.querySelector('#wave')
const now = document.querySelector('#now'), cover = document.querySelector('#cover')
const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches
const queue = []
let audio, gain, socket, clock, scheduler, timer, lastPong, wake
let volume = 1, glow = 0
let trim = 0
let latency = 0

const ua = navigator.userAgent
const name = (/iPhone/.test(ua) ? 'iPhone' : /iPad/.test(ua) ? 'iPad' : /SM-|Samsung/i.test(ua) ? 'Samsung'
  : ua.match(/Android[^;)]*;\s*([^;)]+?)(?:\s+Build|[;)])/)?.[1] || (/Android/.test(ua) ? 'Android' : 'Browser')).slice(0, 24)
document.querySelector('#name').textContent = name

// Condividy logo: 32 curves crossing at the centre; its height follows the music.
for (let i = 0; i < 32; i++) {
  const line = document.createElementNS(wave.namespaceURI, 'path'), t = i / 31
  line.setAttribute('d', `M 2 ${104-14*t} C 74 ${103+80*t}, 95 ${-150+350*t}, 180 101 S 286 ${-45+285*t}, 358 ${95+18*t}`)
  line.setAttribute('stroke', `hsl(${154+33*t},80%,${73-32*t}%)`)
  wave.firstElementChild.append(line)
}

function flush() {
  pending.forEach(node => node.stop())
  pending.clear()
  queue.length = 0
  scheduler = new Scheduler()
}

function play(data) {
  if ((data.byteLength !== 3848 && data.byteLength !== 972) || clock.offset === null || audio.state !== 'running') return
  const view = new DataView(data)
  const pts = view.getFloat64(0, true)
  const stamp = audio.getOutputTimestamp?.()
  const now = audio.currentTime * 1000
  const local = performance.now()
  // Map the physical output clock to performance.now when the browser exposes it.
  const origin = stamp?.contextTime > 0 && stamp.performanceTime > 0
    ? stamp.contextTime * 1000 - stamp.performanceTime
    : now - local - 1000 * ((audio.outputLatency || 0) + (audio.baseLatency || 0))
  const target = scheduler.target(pts, clock.serverTime(local), origin + local, trim)
  const plan = scheduler.schedule(target, now)
  latency = Math.max(0, now - local - origin)
  if (!plan) return
  const buffer = audio.createBuffer(1, 1920, 48000)
  const samples = buffer.getChannelData(0)
  if (data.byteLength === 972) samples.set(decodeAdpcm(view))
  else for (let i = 0; i < samples.length; i++) samples[i] = view.getInt16(8 + i*2, true) / 32768
  let sum = 0
  for (let i = 0; i < samples.length; i++) sum += samples[i] * samples[i]
  queue.push({time: plan.start / 1000, level: Math.min(1, Math.sqrt(sum / samples.length) * 4)})
  const node = audio.createBufferSource()
  node.buffer = buffer
  node.playbackRate.value = plan.rate
  node.connect(gain)
  node.onended = () => pending.delete(node)
  node.start(plan.start / 1000)
  pending.add(node)
}

function report() {
  const running = audio.state === 'running'
  document.body.classList.toggle('joined', running)
  join.hidden = running
  state.textContent = !running ? 'Audio sospeso' : clock.offset === null ? 'Sincronizzazione…'
    : pending.size ? 'In ascolto' : 'In attesa del master'
  if (clock.offset === null) return
  stats.textContent = 'RTT min ' + clock.rtt.toFixed(1).replace('.', ',') + ' ms · Uscita stimata ' + Math.round(latency) + ' ms'
  if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({
    type:'status', state: !running ? 'paused' : pending.size ? 'playing' : 'waiting',
    rtt:clock.rtt, offset:clock.offset, trim, latency, volume, name
  }))
}

function connect() {
  clearTimeout(timer)
  flush()
  clock = new Clock()
  state.textContent = 'Connessione…'
  stats.textContent = ''
  const ws = socket = new WebSocket('ws://' + location.host + '/ws?token=' +
    encodeURIComponent(params.get('token') || ''))
  ws.binaryType = 'arraybuffer'
  let count = 0
  function ping() {
    const t0 = performance.now()
    if (t0 - lastPong > 5000) return retry()
    if (ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify({type:'ping', t0}))
      if (++count % 13 === 0) report()
    }
    timer = setTimeout(ping, pingInterval(count))
  }
  function retry() {
    clearTimeout(timer)
    ws.onclose = ws.onmessage = null
    ws.close()
    flush()
    state.textContent = 'Riconnessione…'
    stats.textContent = 'Controlla il Wi-Fi o inquadra il nuovo QR.'
    timer = setTimeout(connect, 1200)
  }
  ws.onclose = retry
  ws.onmessage = ({data}) => {
    const t3 = performance.now()
    if (typeof data !== 'string') return play(data)
    let msg
    try { msg = JSON.parse(data) } catch { return }
    if (msg?.type === 'reset') flush()
    if (msg?.type === 'now') {
      document.querySelector('#title').textContent = typeof msg.title === 'string' ? msg.title : ''
      document.querySelector('#artist').textContent = typeof msg.artist === 'string' ? msg.artist : ''
      now.hidden = !msg.title
      cover.hidden = true // the matching cover message follows
    }
    if (msg?.type === 'cover') {
      const ok = typeof msg.data === 'string' && /^[A-Za-z0-9+/=]{1,200000}$/.test(msg.data)
      if (ok) cover.src = 'data:image/jpeg;base64,' + msg.data
      cover.hidden = !ok || now.hidden
    }
    if (msg?.type === 'adjust' && Number.isFinite(msg.trim) && Math.abs(msg.trim) <= 200) {
      adjust(msg.trim)
      report()
    }
    if (msg?.type === 'volume' && Number.isFinite(msg.value) && msg.value >= 0 && msg.value <= 1) {
      volume = msg.value
      if (gain) gain.gain.value = volume
      report()
    }
    if (msg?.type === 'pong') {
      lastPong = t3
      clock.add(msg.t0, msg.t1, msg.t2, t3)
    }
  }
  lastPong = performance.now()
  ping()
}

async function activate() {
  try {
    if (!audio) {
      audio = new AudioContext({latencyHint:'interactive'})
      gain = audio.createGain()
      gain.gain.value = volume
      speaker(audio, gain).connect(audio.destination)
      connect()
      audio.onstatechange = () => {
        if (audio.state !== 'running') flush()
        report()
      }
    }
    await audio.resume()
    report()
    keepAwake()
  } catch {
    state.textContent = 'Audio non disponibile'
    join.hidden = false
  }
}

// Same chain as AlarmPlayer.Tone on the master: 60 Hz high-pass, +3 dB low shelf at 140 Hz, -3 dB high shelf
// at 4 kHz, -3 dB, soft knee. No look-ahead (unlike DynamicsCompressorNode), so satellites keep the master's timing.
function speaker(ctx, input) {
  const curve = new Float32Array(2049)
  for (let i = 0; i < curve.length; i++) curve[i] = soft(i / 1024 - 1)
  const filter = (type, frequency, gain = 0, Q = 0) => new BiquadFilterNode(ctx, {type, frequency, gain, Q})
  // Highpass Q is in dB: -3.01 dB = Butterworth (0.707).
  return input.connect(filter('highpass', 60, 0, -3.01)).connect(filter('lowshelf', 140, 3))
    .connect(filter('highshelf', 4000, -3)).connect(new GainNode(ctx, {gain:.7})).connect(new WaveShaperNode(ctx, {curve}))
}

async function keepAwake() {
  try { wake = await navigator.wakeLock?.request('screen') } catch {}
}
document.onvisibilitychange = () => { if (audio && document.visibilityState === 'visible') keepAwake() }

// Move the wave when each block is actually heard: output time = context time minus output latency.
function frame() {
  requestAnimationFrame(frame)
  if (!audio || audio.state !== 'running') return
  const stamp = audio.getOutputTimestamp?.()
  const heard = stamp?.contextTime > 0 && stamp.performanceTime > 0
    ? stamp.contextTime + (performance.now() - stamp.performanceTime) / 1000
    : audio.currentTime - (audio.outputLatency || 0) - (audio.baseLatency || 0)
  let level = 0
  while (queue.length && queue[0].time <= heard) level = queue.shift().level
  glow = Math.max(level, glow * .86)
  wave.style.setProperty('--amp', (.18 + 1.05 * glow).toFixed(3))
}
if (!reduced) requestAnimationFrame(frame)

document.querySelector('#toggle').onclick = ({currentTarget}) => {
  const adjust = document.querySelector('#adjust')
  adjust.hidden = !adjust.hidden
  currentTarget.setAttribute('aria-expanded', !adjust.hidden)
}
slider.oninput = () => { value.value = slider.value.replace('.', ',') + ' ms' }
slider.onchange = () => {
  if (Math.abs(trim - slider.valueAsNumber) > 1) flush()
  trim = slider.valueAsNumber
}
document.querySelector('#reset').onclick = () => adjust(0)
document.querySelector('#early').onclick = () => adjust(trim - .1)
document.querySelector('#late').onclick = () => adjust(trim + .1)
function adjust(ms) {
  slider.value = ms.toFixed(1)
  slider.oninput()
  slider.onchange()
}
join.onclick = activate
