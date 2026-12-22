<h1 align="center">
  <img src="preview/banner.svg" width="100%" alt="Condividy">
</h1>

<p align="center">
  <strong>Una canzone, tanti telefoni, un solo ritmo.</strong><br>
  Trasforma i telefoni intorno a te in casse sincronizzate via Wi-Fi.<br>
  Installa l’app su un solo Android. Gli altri entrano con un QR, anche da iPhone.
</p>

<p align="center">
  <a href="https://github.com/qursor-it/condividy/releases/latest/download/Condividy.apk"><img alt="Scarica APK per Android 10+" src="https://img.shields.io/badge/Scarica_APK-Android_10%2B-78f3c1?style=for-the-badge&amp;logo=android&amp;logoColor=78f3c1&amp;labelColor=122c30"></a>
  <a href="https://github.com/qursor-it/condividy/releases/latest"><img alt="Ultima release" src="https://img.shields.io/github/v/release/qursor-it/condividy?style=for-the-badge&amp;label=Release&amp;labelColor=122c30&amp;color=67d5e0"></a>
</p>

<p align="center">
  <a href="#provalo-subito">Inizia</a> ·
  <a href="#calibrazione">Calibrazione</a> ·
  <a href="#sotto-il-cofano">Come funziona</a> ·
  <a href="#build-e-test">Build e test</a> ·
  <a href="#contribuisci">Contribuisci</a>
</p>

<p align="center">
  <a href="preview/v2/orbita.png"><img src="preview/v2/orbita.png" width="31%" alt="Orbita sul master Android con il metronomo attivo e un satellite sul canale destro"></a>
  <a href="preview/v2/ingresso.png"><img src="preview/v2/ingresso.png" width="31%" alt="Ingresso dal browser del satellite con il pulsante Ascolta"></a>
  <a href="preview/v2/sincronizzazione.png"><img src="preview/v2/sincronizzazione.png" width="31%" alt="Satellite in ascolto con il cursore di sincronizzazione e i pulsanti da 0,1 ms"></a>
</p>
<p align="center">
  <em>Condividy 2.0 · Orbita sul master, ingresso dal browser e sincronizzazione del satellite.</em>
</p>

## Provalo subito

