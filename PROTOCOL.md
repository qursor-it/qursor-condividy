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
| Client → server | `{"type":"status","state":"playing","rtt":4,"offset":4700,"trim":-8,"latency":32,"volume":0.8,"name":"Pixel 7"}` | Stato, andata e ritorno, scarto tra orologi, regolazione manuale, latenza di uscita stimata in ms, volume locale (0–1) e nome breve del dispositivo (max 24 caratteri). `volume` e `name` sono facoltativi |
| Server → client | `{"type":"reset"}` | Annullare i blocchi audio già programmati |
| Server → singolo client | `{"type":"volume","value":0.8}` | Volume da 0 a 1, applicato dal client con un GainNode e conservato solo in memoria |
| Server → client | `{"type":"now","title":"…","artist":"…"}` e `{"type":"cover","data":"<JPEG base64>"}` | Brano in riproduzione (senza `title` = niente) e copertina max 320 px e 150 kB, senza `data` se manca. Inviati a ogni cambio e a chi si connette |
| Server → singolo client | `{"type":"adjust","trim":-8.3}` | Trim assoluto fra −200 e +200 ms, confermato dal successivo status |

Durante la calibrazione il server invia singoli blocchi PCM al master e al client selezionato, alternati a distanza di 600 ms. Il segnale del master sale da 1 a 4 kHz, quello del client scende da 4 a 1 kHz. Durano 20 ms ciascuno, seguiti da 20 ms di silenzio. La registrazione del microfono non fa parte del protocollo.

Alla ricezione del pong il client misura t3. Il campione di RTT vale
`(t3 − t0) − (t2 − t1)`. Lo scarto server meno client vale
`((t1 − t0) + (t2 − t3)) / 2`. Per stimare lo scarto il client usa il punto medio tra il minimo di t1 − t0 e il massimo di t2 − t3, dopo avere compensato la deriva. La distanza tra questi limiti stima il RTT minimo.
Una differenza costante fra i ritardi nelle due direzioni introduce un errore
pari a metà della differenza.

## Audio dal server

Internamente il master produce blocchi stereo da 40 ms (7 688 byte: Float64 con
il timestamp, poi 1 920 coppie L,R Int16 a 48 kHz). Il server li converte per
ogni satellite in un messaggio binario mono. Fino a 8 satelliti è PCM da 3 848 byte (stesso formato dei blocchi di calibrazione); oltre, IMA ADPCM da 972 byte, little-endian:

| Posizione in byte | Formato | Contenuto |
|---|---|---|
| 0–7 | Float64 | Istante di ascolto previsto sul server per il primo campione |
| 8–9 | Int16 | Predittore: stato del decodificatore prima del primo campione |
| 10 | Uint8 | Indice del passo (0–88), sempre prima del primo campione |
| 11 | Uint8 | Riservato, 0 |
| 12–971 | 1 920 × 4 bit | Codici ADPCM, nibble basso per primo |

Il campione 2k sta nel nibble basso del byte 12+k, il campione 2k+1 in quello
alto. Tabelle e formula sono quelle standard IMA: `passo = T[indice]`,
`diff = passo>>3`, più `passo` se il bit 4, `passo>>1` se il bit 2, `passo>>2` se
il bit 1; il bit 8 sottrae. Il predittore è limitato a Int16, l'indice si
aggiorna con `[-1,-1,-1,-1,2,4,6,8][codice&7]` e resta fra 0 e 88. Ogni blocco si
decodifica da solo. Il server parte dal primo campione come predittore e porta
l'indice da un blocco al successivo.

Ogni satellite riceve un solo canale scelto sul master: `L` sinistro, `R`
destro, `S` media (L+R)/2. Il client accetta anche i vecchi blocchi PCM mono da
3 848 byte (Float64 più 1 920 × Int16), usati per la calibrazione.

Il master pianifica l'audio con circa 650 ms di anticipo. In una sequenza
continua i timestamp avanzano di 40 ms per blocco. Il client punta
all'istante locale `timestamp − offset + trim`, compensando anche la latenza
di uscita stimata. Un trim positivo ritarda il suono.

Il master riproduce sempre in locale, per ogni sorgente (Click, File, Link,
Live), con un AudioTrack sul canale Sveglia che punta a `timestamp` sul proprio
orologio tramite AudioTimestamp. Una WebView non serve più.

ADPCM usa circa 0,19 Mbit/s per ascoltatore, un quarto del PCM. WebSocket
mantiene l'ordine, ma una ritrasmissione può ritardare anche i blocchi
successivi. Il margine di 650 ms assorbe il jitter e lascia spazio al trim.
Un ricevitore lento perde i blocchi più vecchi invece di accumulare ritardo.

## Live

L'audio originale di un'app catturata precede la riproduzione distribuita.
L'utente porta a zero il volume Media; la cattura non ne dipende. I timestamp
Live vengono dall'orologio di cattura: `AudioRecord.getTimestamp` associa
l'indice del primo campione del blocco a `System.nanoTime`, poi si aggiungono
650 ms. Non si usa più un ritmo basato su sleep, perché i due orologi
divergono nel corso delle ore e provocavano reset da 220 ms e overflow.
