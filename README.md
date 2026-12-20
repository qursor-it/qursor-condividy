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

![Condividy in azione. Da sinistra, il master Android, l’ingresso via QR e la regolazione sul ricevitore.](preview/condividy.png)

## Provalo subito

1. **Prepara il master.** [Scarica l’APK firmato](https://github.com/qursor-it/condividy/releases/latest/download/Condividy.apk) su Android 10 o successivo. Collega tutti allo stesso Wi-Fi oppure attiva l’hotspot del master prima di aprire l’app. Funziona anche senza Internet.
2. **Fai partire il ritmo.** Apri Condividy e premi **Click**. Sentirai il metronomo a 120 BPM.
3. **Aggiungi i telefoni.** Inquadra il QR da ciascun telefono, apri Chrome o Safari e tocca **Attiva audio**. Sul master puoi ingrandire il QR e copiare il link toccandolo.
4. **Passa alla musica.** Se senti un doppio colpo, [calibra gli altoparlanti](#calibrazione). Poi premi **File** e scegli un brano.

> [!IMPORTANT]
> Usa una rete fidata. Audio e link di accesso viaggiano in chiaro. Chi ha il QR o può intercettare il traffico può ascoltare. Il server usa la porta TCP 8787 su tutte le interfacce. Evita di esporlo su Internet.

### Quale sorgente scegliere?

| Pulsante | Cosa ascolti | Dove suona |
| --- | --- | --- |
| **Click** | Metronomo a 120 BPM per controllare la sincronizzazione | Master e ricevitori |
| **File** | Un brano locale, per esempio MP3, AAC o WAV PCM a 16 bit, se supportato dal decoder | Master e ricevitori |
| **Live** | Audio di un’altra app che consente la cattura | Ricevitori sincronizzati, originale in anticipo sul master |

**File** riproduce il brano una volta. Chi si unisce a metà ascolta dal punto corrente. **Stop** ferma la sorgente e lascia aperta la sessione. Chiudi l’attività Android per spegnere il server. Alla riapertura il QR cambia.

<details>
<summary><strong>Come usare Live ed evitare l’eco</strong></summary>

Premi **Live**, autorizza la registrazione audio e la proiezione richiesta da Android, poi avvia la musica nell’altra app. Il servizio acquisisce l’audio riprodotto tramite AudioPlaybackCapture, esclude il proprio UID e non trasmette video. Il monitor web del master viene disattivato e il master riproduce la propria copia sul volume Sveglia, con gli stessi tempi dei client. Per fermare la cattura torna in Condividy e premi Stop.

L’uscita originale dell’altra app precede i client di circa 650 ms più la latenza di acquisizione. Abbassa a zero il volume Media del master: la cattura non dipende da quel volume, quindi i client continuano a ricevere l’audio mentre il master suona in sincrono dal canale Sveglia. Durante Live i tasti volume regolano la Sveglia. Su alcuni telefoni i volumi possono essere collegati: in quel caso isola l’originale con cuffie cablate. Alcune app o tracce protette possono fornire solo silenzio. Dopo tre secondi di zeri il master avvisa, ma non può distinguere una pausa da una restrizione. Passa a File o Click.

</details>

<details>
<summary><strong>Il QR non funziona, la musica si interrompe o l’APK non si installa?</strong></summary>

- **Rete sbagliata.** Tocca **Cambia IP** sul master e scegli l’indirizzo della rete condivisa. Evita reti ospiti con isolamento fra client e controlla la porta TCP 8787.
- **Hotspot senza Internet.** Resta collegato al Wi-Fi anche se il telefono propone di passare alla rete mobile. Se necessario, disattiva temporaneamente dati mobili e VPN.
- **Audio sospeso.** Tieni la pagina visibile e lo schermo acceso. Il browser tenta di riconnettersi allo stesso URL. Dopo un blocco, tocca di nuovo **Attiva audio**. Ricalibra se cambi uscita.
- **Installazione.** Tieni aggiornato Android System WebView. Se hai già installato la build debug, disinstallala prima di passare alla versione firmata.

</details>

## Calibrazione

Avvicina i telefoni al master, premi **Calibra con il microfono** e lascia che i dispositivi suonino a turno. Servono circa **4–14 secondi per ricevitore**. Il microfono è quello del master. I campioni restano in memoria sul dispositivo.

<details>
<summary><strong>Calibrazione automatica passo per passo</strong></summary>

1. Avvia Click, attendi che tutti i telefoni risultino attivi, poi avvicinali al master (circa 10–20 cm). Usa gli altoparlanti integrati a volume moderato. Non coprire il microfono.
2. Premi **Calibra con il microfono** e autorizza il permesso sul master. La sorgente si ferma. Mantieni il silenzio, lascia l’app in primo piano e non toccare i cursori. Stop interrompe la procedura.
3. Per ciascun ricevitore il master alterna tre coppie di brevi segnali. Misura lo scarto mediano e prova fino a due correzioni, con una nuova misura dopo ciascuna. Servono circa 4–14 secondi per telefono. Un valore positivo indica un client in ritardo. Il ciclo si ferma sotto 0,5 ms o quando la misura non migliora. Questa è una soglia di arresto, non una garanzia di precisione.
4. Leggi i risultati e riavvia Click o File. Se la misura è incerta, riduci il rumore, regola i volumi o usa i controlli manuali. Se un telefono si disconnette durante la prova, verifica il trim e ripeti. Il master resta il riferimento.

Il microfono registra solo durante le misure. I campioni restano in RAM sul master e non vengono salvati né inviati. La correlazione con le due scansioni di frequenza rileva i segnali nel rumore. Confrontando i tempi relativi si cancella la latenza comune di registrazione. Se manca un segnale o le tre stime differiscono di oltre 2 ms, la misura viene scartata. In caso di peggioramento o verifica incerta il master richiede il ripristino dell’ultimo trim valido.

Il risultato vale nel punto di ascolto del microfono. Distanza, riflessi e filtri del telefono possono falsarlo. Un metro di differenza nel percorso acustico vale circa 2,9 ms. Questa procedura riguarda Click e File. Non ritarda l’uscita originale in Live.

</details>

<details>
<summary><strong>Regolazione manuale e lettura delle latenze</strong></summary>

Metti i telefoni alla stessa distanza dall’ascoltatore. Lascia il master a zero. Se il secondo click arriva tardi, sposta il cursore verso sinistra. Prova passi di 5 ms, poi usa i pulsanti da ±0,1 ms. Il trim va da −200 a +200 ms e si applica al rilascio. Variazioni fino a 1 ms entrano gradualmente. Per salti maggiori c’è una breve pausa per ricostruire la coda. Aspetta almeno un secondo dopo ogni modifica. Il trim resta fino al ricaricamento della pagina.

La lista mostra lo stato, la stima del minimo tempo di andata e ritorno sulla rete (RTT), la latenza d’uscita stimata e il trim. Nessuno di questi valori misura direttamente lo scarto fra altoparlanti. Una stima pari a zero può indicare che il browser non espone la latenza.

</details>

## Sotto il cofano

Il master invia a ogni telefono sia i campioni audio sia **l’istante in cui devono suonare**. Ogni browser traduce quell’istante sul proprio orologio e programma la riproduzione con Web Audio.

```mermaid
flowchart LR
    A["Click · File · Live"] --> B["Master Android"]
    B -->|QR e pagina web| C["Chrome / Safari"]
    B -->|PCM con timestamp| C
    C <-->|Ping e pong| B
    C --> D["Altoparlante"]
```

[Protocollo WebSocket](PROTOCOL.md) · [Server Java](server/src/main/java/it/condividy/LanServer.java) · [Motore di sincronizzazione](web/sync.js) · [Calibrazione acustica](app/src/main/java/it/condividy/Calibration.java)

<details>
<summary><strong>Decision log · Trasporto, buffer e correzione della deriva</strong></summary>

- Android nativo per servizio, cattura e decoder. Il monitor WebView condivide il codice dei ricevitori e il PC riutilizza lo stesso server Java.
- WebSocket con PCM mono a 48 kHz, circa 0,77 Mbit/s per ricevitore. Evita dipendenze da codec e buffer WebRTC variabili. Il costo cresce linearmente. Una coda limitata per connessione evita che un ricevitore lento blocchi gli altri.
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
