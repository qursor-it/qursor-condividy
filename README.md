# Condividy

Il master Android ospita la sessione. Gli altri telefoni usano Chrome o Safari e non installano nulla. Per far suonare **anche il master** usa Click o File. In Live l’app sorgente mantiene la propria uscita in anticipo sui ricevitori.

[**Scarica Condividy per Android**](https://github.com/qursor-it/condividy/releases/latest/download/Condividy.apk) · [Note di rilascio](https://github.com/qursor-it/condividy/releases/latest)

![Master Android, ingresso e ricevitore](preview/condividy.png)

## Prima prova su Android

1. Installa sul solo master Android 10+ l’[APK firmato](https://github.com/qursor-it/condividy/releases/latest/download/Condividy.apk). Tieni aggiornato Android System WebView. Se hai già installato la build debug, disinstallala prima di passare alla versione firmata. Se parti dai sorgenti vedi sotto.
2. Collega i telefoni allo stesso Wi-Fi oppure attiva l’hotspot del master prima di aprire Condividy. Usa una rete fidata. Non serve Internet durante la sessione.
3. Apri Condividy e premi **Click**. Il master suona a 120 BPM. Scansiona il QR dall’altro telefono, apri nel browser e tocca **Attiva audio**. Se il QR indica la rete sbagliata, tocca **Cambia IP** sul master. Tocca il QR per ingrandirlo o copiare il link.
4. Metti i telefoni alla stessa distanza dall’ascoltatore. Lascia il master a zero. Se il secondo click arriva tardi, sposta il cursore verso sinistra. Prova passi di 5 ms, poi usa i pulsanti da ±0,1 ms. Il trim va da −200 a +200 ms e si applica al rilascio. Variazioni fino a 1 ms entrano gradualmente. Per salti maggiori c’è una breve pausa per ricostruire la coda. Aspetta almeno un secondo dopo ogni modifica.
5. Premi **File** e scegli un MP3, AAC o WAV PCM a 16 bit compatibile con il decoder del telefono. La traccia suona una volta. Calibra prima di avviarla, perché chi entra a brano iniziato ascolta dal punto corrente. Il trim resta fino al ricaricamento della pagina.
6. **Stop** interrompe la sorgente lasciando aperta la sessione. Chiudi l’attività Android per fermare il server. Alla nuova apertura il QR cambia.

La lista mostra lo stato, la stima del minimo tempo di andata e ritorno sulla rete (RTT), la latenza d’uscita stimata e il trim. Nessuno di questi valori misura direttamente lo scarto fra altoparlanti. Una stima pari a zero può indicare che il browser non espone la latenza.

### Calibrazione automatica sul master Android

1. Avvia Click, attendi che tutti i telefoni risultino attivi, poi avvicinali al master (circa 10–20 cm). Usa gli altoparlanti integrati a volume moderato. Non coprire il microfono.
2. Premi **Calibra con il microfono** e autorizza il permesso sul master. La sorgente si ferma. Mantieni il silenzio, lascia l’app in primo piano e non toccare i cursori. Stop interrompe la procedura.
3. Per ciascun ricevitore il master alterna tre coppie di brevi segnali. Misura lo scarto mediano e prova fino a due correzioni, con una nuova misura dopo ciascuna. Servono circa 4–14 secondi per telefono. Un valore positivo indica un client in ritardo. Il ciclo si ferma sotto 0,5 ms o quando la misura non migliora. Questa è una soglia di arresto, non una garanzia di precisione.
4. Leggi i risultati e riavvia Click o File. Se la misura è incerta, riduci il rumore, regola i volumi o usa i controlli manuali. Se un telefono si disconnette durante la prova, verifica il trim e ripeti. Il master resta il riferimento.

Il microfono registra solo durante le misure. I campioni restano in RAM sul master e non vengono salvati né inviati. La correlazione con le due scansioni di frequenza rileva i segnali nel rumore. Confrontando i tempi relativi si cancella la latenza comune di registrazione. Se manca un segnale o le tre stime differiscono di oltre 2 ms, la misura viene scartata. In caso di peggioramento o verifica incerta il master richiede il ripristino dell’ultimo trim valido.

Il risultato vale nel punto di ascolto del microfono. Distanza, riflessi e filtri del telefono possono falsarlo. Un metro di differenza nel percorso acustico vale circa 2,9 ms. Questa procedura riguarda Click e File. Non ritarda l’uscita originale in Live.

### Live da un’altra app

Premi **Live**, autorizza la registrazione audio e la proiezione richiesta da Android, poi avvia la musica nell’altra app. Il servizio acquisisce l’audio riprodotto tramite AudioPlaybackCapture, esclude il proprio UID e non trasmette video. Il monitor del master viene disattivato. Per fermare la cattura torna in Condividy e premi Stop.

L’uscita originale precede i client di circa 650 ms più la latenza di acquisizione. Isolala con cuffie cablate e usa almeno due ricevitori. Non è possibile ritardare da qui l’altoparlante di un’altra app. Alcune app o tracce protette possono fornire solo silenzio. Dopo tre secondi di zeri il master avvisa, ma non può distinguere una pausa da una restrizione. Passa a File o Click.

### Se non si collega o si interrompe

- Rimani sul Wi-Fi anche se il sistema avvisa che manca Internet. Disattiva temporaneamente dati mobili e VPN se il telefono cambia rete. Evita reti ospiti con isolamento fra client. Controlla la porta TCP 8787 e l’IP del QR.
- Tieni la pagina visibile e lo schermo acceso. Dopo un blocco riattiva l’audio se richiesto. Se cambi uscita o colleghi cuffie, ricalibra. Il browser tenta la riconnessione allo stesso URL.
- HTTP e WS sono in chiaro. Chi ha il QR o può intercettare la rete può ascoltare. Il server ascolta su tutte le interfacce. Non esporlo su Internet.

## Build e test

Servono JDK 17 e, per l’APK, SDK Android con piattaforma 36 e Build Tools 34.0.0. Imposta ANDROID_HOME oppure sdk.dir in local.properties. Il wrapper scarica Gradle e le dipendenze al primo avvio. In PowerShell, dalla radice del progetto:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
node --test
```

Per adb abilita il debug USB sul master oppure copia l’APK manualmente. Su macOS/Linux usa `sh gradlew` al posto di `.\gradlew.bat`. La build verificata usa AGP 8.7.3, che avvisa di essere stato testato fino a compileSdk 35. I test JS richiedono Node 20+ senza npm install.

### Master PC per la prova LAN

Con JDK 17 esegui uno dei due comandi, consentendo le connessioni Java solo sulla rete privata.

```powershell
.\gradlew.bat :server:desktop --console=plain
.\gradlew.bat :server:desktop --console=plain "-Pfile=C:\Musica\prova.wav"
```

Il primo invia il metronomo, il secondo ripete un WAV supportato da Java Sound. Allarga il terminale per il QR della scheda Wi-Fi, escludendo VPN e adattatori virtuali. Apri l’URL 127.0.0.1 nel browser del PC per ascoltare anche lì. Ctrl+C arresta il server.

## Verifica della sincronizzazione

`test/sync.test.js` usa le classi Clock e Scheduler del client. Quattro dispositivi simulati per 600 s, 14 975 blocchi valutati dopo 1 s di avvio, oscillatori CPU da −120 a +115 ppm e audio da −80 a +120 ppm. Ritardo per tratta 2–14 ms, con 140 ms aggiunti nel 5% dei casi. Latenze fisiche 18–145 ms con trim ideale. Lo scarto è il tempo tra la prima e l’ultima uscita dello stesso blocco.

| Mediana | p95 | p99 | Massimo |
|---:|---:|---:|---:|
| 0,11 ms | 0,26 ms | 0,49 ms | 0,68 ms |

Il massimo precedente era 9,26 ms. Con altri 12 dispositivi simulati, rumore sinusoidale ±2 ms sui timestamp audio e jitter di 4, 12 e 24 ms, i massimi rispettivi sono 0,44, 3,31 e 3,90 ms. In una prova con 6 ms in più in salita e calibrazione errata di −2 ms rimane un errore medio di −4,99 ms.

I cinque test JS includono anche pong anomali e blocchi scaduti. JUnit controlla campioni, timestamp e arresto del metronomo Android. In due sessioni Chrome desktop sullo stesso PC è stato rilevato segnale Web Audio sia con Click sia con WAV. Su 32 click abbinati fra le due sessioni, AnalyserNode e getOutputTimestamp hanno dato uno scarto stimato mediano di 0,03 ms e massimo di 0,14 ms. Le sessioni condividono la macchina e la misura è interna al browser. Verificati anche trim, telemetria e rifiuto del token errato.

**Il risultato acustico su smartphone resta da misurare.** Per controllarlo registra i click con un terzo dispositivo equidistante, senza elaborazione se possibile. Registra prima ciascun telefono da solo per riconoscerne gli impulsi, poi entrambi. A 48 kHz dividi la distanza in campioni fra gli attacchi per 48 per ottenere i millisecondi. 720 campioni equivalgono a 15 ms, 960 a 20 ms. Ripeti dopo dieci minuti e con ogni coppia. L’assenza di eco va valutata anche all’ascolto.

I test JUnit della calibrazione usano segnali sintetici con rumore, eco, inversione di polarità e scarti da −178,4 a +141,23 ms. Il residuo dopo correzione è entro 0,1 ms in questi casi. Sono verificati anche silenzio, segnale mancante e ritardo instabile. In Chrome desktop è stato verificato l’invio del trim tramite WebSocket e il suo ripristino. Resta da provare il ciclo microfono–altoparlanti su hardware Android.

## Decision log

- Android nativo per servizio, cattura e decoder. Il monitor WebView condivide il codice dei ricevitori e il PC riutilizza lo stesso server Java.
- WebSocket con PCM mono a 48 kHz, circa 0,77 Mbit/s per ricevitore. Evita dipendenze da codec e buffer WebRTC variabili. Il costo cresce linearmente. Una coda limitata per connessione evita che un ricevitore lento blocchi gli altri.
- Anticipo fisso di 650 ms per tutti. Un buffer adattivo indipendente potrebbe spostare un solo telefono. I pacchetti tardivi vengono scartati. Su reti congestionate si possono sentire interruzioni.
- Ping ogni 10 ms nella fase iniziale, poi ogni 80 ms. Dopo almeno 350 ms si usano i ritardi minimi delle due direzioni in una finestra di 60 s. Il confronto fra le due metà della finestra stima la deriva del clock. Web Audio usa getOutputTimestamp quando disponibile, altrimenti stima la latenza dalle API esposte. Una correzione proporzionale e integrale entro ±0,4% assorbe la deriva audio.
- HTTP locale per evitare certificati e dipendenze esterne. Il microfono nativo del master consente la calibrazione senza permessi nei browser. Il trim manuale resta disponibile. Su Safari e Chrome mobili la sospensione in background resta possibile.

Vedi [protocollo e formato dei pacchetti](PROTOCOL.md).
