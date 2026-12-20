# Protocollo LAN

Il QR contiene `http://<IPv4>:<porta>/?token=<sessione>`. La pagina carica
`/client.js`, `/sync.js` e `/style.css` dallo stesso server e apre
`ws://<IPv4>:<porta>/ws?token=<sessione>`. Il token dà accesso alla sessione.
HTTP e WebSocket in chiaro permettono l'accesso offline senza installare
certificati. Usare solo una rete fidata, perché chi intercetta il traffico
può leggere sia il token sia l'audio.

## Messaggi di testo

Ogni messaggio contiene un oggetto JSON. I tempi sono in millisecondi
monotoni, con origine indipendente su ciascun dispositivo.

| Direzione | Esempio | Significato |
|---|---|---|
| Client → server | `{"type":"ping","t0":310}` | Invio secondo il client |
| Server → client | `{"type":"pong","t0":310,"t1":5012,"t2":5013}` | Eco di t0, ricezione e invio secondo il server |
| Client → server | `{"type":"status","state":"playing","rtt":4,"offset":4700,"trim":-8,"latency":32}` | Stato, andata e ritorno, scarto tra orologi, regolazione manuale e latenza di uscita stimata in ms |
| Server → client | `{"type":"reset"}` | Annullare i blocchi audio già programmati |
| Server → singolo client | `{"type":"adjust","trim":-8.3}` | Trim assoluto fra −200 e +200 ms, confermato dal successivo status |

Durante la calibrazione il server invia singoli blocchi PCM al master e al client selezionato, alternati a distanza di 600 ms. Il segnale del master sale da 1 a 4 kHz, quello del client scende da 4 a 1 kHz. Durano 20 ms ciascuno, seguiti da 20 ms di silenzio. La registrazione del microfono non fa parte del protocollo.

Alla ricezione del pong il client misura t3. Il campione di RTT vale
`(t3 − t0) − (t2 − t1)`. Lo scarto server meno client vale
`((t1 − t0) + (t2 − t3)) / 2`. Per stimare lo scarto il client usa il punto medio tra il minimo di t1 − t0 e il massimo di t2 − t3, dopo avere compensato la deriva. La distanza tra questi limiti stima il RTT minimo.
Una differenza costante fra i ritardi nelle due direzioni introduce un errore
pari a metà della differenza.

## Audio dal server

Un messaggio binario contiene 3 848 byte in ordine little-endian.

| Posizione in byte | Formato | Contenuto |
|---|---|---|
| 0–7 | Float64 | Istante di ascolto previsto sul server per il primo campione |
| 8–3847 | 1 920 × Int16 con segno | PCM mono a 48 kHz, durata 40 ms |

Il master pianifica l'audio con circa 650 ms di anticipo. In una sequenza
continua i timestamp avanzano di 40 ms per blocco. Il client punta
all'istante locale `timestamp − offset + trim`, compensando anche la latenza
di uscita stimata. Un trim positivo ritarda il suono. La WebView del master
usa lo stesso percorso per file e metronomo.

PCM richiede circa 0,77 Mbit/s per ascoltatore prima delle intestazioni.
Su una piccola LAN questo costo evita di dover decodificare Opus nel browser
e permette di programmare direttamente i campioni in Web Audio. WebSocket
mantiene l'ordine, ma una ritrasmissione può ritardare anche i blocchi
successivi. Il margine di 650 ms assorbe il jitter e lascia spazio al trim.
L'audio originale di un'app catturata dal vivo precede la riproduzione
distribuita. Il master lo silenzia con il volume Media a zero e riproduce
gli stessi blocchi con un AudioTrack sul canale Sveglia, puntando a
`timestamp` sul proprio orologio tramite AudioTimestamp.
