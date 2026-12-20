import {Clock, Scheduler, pingInterval} from './sync.js'

const params = new URLSearchParams(location.search)
const monitor = params.get('monitor') === '1'
const join = document.querySelector('#join')
const state = document.querySelector('#state')
const stats = document.querySelector('#stats')
const slider = document.querySelector('#trim')
const value = document.querySelector('#value')
const pending = new Set()
let audio, socket, clock, scheduler, timer, lastPong
let trim = 0
let latency = 0

if (!monitor) {
  const wave = document.querySelector('#wave')
  for (let i = 0; i < 32; i++) {
    const line = document.createElementNS(wave.namespaceURI, 'path')
    const t = i / 31
    line.setAttribute('d', `M 2 ${104-14*t} C 74 ${103+80*t}, 95 ${-150+350*t}, 180 101 S 286 ${-45+285*t}, 358 ${95+18*t}`)
    line.setAttribute('stroke', `hsl(${154+33*t},80%,${73-32*t}%)`)
    wave.append(line)
  }
}

function flush() {
  pending.forEach(node => node.stop())
  pending.clear()
  scheduler = new Scheduler()
}

function play(data) {
  if (data.byteLength !== 3848 || clock.offset === null || audio.state !== 'running') return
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
  for (let i = 0; i < samples.length; i++) samples[i] = view.getInt16(8 + i*2, true) / 32768
  const node = audio.createBufferSource()
  node.buffer = buffer
  node.playbackRate.value = plan.rate
  node.connect(audio.destination)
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
  if (monitor && running) state.textContent = 'Audio del master'
  if (clock.offset === null) return
  stats.textContent = 'RTT min ' + clock.rtt.toFixed(1).replace('.', ',') + ' ms · Uscita stimata ' + Math.round(latency) + ' ms'
  if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({
    type:'status', state: !running ? 'paused' : pending.size ? 'playing' : 'waiting',
    rtt:clock.rtt, offset:clock.offset, trim, latency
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
    if (msg?.type === 'adjust' && Number.isFinite(msg.trim) && Math.abs(msg.trim) <= 200) {
      adjust(msg.trim)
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
      connect()
      audio.onstatechange = () => {
        if (audio.state !== 'running') flush()
        report()
      }
    }
    await audio.resume()
    report()
  } catch {
    state.textContent = 'Audio non disponibile'
    join.hidden = false
  }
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
if (monitor) {
  document.body.classList.add('monitor')
  activate()
}