1. **Prepara il master.** [Scarica l’APK firmato](https://github.com/qursor-it/condividy/releases/latest/download/Condividy.apk) su Android 10 o successivo. Collega tutti allo stesso Wi-Fi oppure attiva l’hotspot del master prima di aprire l’app. Funziona anche senza Internet. Al primo avvio quattro schermate spiegano l’essenziale, poi una guida in cinque gesti.
2. **Invita i satelliti.** Tocca **Invita** in alto: compare il QR. Ogni telefono lo inquadra con Chrome o Safari e tocca **Ascolta**. Tieni premuto il QR per ingrandirlo o copiare il link.
3. **Scegli la musica.** Tocca il centro o scorri in su e scegli **App**, **File**, **Link** o **Click** (metronomo a 120 BPM). Mentre suona, il centro mette in pausa e riprende; **Stop** è sotto l’orbita. Sul master il volume si regola dalla **Sveglia**.
4. **Allinea e distribuisci.** Se senti un doppio colpo, tieni premuto il centro con due dita per [calibrare](#calibrazione). Trascina un satellite a sinistra o a destra per lo stereo, allontanalo dal centro per abbassarlo.

> [!IMPORTANT]
> Usa una rete fidata. Audio e link di accesso viaggiano in chiaro. Chi ha il QR o può intercettare il traffico può ascoltare. Il server usa la porta TCP 8787 su tutte le interfacce. Evita di esporlo su Internet.

### Quale sorgente scegliere?

<details>
<summary>Vedi i comandi del master per sorgente, stereo e volume</summary>

<p align="center">
  <a href="preview/v2/sorgenti.png"><img src="preview/v2/sorgenti.png" width="40%" alt="Menu delle sorgenti App, File, Link e Click"></a>
  <a href="preview/v2/stereo.png"><img src="preview/v2/stereo.png" width="40%" alt="Pannello del satellite con il canale destro selezionato e il volume al 100%"></a>
</p>

Tocca il centro dell’orbita per scegliere la sorgente. Tocca un satellite per regolarne il canale e il volume.

</details>

| Sorgente | Cosa ascolti |
| --- | --- |
| **Click** | Metronomo a 120 BPM per controllare la sincronizzazione |
| **File** | Uno o più brani locali in coda (MP3, AAC, WAV…), con Pausa, Avanti e Stop |
| **Link** | Web radio o podcast da un URL http/https diretto |
| **App** | Audio di un’altra app che consente la cattura (Spotify, YouTube…) |

I satelliti mostrano titolo, artista e copertina del brano in alto, sotto il loro nome. Con **File** vengono dai tag del file. Con **App** da ciò che l’altra app sta riproducendo, ma Android lo concede solo con l’**accesso alle notifiche**: Condividy lo chiede una volta, quando avvii App, e legge solo i dati del brano. Senza il permesso Live funziona lo stesso, senza titolo. Per le web radio non viene mostrato il titolo del brano.

Per suonare pulito sugli altoparlanti dei telefoni, master e satelliti applicano la stessa catena: taglio sotto 60 Hz per proteggere l’altoparlante, +3 dB sui bassi intorno a 140 Hz, −3 dB sugli acuti sopra 4 kHz e picchi ammorbiditi invece che tagliati. Non usa compressori con anticipo, quindi non sposta la sincronia. Fino a 8 satelliti l’audio viaggia senza compressione; oltre, passa all’ADPCM per risparmiare banda.

Il master suona sempre dal canale Sveglia, insieme ai satelliti. Chi si unisce a metà ascolta dal punto corrente. **Stop** ferma la sorgente e lascia aperta la sessione. Chiudi l’attività Android per spegnere il server. Alla riapertura il QR cambia.

<details>
<summary><strong>Come usare App senza eco</strong></summary>

Scegli **App**, autorizza la registrazione audio e la proiezione richiesta da Android, poi avvia la musica nell’altra app. Il servizio acquisisce l’audio tramite AudioPlaybackCapture, esclude il proprio UID e non trasmette video.

L’uscita originale dell’altra app precede la riproduzione sincronizzata di circa 650 ms. Abbassa a zero il volume **Media** del master: la cattura non dipende da quel volume, quindi tutti, master compreso, continuano a suonare in sincrono. Su alcuni telefoni i volumi possono essere collegati: in quel caso isola l’originale con cuffie cablate. Alcune app o tracce protette forniscono solo silenzio. Dopo tre secondi di zeri il master avvisa, ma non può distinguere una pausa da una restrizione.

</details>

<details>
<summary><strong>Il QR non funziona, la musica si interrompe o l’APK non si installa?</strong></summary>

- **Rete sbagliata.** Tocca **Invita** e poi l’indirizzo IP sotto l’orbita e scegli l’indirizzo della rete condivisa. Evita reti ospiti con isolamento fra client e controlla la porta TCP 8787.
- **Hotspot senza Internet.** Resta collegato al Wi-Fi anche se il telefono propone di passare alla rete mobile. Se necessario, disattiva temporaneamente dati mobili e VPN.
- **Audio sospeso.** Tieni la pagina visibile e lo schermo acceso. Il browser tenta di riconnettersi allo stesso URL. Dove il browser lo consente, la pagina tiene lo schermo acceso da sola. Dopo un blocco, tocca di nuovo **Ascolta**. Ricalibra se cambi uscita.
- **Installazione.** Se hai già installato la build debug, disinstallala prima di passare alla versione firmata.

</details>

## Calibrazione

Avvicina i telefoni al master, tieni premuto il centro dell’orbita con due dita e lascia che i dispositivi suonino a turno. Servono circa **4–14 secondi per ricevitore**. Il microfono è quello del master. I campioni restano in memoria sul dispositivo.

<details>
<summary><strong>Calibrazione automatica passo per passo</strong></summary>

1. Avvia Click, attendi che tutti i telefoni risultino attivi, poi avvicinali al master (circa 10–20 cm). Usa gli altoparlanti integrati a volume moderato. Non coprire il microfono.
2. Tieni premuto il centro con due dita e autorizza il microfono sul master. La sorgente si ferma. Mantieni il silenzio e lascia l’app in primo piano.
3. Per ciascun ricevitore il master alterna tre coppie di brevi segnali. Misura lo scarto mediano e prova fino a due correzioni, con una nuova misura dopo ciascuna. Servono circa 4–14 secondi per telefono. Un valore positivo indica un client in ritardo. Il ciclo si ferma sotto 0,5 ms o quando la misura non migliora. Questa è una soglia di arresto, non una garanzia di precisione.
4. Leggi i risultati sotto l’orbita e riavvia la musica. Se la misura è incerta, riduci il rumore, regola i volumi o usa i controlli manuali. Se un telefono si disconnette durante la prova, verifica il trim e ripeti. Il master resta il riferimento.

Il microfono registra solo durante le misure. I campioni restano in RAM sul master e non vengono salvati né inviati. La correlazione con le due scansioni di frequenza rileva i segnali nel rumore. Confrontando i tempi relativi si cancella la latenza comune di registrazione. Se manca un segnale o le tre stime differiscono di oltre 2 ms, la misura viene scartata. In caso di peggioramento o verifica incerta il master richiede il ripristino dell’ultimo trim valido.

Il risultato vale nel punto di ascolto del microfono. Distanza, riflessi e filtri del telefono possono falsarlo. Un metro di differenza nel percorso acustico vale circa 2,9 ms. Il riferimento è il riproduttore nativo del master sul canale Sveglia, lo stesso usato per tutte le sorgenti.

</details>

<details>
<summary><strong>Regolazione manuale e lettura delle latenze</strong></summary>

Metti i telefoni alla stessa distanza dall’ascoltatore. Sul satellite tocca **Regola**. Se il secondo click arriva tardi, sposta il cursore verso sinistra. Prova passi di 5 ms, poi usa i pulsanti da ±0,1 ms. Il trim va da −200 a +200 ms e si applica al rilascio. Variazioni fino a 1 ms entrano gradualmente. Per salti maggiori c’è una breve pausa per ricostruire la coda. Aspetta almeno un secondo dopo ogni modifica. Il trim resta fino al ricaricamento della pagina.

La lista mostra lo stato, la stima del minimo tempo di andata e ritorno sulla rete (RTT), la latenza d’uscita stimata e il trim. Nessuno di questi valori misura direttamente lo scarto fra altoparlanti. Una stima pari a zero può indicare che il browser non espone la latenza.

</details>

## Sotto il cofano

Il master invia a ogni telefono sia i campioni audio sia **l’istante in cui devono suonare**. Ogni browser traduce quell’istante sul proprio orologio e programma la riproduzione con Web Audio.

```mermaid
flowchart LR
    A["Click · File · Link · App"] --> B["Master Android"]
    B -->|QR e pagina web| C["Chrome / Safari"]
    B -->|ADPCM con timestamp| C
    C <-->|Ping e pong| B
    C --> D["Altoparlante"]
```

[Protocollo WebSocket](PROTOCOL.md) · [Server Java](server/src/main/java/it/condividy/LanServer.java) · [Motore di sincronizzazione](web/sync.js) · [Calibrazione acustica](app/src/main/java/it/condividy/Calibration.java)

<details>
<summary><strong>Decision log · Trasporto, buffer e correzione della deriva</strong></summary>

- Android nativo per servizio, cattura, decoder e riproduzione del master (AudioTrack sul canale Sveglia). Il PC riutilizza lo stesso server Java.
- WebSocket con PCM mono a 48 kHz (0,77 Mbit/s) fino a 8 satelliti, poi IMA ADPCM (circa 0,19 Mbit/s) per satellite, con il canale (sinistro, destro o mix) scelto dal server. Il decoder sta in poche righe di JavaScript ed evita dipendenze da codec e buffer WebRTC variabili. Il costo cresce linearmente. Una coda limitata per connessione evita che un ricevitore lento blocchi gli altri.
- Anticipo fisso di 650 ms per tutti. Un buffer adattivo indipendente potrebbe spostare un solo telefono. I pacchetti tardivi vengono scartati. Su reti congestionate si possono sentire interruzioni.
- Ping ogni 10 ms nella fase iniziale, poi ogni 80 ms. Dopo almeno 350 ms si usano i ritardi minimi delle due direzioni in una finestra di 60 s. Il confronto fra le due metà della finestra stima la deriva del clock. Web Audio usa getOutputTimestamp quando disponibile, altrimenti stima la latenza dalle API esposte. Una correzione proporzionale e integrale entro ±0,4% assorbe la deriva audio.
- HTTP locale per evitare certificati e dipendenze esterne. Il microfono nativo del master consente la calibrazione senza permessi nei browser. Il trim manuale resta disponibile. Su Safari e Chrome mobili la sospensione in background resta possibile.

</details>

### Quanto è preciso?

**Simulazione con quattro telefoni per dieci minuti**, con jitter, deriva indipendente e latenza hardware compensata idealmente. Lo scarto è il tempo tra la prima e l’ultima uscita dello stesso blocco audio.

| Mediana | p95 | p99 | Massimo |
|---:|---:|---:|---:|
| 0,11 ms | 0,26 ms | 0,49 ms | 0,68 ms |

> [!NOTE]
> Questi valori descrivono il simulatore. Lo scarto acustico fra smartphone fisici resta da verificare. Puoi aiutarci con una [prova su due telefoni](#contribuisci).

<details>
<summary><strong>Metodo, scenari difficili e test nel browser</strong></summary>

`test/sync.test.js` usa le classi Clock e Scheduler del client. Quattro dispositivi simulati per 600 s, 14 975 blocchi valutati dopo 1 s di avvio, oscillatori CPU da −120 a +115 ppm e audio da −80 a +120 ppm. Ritardo per tratta 2–14 ms, con 140 ms aggiunti nel 5% dei casi. Latenze fisiche 18–145 ms con trim ideale. Lo scarto è il tempo tra la prima e l’ultima uscita dello stesso blocco.

Prima delle ottimizzazioni il massimo era 9,26 ms. Con altri 12 dispositivi simulati, rumore sinusoidale ±2 ms sui timestamp audio e jitter di 4, 12 e 24 ms, i massimi rispettivi sono 0,44, 3,31 e 3,90 ms. In una prova con 6 ms in più in salita e calibrazione errata di −2 ms rimane un errore medio di −4,99 ms.

I cinque test JS includono anche pong anomali e blocchi scaduti. JUnit controlla campioni, timestamp e arresto del metronomo Android. In due sessioni Chrome desktop sullo stesso PC è stato rilevato segnale Web Audio sia con Click sia con WAV. Su 32 click abbinati fra le due sessioni, AnalyserNode e getOutputTimestamp hanno dato uno scarto stimato mediano di 0,03 ms e massimo di 0,14 ms. Le sessioni condividono la macchina e la misura è interna al browser. Verificati anche trim, telemetria e rifiuto del token errato.

I test JUnit della calibrazione usano segnali sintetici con rumore, eco, inversione di polarità e scarti da −178,4 a +141,23 ms. Il residuo dopo correzione è entro 0,1 ms in questi casi. Sono verificati anche silenzio, segnale mancante e ritardo instabile. In Chrome desktop è stato verificato l’invio del trim tramite WebSocket e il suo ripristino. Resta da provare il ciclo microfono–altoparlanti su hardware Android.

</details>

## Build e test

Servono JDK 17 e, per l’APK, SDK Android con piattaforma 36 e Build Tools 34.0.0. Imposta `ANDROID_HOME` oppure `sdk.dir` in `local.properties`. Il wrapper scarica Gradle e le dipendenze al primo avvio. Dalla radice del progetto esegui questi comandi in PowerShell.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
node --test
```

Per adb abilita il debug USB sul master oppure copia l’APK manualmente. Su macOS/Linux usa `sh gradlew` al posto di `.\gradlew.bat`. La build verificata usa AGP 8.7.3, che avvisa di essere stato testato fino a compileSdk 35. I test JS richiedono Node 20+ senza npm install.

<details>
<summary><strong>Prova sulla LAN con il PC come master</strong></summary>

Con JDK 17 esegui uno dei due comandi, consentendo le connessioni Java solo sulla rete privata.

```powershell
.\gradlew.bat :server:desktop --console=plain
.\gradlew.bat :server:desktop --console=plain "-Pfile=C:\Musica\prova.wav"
```

Il primo invia il metronomo, il secondo ripete un WAV supportato da Java Sound. Allarga il terminale per il QR della scheda Wi-Fi, escludendo VPN e adattatori virtuali. Apri l’URL 127.0.0.1 nel browser del PC per ascoltare anche lì. Ctrl+C arresta il server.

</details>

## Contribuisci

Hai due telefoni a disposizione? [Apri una segnalazione](https://github.com/qursor-it/condividy/issues/new) con i modelli, le versioni di Android o iOS, i browser, la rete usata e lo scarto prima e dopo la calibrazione. Evita di pubblicare il QR o il link di una sessione attiva.

<details>
<summary><strong>Come misurare lo scarto con una registrazione</strong></summary>

Registra i click con un terzo dispositivo equidistante, senza elaborazione se possibile. Registra prima ciascun telefono da solo per riconoscerne gli impulsi, poi entrambi. A 48 kHz dividi la distanza in campioni fra gli attacchi per 48 per ottenere i millisecondi. 720 campioni equivalgono a 15 ms, 960 a 20 ms. Ripeti dopo dieci minuti e con ogni coppia. L’assenza di eco va valutata anche all’ascolto.

</details>

Per una modifica al codice, includi nella [pull request](https://github.com/qursor-it/condividy/pulls) i passaggi per riprodurre il problema e i test eseguiti.
