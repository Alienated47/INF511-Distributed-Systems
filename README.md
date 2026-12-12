# INF511 Distributed Key-Value Store

**[English](#english) · [Deutsch](#deutsch)**

---

<a id="english"></a>

# English

A prototype of a distributed key-value store in Java 21. Several server nodes share the data among themselves: every key belongs to exactly one node, and a client can connect to **any** node, which forwards the request to the right one. Communication is plain TCP with NDJSON messages; each node keeps its data in memory and saves it to its own JSON file on shutdown.

## Contents

1. [Architecture](#architecture)
2. [Prerequisites](#prerequisites)
3. [Build and test](#build-and-test)
4. [Running the cluster](#running-the-cluster)
5. [Using the client](#using-the-client)
6. [Configuration](#configuration)
7. [Protocol](#protocol)
8. [Persistence](#persistence)
9. [Running on several machines](#running-on-several-machines)
10. [Load test](#load-test)
11. [Troubleshooting](#troubleshooting)
12. [Known limitations](#known-limitations)
13. [Project structure](#project-structure)

## Architecture

```
            client (shell)
                 │  SET capital Berlin
                 ▼
   ┌──────────────────────────┐   {"op":"SET",...,"fwd":true}   ┌──────────────────────────┐
   │ node 0  127.0.0.1:5000   │ ───────────────────────────────▶ │ node 2  127.0.0.1:5002   │
   │ owns keys with hash%3==0 │ ◀─────────────────────────────── │ owns keys with hash%3==2 │
   └──────────────────────────┘          {"status":"OK"}          └──────────────────────────┘
                                   node 1  127.0.0.1:5001  (hash%3==1)
```

- **Partitioning (sharding):** the owner of a key is `Math.floorMod(key.hashCode(), N)`, where `N` is the number of entries in `nodes`. `String.hashCode()` is defined by the Java specification, so every node on every OS computes the same owner.
- **Forwarding:** if a node receives a request for a key it does not own, it sends the request to the owner with `"fwd":true` and returns the owner's answer unchanged. A message with `fwd:true` is always handled locally and never forwarded again, so there are no forwarding loops. A request takes at most one extra hop.
- **Availability:** if the owner cannot be reached within `forward.timeoutMs`, the client gets `NODE_UNAVAILABLE`. Keys owned by the other nodes keep working.
- **Storage:** each node stores only its own keys, in a `ConcurrentHashMap` with a limit of `store.maxEntries` (256) entries **per node**. The limit check and the insert happen under one lock, so parallel SETs can never exceed it.
- **Concurrency:** every client connection runs on its own virtual thread (`Executors.newVirtualThreadPerTaskExecutor()`).

## Prerequisites

- **Java 21** (JDK)
- **Apache Maven 3.9+**

Check with `java -version` and `mvn -v`.

## Build and test

```bash
mvn clean package
```

This compiles the code, runs all unit and integration tests and creates `target/kv-store.jar` (a single JAR that contains all dependencies). Tests only: `mvn test`.

The tests cover the validator, the store and its 256 limit, the configuration, the TCP server and NDJSON framing, persistence, the client, the partitioner, and forwarding on a real 3-node cluster (including an unreachable node and loop protection).

## Running the cluster

Run all commands **from the project folder**.

**macOS / Linux**

```bash
./start-local.sh
```

All three nodes run in this terminal, which then shows their logs. Press **Ctrl+C** to stop all of them; each node saves its data before exiting.

**Windows**

```bat
start-local.bat
```

(in PowerShell: `.\start-local.bat`). Each node opens in its own window. These windows only show logs and do not accept input. Stop a node with **Ctrl+C** in its window; closing the window with X skips saving.

Both scripts pass extra arguments on to every node, e.g. `./start-local.sh --key.mode EXACT`.

**Manually** (one terminal per node, useful to see each node's log separately):

```bash
java -jar target/kv-store.jar --id 0
java -jar target/kv-store.jar --id 1
java -jar target/kv-store.jar --id 2
```

A node is ready when it prints `listening on 127.0.0.1:500X`.

## Using the client

Open a **new** terminal in the project folder:

```bash
java -cp target/kv-store.jar com.kvstore.client.ClientShell --host 127.0.0.1 --port 5000
```

(on Windows use `target\kv-store.jar`). Defaults: `--host 127.0.0.1 --port 5000`.

```
Connected! Commands: SET <key> <value> | GET <key> | EXIT
> SET capital Berlin
OK
> GET capital
Berlin
> GET unknown
ERROR: NOT_FOUND
> EXIT
```

- Everything after the key is the value, so it may contain spaces: `SET greeting Hello World`.
- The `>` is the client's prompt. **Do not type it yourself.** `> SET ...` is rejected as an unknown command. If you type `> GET ...` in your normal terminal instead of the client, the shell creates an empty file named `GET`.
- To see forwarding in action, run `SET` on one node and `GET` on another (`--port 5002`). Both return the same value.

## Configuration

All settings are read from `config.properties` in the working directory, and only the `Config` class reads them. Nothing is hard-coded. If the file is missing, the built-in defaults below are used.

| Key | Default | Meaning |
| --- | --- | --- |
| `key.maxLength` | `16` | Maximum key length in characters |
| `key.mode` | `MAX` | `MAX`: 1 to 16 characters. `EXACT`: exactly 16 characters |
| `value.maxLength` | `4080` | Maximum value length in characters |
| `store.maxEntries` | `256` | Maximum number of entries **per node** |
| `protocol.maxLineBytes` | `65536` | Maximum size of one NDJSON line in bytes |
| `server.bindAddress` | `127.0.0.1` | Interface to listen on; `0.0.0.0` for a real network |
| `nodes` | `127.0.0.1:5000,127.0.0.1:5001,127.0.0.1:5002` | All nodes as `host:port`; position in the list = node id |
| `forward.timeoutMs` | `2000` | Timeout for connecting to and waiting for another node |
| `replication.enabled` | `false` | Reserved, has no effect yet (see limitations) |
| `persistence.enabled` | `true` | Load on startup / save on shutdown |
| `storage.dir` | `data` | Folder for the `node-<id>.json` files |

Precedence: built-in defaults < `config.properties` < command line. Every key can be overridden on the command line as `--key value` or `--key=value`:

```bash
java -jar target/kv-store.jar --id 1 --key.mode EXACT --server.bindAddress=0.0.0.0
java -jar target/kv-store.jar --id 0 --config other.properties
```

Notes:

- `--id N` selects the node: the N-th address in `nodes` is the node's own address.
- **All nodes must use the same `nodes` list.** Otherwise they disagree about which node owns a key.
- `.properties` files do not support comments at the end of a line. Put comments on their own line.
- Lengths are counted in characters (Unicode code points), not bytes. An empty value is allowed; an empty key is not.

## Protocol

Every message is one JSON object on one line, UTF-8, terminated by `\n` (a trailing `\r` is tolerated). Every request gets exactly one response line, and the connection stays open for further requests.

Client → server:

```json
{"op":"SET","key":"capital","value":"Berlin"}
{"op":"GET","key":"capital"}
```

Server → client:

```json
{"status":"OK"}
{"status":"OK","value":"Berlin"}
{"status":"ERR","code":"NOT_FOUND"}
```

Server → server: the same request with `"fwd":true`, e.g. `{"op":"SET","key":"capital","value":"Berlin","fwd":true}`. `REPLICATE` is reserved for server-to-server traffic; a client sending it gets `BAD_REQUEST`.

| Error code | When |
| --- | --- |
| `BAD_REQUEST` | Invalid JSON, unknown `op`, missing value, or line longer than `protocol.maxLineBytes` (the connection is closed in that last case) |
| `KEY_EMPTY` | Key is missing or empty |
| `KEY_TOO_LONG` | Key is longer than `key.maxLength` |
| `KEY_WRONG_LENGTH` | `key.mode=EXACT` and the key is not exactly `key.maxLength` characters |
| `VALUE_TOO_LONG` | Value is longer than `value.maxLength` |
| `STORE_FULL` | A **new** key arrives and the owner node already holds `store.maxEntries` entries (overwriting an existing key is always allowed) |
| `NOT_FOUND` | GET for a key that does not exist |
| `NODE_UNAVAILABLE` | The node that owns the key cannot be reached |
| `INTERNAL_ERROR` | Unexpected exception inside the server (not part of the agreed contract) |

Quick test without the client:

```bash
printf '{"op":"SET","key":"capital","value":"Berlin"}\n' | nc 127.0.0.1 5000
```

## Persistence

Each node has its own file `data/node-<id>.json`. There is no shared file or database.

```json
{
  "nodeId" : 2,
  "savedAt" : "2026-12-06T02:28:09.612027Z",
  "count" : 1,
  "entries" : { "capital" : "Berlin" }
}
```

1. **Startup:** if the file exists it is loaded, unless its `nodeId` does not match the node's id (then it is ignored with a warning). Without a file the node starts empty.
2. **Running:** all data lives in memory; the file is not touched.
3. **Shutdown (Ctrl+C / SIGTERM):** the node stops accepting requests, writes `node-<id>.json.tmp` and then replaces the real file with an atomic move. A crash therefore never leaves a half-written file.

The `data/` folder is in `.gitignore`. To start from scratch, stop all nodes and delete it.

## Running on several machines

Tested only on one machine so far. To run on several machines (e.g. over Tailscale), only the configuration changes; the code stays the same:

```properties
server.bindAddress=0.0.0.0
nodes=100.x.x.1:5000,100.x.x.2:5000,100.x.x.3:5000
```

Use the **same** `config.properties` on every machine, start machine *i* with `--id i`, and allow the port through the firewall. Clients connect with `--host <IP of any node>`.

## Load test

With the cluster running:

```bash
java -cp target/kv-store.jar com.kvstore.LoadTest --host 127.0.0.1 --port 5000 --clients 100
```

Each client opens its own connection and does one SET and one GET. The test prints the number of successful and failed clients, the total time and the throughput in operations per second.

## Troubleshooting

| Problem | Cause / fix |
| --- | --- |
| `Cannot listen on 127.0.0.1:5000` | The port is in use. On macOS, AirPlay Receiver often uses port 5000: turn it off in *System Settings → General → AirDrop & Handoff*, or use different ports in `nodes`. |
| `./start-local.sh: permission denied` | `chmod +x start-local.sh` |
| `target/kv-store.jar not found` | Build first: `mvn clean package` |
| `java` / `mvn` not found | Install JDK 21 / Maven and add them to `PATH` |
| `NODE_UNAVAILABLE` | The owner node is not running, or its address in `nodes` is wrong |
| Client says `Unknown command` | The `>` was typed as part of the command |
| Nodes still running after Ctrl+C (macOS/Linux) | `pkill -f kv-store.jar` |

## Known limitations

- **No replication.** Every key exists on exactly one node; while that node is down its keys return `NODE_UNAVAILABLE`. `replication.enabled` has no effect yet.
- **No rebalancing.** Changing the number of nodes changes the owner of most keys, and existing data is not moved. Keep the `nodes` list fixed for a dataset.
- **Data is saved only on a clean shutdown.** After a crash, `kill -9`, or closing a Windows console window with X, all changes since the last start are lost.
- **The 256 limit is per node.** One node can answer `STORE_FULL` while the others still have room.
- **No authentication or encryption.** Run it only on trusted networks.

## Project structure

```
├── config.properties               settings (see Configuration)
├── start-local.sh / .bat           start 3 local nodes
├── pom.xml                         Maven build (Java 21, Jackson, JUnit 5)
└── src/main/java/com/kvstore/
    ├── common/                     Config, Validator, Message, ErrorCode, NodeAddress, Ndjson, NdjsonReader, KeyValueStore
    ├── server/                     ServerMain (entry point), KvServer (TCP), LocalRequestHandler, InMemoryKeyValueStore
    ├── distributed/                Partitioner, DistributedRequestHandler (routing), PeerClient (node-to-node)
    ├── persistence/                JsonPersistence
    ├── client/                     ClientShell (interactive shell), KvClient
    └── LoadTest.java               load test with many parallel clients
```

---

<a id="deutsch"></a>

# Deutsch

Ein Prototyp eines verteilten Key-Value-Stores in Java 21. Mehrere Server-Knoten (Nodes) teilen sich die Daten: Jeder Schlüssel gehört genau einem Knoten, und ein Client kann sich mit **jedem** Knoten verbinden, der die Anfrage an den richtigen weiterleitet. Die Kommunikation läuft über TCP mit NDJSON-Nachrichten; jeder Knoten hält seine Daten im Arbeitsspeicher und speichert sie beim Herunterfahren in einer eigenen JSON-Datei.

## Inhalt

1. [Architektur](#architektur)
2. [Voraussetzungen](#voraussetzungen)
3. [Bauen und testen](#bauen-und-testen)
4. [Cluster starten](#cluster-starten)
5. [Client benutzen](#client-benutzen)
6. [Konfiguration](#konfiguration)
7. [Protokoll](#protokoll)
8. [Persistenz](#persistenz)
9. [Betrieb auf mehreren Rechnern](#betrieb-auf-mehreren-rechnern)
10. [Lasttest](#lasttest)
11. [Fehlerbehebung](#fehlerbehebung)
12. [Bekannte Einschränkungen](#bekannte-einschränkungen)
13. [Projektstruktur](#projektstruktur)

## Architektur

```
            Client (Shell)
                 │  SET capital Berlin
                 ▼
   ┌──────────────────────────┐   {"op":"SET",...,"fwd":true}   ┌──────────────────────────┐
   │ Knoten 0  127.0.0.1:5000 │ ───────────────────────────────▶ │ Knoten 2  127.0.0.1:5002 │
   │ Schlüssel mit hash%3==0  │ ◀─────────────────────────────── │ Schlüssel mit hash%3==2  │
   └──────────────────────────┘          {"status":"OK"}          └──────────────────────────┘
                                 Knoten 1  127.0.0.1:5001  (hash%3==1)
```

- **Partitionierung (Sharding):** Der zuständige Knoten eines Schlüssels ist `Math.floorMod(key.hashCode(), N)`, wobei `N` die Anzahl der Einträge in `nodes` ist. `String.hashCode()` ist in der Java-Spezifikation festgelegt, daher berechnet jeder Knoten auf jedem Betriebssystem denselben Eigentümer.
- **Weiterleitung:** Erhält ein Knoten eine Anfrage für einen fremden Schlüssel, schickt er sie mit `"fwd":true` an den Eigentümer und gibt dessen Antwort unverändert zurück. Eine Nachricht mit `fwd:true` wird immer lokal bearbeitet und nie erneut weitergeleitet, so entstehen keine Weiterleitungsschleifen. Eine Anfrage braucht höchstens einen zusätzlichen Hop.
- **Verfügbarkeit:** Ist der Eigentümer innerhalb von `forward.timeoutMs` nicht erreichbar, erhält der Client `NODE_UNAVAILABLE`. Schlüssel der anderen Knoten funktionieren weiterhin.
- **Speicherung:** Jeder Knoten speichert nur seine eigenen Schlüssel, in einer `ConcurrentHashMap` mit höchstens `store.maxEntries` (256) Einträgen **pro Knoten**. Prüfung der Grenze und Einfügen geschehen unter einer Sperre, sodass parallele SETs die Grenze nie überschreiten können.
- **Nebenläufigkeit:** Jede Client-Verbindung läuft in einem eigenen virtuellen Thread (`Executors.newVirtualThreadPerTaskExecutor()`).

## Voraussetzungen

- **Java 21** (JDK)
- **Apache Maven 3.9+**

Prüfen mit `java -version` und `mvn -v`.

## Bauen und testen

```bash
mvn clean package
```

Kompiliert den Code, führt alle Unit- und Integrationstests aus und erzeugt `target/kv-store.jar` (eine einzelne JAR-Datei mit allen Abhängigkeiten). Nur Tests: `mvn test`.

Die Tests decken den Validator, den Store und seine 256er-Grenze, die Konfiguration, den TCP-Server und das NDJSON-Framing, die Persistenz, den Client, den Partitionierer und die Weiterleitung in einem echten Cluster aus 3 Knoten ab (einschließlich eines nicht erreichbaren Knotens und des Schleifenschutzes).

## Cluster starten

Alle Befehle **im Projektordner** ausführen.

**macOS / Linux**

```bash
./start-local.sh
```

Alle drei Knoten laufen in diesem Terminal, das dann ihre Logs anzeigt. **Strg+C** beendet alle; jeder Knoten speichert vorher seine Daten.

**Windows**

```bat
start-local.bat
```

(in PowerShell: `.\start-local.bat`). Jeder Knoten öffnet sich in einem eigenen Fenster. Diese Fenster zeigen nur Logs an und nehmen keine Eingaben an. Einen Knoten mit **Strg+C** in seinem Fenster beenden; wird das Fenster mit X geschlossen, wird nicht gespeichert.

Beide Skripte reichen zusätzliche Argumente an jeden Knoten weiter, z. B. `./start-local.sh --key.mode EXACT`.

**Manuell** (ein Terminal pro Knoten, praktisch, um jedes Log einzeln zu sehen):

```bash
java -jar target/kv-store.jar --id 0
java -jar target/kv-store.jar --id 1
java -jar target/kv-store.jar --id 2
```

Ein Knoten ist bereit, sobald er `listening on 127.0.0.1:500X` ausgibt.

## Client benutzen

Ein **neues** Terminal im Projektordner öffnen:

```bash
java -cp target/kv-store.jar com.kvstore.client.ClientShell --host 127.0.0.1 --port 5000
```

(unter Windows `target\kv-store.jar`). Standardwerte: `--host 127.0.0.1 --port 5000`.

```
Connected! Commands: SET <key> <value> | GET <key> | EXIT
> SET capital Berlin
OK
> GET capital
Berlin
> GET unknown
ERROR: NOT_FOUND
> EXIT
```

- Alles nach dem Schlüssel ist der Wert, er darf also Leerzeichen enthalten: `SET greeting Hello World`.
- Das `>` ist die Eingabeaufforderung des Clients. **Nicht selbst eintippen.** `> SET ...` wird als unbekannter Befehl abgelehnt. Wer `> GET ...` versehentlich im normalen Terminal statt im Client eingibt, erzeugt dort eine leere Datei namens `GET`.
- Um die Weiterleitung zu sehen: `SET` auf einem Knoten, `GET` auf einem anderen (`--port 5002`). Beide liefern denselben Wert.

## Konfiguration

Alle Einstellungen stehen in `config.properties` im Arbeitsverzeichnis, und nur die Klasse `Config` liest sie. Nichts ist fest im Code verdrahtet. Fehlt die Datei, gelten die folgenden Standardwerte.

| Schlüssel | Standard | Bedeutung |
| --- | --- | --- |
| `key.maxLength` | `16` | Maximale Schlüssellänge in Zeichen |
| `key.mode` | `MAX` | `MAX`: 1 bis 16 Zeichen. `EXACT`: genau 16 Zeichen |
| `value.maxLength` | `4080` | Maximale Länge eines Werts in Zeichen |
| `store.maxEntries` | `256` | Maximale Anzahl Einträge **pro Knoten** |
| `protocol.maxLineBytes` | `65536` | Maximale Größe einer NDJSON-Zeile in Bytes |
| `server.bindAddress` | `127.0.0.1` | Netzwerkschnittstelle; `0.0.0.0` für ein echtes Netzwerk |
| `nodes` | `127.0.0.1:5000,127.0.0.1:5001,127.0.0.1:5002` | Alle Knoten als `host:port`; Position in der Liste = Knoten-ID |
| `forward.timeoutMs` | `2000` | Timeout für Verbindung zu und Antwort von einem anderen Knoten |
| `replication.enabled` | `false` | Reserviert, noch ohne Wirkung (siehe Einschränkungen) |
| `persistence.enabled` | `true` | Laden beim Start / Speichern beim Herunterfahren |
| `storage.dir` | `data` | Ordner für die Dateien `node-<id>.json` |

Rangfolge: eingebaute Standardwerte < `config.properties` < Kommandozeile. Jeder Schlüssel kann auf der Kommandozeile als `--key value` oder `--key=value` überschrieben werden:

```bash
java -jar target/kv-store.jar --id 1 --key.mode EXACT --server.bindAddress=0.0.0.0
java -jar target/kv-store.jar --id 0 --config other.properties
```

Hinweise:

- `--id N` wählt den Knoten: Die N-te Adresse in `nodes` ist die eigene Adresse.
- **Alle Knoten müssen dieselbe `nodes`-Liste verwenden.** Sonst sind sie sich uneinig, welcher Knoten für einen Schlüssel zuständig ist.
- `.properties`-Dateien erlauben keine Kommentare am Zeilenende. Kommentare in eine eigene Zeile schreiben.
- Längen werden in Zeichen (Unicode-Codepoints) gezählt, nicht in Bytes. Ein leerer Wert ist erlaubt, ein leerer Schlüssel nicht.

## Protokoll

Jede Nachricht ist ein JSON-Objekt in einer Zeile, UTF-8, abgeschlossen mit `\n` (ein `\r` davor wird toleriert). Jede Anfrage bekommt genau eine Antwortzeile, und die Verbindung bleibt für weitere Anfragen offen.

Client → Server:

```json
{"op":"SET","key":"capital","value":"Berlin"}
{"op":"GET","key":"capital"}
```

Server → Client:

```json
{"status":"OK"}
{"status":"OK","value":"Berlin"}
{"status":"ERR","code":"NOT_FOUND"}
```

Server → Server: dieselbe Anfrage mit `"fwd":true`, z. B. `{"op":"SET","key":"capital","value":"Berlin","fwd":true}`. `REPLICATE` ist für den Verkehr zwischen Servern reserviert; schickt ein Client es, erhält er `BAD_REQUEST`.

| Fehlercode | Wann |
| --- | --- |
| `BAD_REQUEST` | Ungültiges JSON, unbekannte `op`, fehlender Wert oder Zeile länger als `protocol.maxLineBytes` (im letzten Fall wird die Verbindung geschlossen) |
| `KEY_EMPTY` | Schlüssel fehlt oder ist leer |
| `KEY_TOO_LONG` | Schlüssel ist länger als `key.maxLength` |
| `KEY_WRONG_LENGTH` | `key.mode=EXACT` und der Schlüssel hat nicht genau `key.maxLength` Zeichen |
| `VALUE_TOO_LONG` | Wert ist länger als `value.maxLength` |
| `STORE_FULL` | Ein **neuer** Schlüssel kommt an und der zuständige Knoten hat bereits `store.maxEntries` Einträge (Überschreiben eines vorhandenen Schlüssels ist immer erlaubt) |
| `NOT_FOUND` | GET für einen nicht vorhandenen Schlüssel |
| `NODE_UNAVAILABLE` | Der zuständige Knoten ist nicht erreichbar |
| `INTERNAL_ERROR` | Unerwartete Ausnahme im Server (nicht Teil des vereinbarten Protokolls) |

Schneller Test ohne Client:

```bash
printf '{"op":"SET","key":"capital","value":"Berlin"}\n' | nc 127.0.0.1 5000
```

## Persistenz

Jeder Knoten hat seine eigene Datei `data/node-<id>.json`. Es gibt keine gemeinsame Datei und keine Datenbank.

```json
{
  "nodeId" : 2,
  "savedAt" : "2026-12-06T02:28:09.612027Z",
  "count" : 1,
  "entries" : { "capital" : "Berlin" }
}
```

1. **Start:** Ist die Datei vorhanden, wird sie geladen, außer ihre `nodeId` passt nicht zur ID des Knotens (dann wird sie mit einer Warnung ignoriert). Ohne Datei startet der Knoten leer.
2. **Betrieb:** Alle Daten liegen im Arbeitsspeicher; die Datei wird nicht angefasst.
3. **Herunterfahren (Strg+C / SIGTERM):** Der Knoten nimmt keine Anfragen mehr an, schreibt `node-<id>.json.tmp` und ersetzt dann die eigentliche Datei durch ein atomares Verschieben. Ein Absturz hinterlässt daher nie eine halb geschriebene Datei.

Der Ordner `data/` steht in `.gitignore`. Für einen Neustart ohne Daten alle Knoten beenden und den Ordner löschen.

## Betrieb auf mehreren Rechnern

Bisher nur auf einem Rechner getestet. Für mehrere Rechner (z. B. über Tailscale) ändert sich nur die Konfiguration, der Code bleibt gleich:

```properties
server.bindAddress=0.0.0.0
nodes=100.x.x.1:5000,100.x.x.2:5000,100.x.x.3:5000
```

Auf jedem Rechner **dieselbe** `config.properties` verwenden, Rechner *i* mit `--id i` starten und den Port in der Firewall freigeben. Clients verbinden sich mit `--host <IP eines beliebigen Knotens>`.

## Lasttest

Bei laufendem Cluster:

```bash
java -cp target/kv-store.jar com.kvstore.LoadTest --host 127.0.0.1 --port 5000 --clients 100
```

Jeder Client öffnet eine eigene Verbindung und führt ein SET und ein GET aus. Ausgegeben werden die Zahl der erfolgreichen und fehlgeschlagenen Clients, die Gesamtdauer und der Durchsatz in Operationen pro Sekunde.

## Fehlerbehebung

| Problem | Ursache / Lösung |
| --- | --- |
| `Cannot listen on 127.0.0.1:5000` | Der Port ist belegt. Unter macOS nutzt der AirPlay-Empfänger oft Port 5000: unter *Systemeinstellungen → Allgemein → AirDrop & Handoff* abschalten oder andere Ports in `nodes` verwenden. |
| `./start-local.sh: permission denied` | `chmod +x start-local.sh` |
| `target/kv-store.jar not found` | Zuerst bauen: `mvn clean package` |
| `java` / `mvn` nicht gefunden | JDK 21 / Maven installieren und in den `PATH` aufnehmen |
| `NODE_UNAVAILABLE` | Der zuständige Knoten läuft nicht, oder seine Adresse in `nodes` ist falsch |
| Client meldet `Unknown command` | Das `>` wurde mit eingetippt |
| Knoten laufen nach Strg+C weiter (macOS/Linux) | `pkill -f kv-store.jar` |

## Bekannte Einschränkungen

- **Keine Replikation.** Jeder Schlüssel existiert auf genau einem Knoten; solange dieser ausfällt, liefern seine Schlüssel `NODE_UNAVAILABLE`. `replication.enabled` hat noch keine Wirkung.
- **Kein Rebalancing.** Ändert sich die Anzahl der Knoten, ändert sich der Eigentümer der meisten Schlüssel, und vorhandene Daten werden nicht verschoben. Die `nodes`-Liste für einen Datenbestand nicht ändern.
- **Gespeichert wird nur beim sauberen Herunterfahren.** Nach einem Absturz, `kill -9` oder dem Schließen eines Windows-Konsolenfensters mit X gehen alle Änderungen seit dem letzten Start verloren.
- **Die 256er-Grenze gilt pro Knoten.** Ein Knoten kann `STORE_FULL` melden, während die anderen noch Platz haben.
- **Keine Authentifizierung und keine Verschlüsselung.** Nur in vertrauenswürdigen Netzwerken betreiben.

## Projektstruktur

```
├── config.properties               Einstellungen (siehe Konfiguration)
├── start-local.sh / .bat           startet 3 lokale Knoten
├── pom.xml                         Maven-Build (Java 21, Jackson, JUnit 5)
└── src/main/java/com/kvstore/
    ├── common/                     Config, Validator, Message, ErrorCode, NodeAddress, Ndjson, NdjsonReader, KeyValueStore
    ├── server/                     ServerMain (Einstiegspunkt), KvServer (TCP), LocalRequestHandler, InMemoryKeyValueStore
    ├── distributed/                Partitioner, DistributedRequestHandler (Weiterleitung), PeerClient (Knoten zu Knoten)
    ├── persistence/                JsonPersistence
    ├── client/                     ClientShell (interaktive Shell), KvClient
    └── LoadTest.java               Lasttest mit vielen parallelen Clients
```
