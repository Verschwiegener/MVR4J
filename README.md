# MVR4J

Liest und schreibt MVR-Dateien (My Virtual Rig, DIN SPEC 15801) mit einem
unveränderlichen Modell und tauscht sie über MVR-xchange aus. Java 21, keine
Abhängigkeiten.

```java
// als Stream: jede eingebettete Datei (GDTF, 3D-Modelle) wird beim Lesen übergeben
MvrFile file = MvrReader.create().read(in, (name, data) -> store(name, data));
for (MvrScene.Placement placement : file.scene().fixtures()) {
	MvrFixture fixture = (MvrFixture) placement.object();
	System.out.println(fixture.name() + " " + fixture.gdtfSpec() + " " + fixture.gdtfMode()
			+ " bei " + placement.globalMatrix());
}

// von der Festplatte: Dateien werden erst beim Öffnen entpackt
try (MvrArchive archive = MvrReader.create().open(Path.of("Halle.mvr"))) {
	String gdtf = archive.file().resource("Robe@Robin Spiider").orElseThrow();
	try (InputStream in = archive.openResource(gdtf)) { ... }
}

// schreiben: Dateien kommen aus beliebigen Quellen und werden erst beim Schreiben geöffnet
MvrWriter.create().write(scene, Map.of("Robe@Robin Spiider.gdtf", () -> Files.newInputStream(gdtf)), out);
```

## Eigenschaften

- **Streams, nichts auf der Festplatte.** `read(InputStream, ResourceHandler)`
  liest das Archiv Eintrag für Eintrag und reicht jede Datei als Stream weiter,
  große MVRs müssen nie ganz in den Speicher. `GeneralSceneDescription.xml` darf
  an beliebiger Stelle im Archiv stehen. `open(Path)` liest über das zentrale
  Verzeichnis und kann damit auch STORED-Einträge mit Data-Descriptor, die ein
  Stream nicht lesen kann.
- **Kein globaler Zustand.** `MvrReader` und `MvrWriter` sind unveränderlich
  und threadsicher, das Modell (`de.verschwiegener.mvr.model`) besteht aus
  Records.
- **Round-Trip ohne Verlust.** Was die Library nicht im Detail modelliert
  (UserData, Mappings, Protocols, Alignments, Connections, Gobo, Sources,
  Projections, MappingDefinition, Elemente neuerer Versionen, unbekannte
  Objekttypen), bleibt als `RawXml` erhalten und wird an seiner Stelle wieder
  geschrieben. Lesen → Schreiben → Lesen ergibt dasselbe Modell.
- **Schreibt nach Schema.** Elemente in der Reihenfolge des MVR-1.6-Schemas,
  Zahlen ohne Exponent, gleiche Szene ergibt dieselbe Datei (feste
  Zeitstempel). Getestet gegen `src/test/resources/mvr.xsd`.
- **Tolerant mit echten Dateien.** Einzelne kaputte Werte (Matrix, UUID, Zahl,
  Adresse) werden zu `MvrFile.warnings()` statt zu einem Abbruch. Objekte ohne
  gültige UUID bekommen eine aus ihrer Stelle in der Datei abgeleitete, die bei
  jedem Lesen gleich ist. Füllbytes nach dem Wurzelelement werden ignoriert.
- **Sicher.** Kein DOCTYPE, keine externen Entities, Größengrenze gegen
  Zip-Bomben (`withMaxSize`), Dateinamen mit `..` werden ausgelassen.

## Modell

| MVR | Typ |
|---|---|
| `GeneralSceneDescription` / `Scene` | `MvrScene` (Version, Provider, UserData, Layer, AUXData) |
| `Layer` | `MvrLayer` |
| `Fixture` | `MvrFixture` (UUID, Name, Matrix, GDTFSpec/Mode, FixtureID, FixtureIDNumeric, UnitNumber, CustomId, Classing, Focus, Position, Color, Adressen, multipatch, ChildList) |
| `SceneObject`, `Truss`, `Support`, `VideoScreen`, `Projector` | `MvrSceneObject` mit `Type` |
| `GroupObject` | `MvrGroupObject` |
| `FocusPoint` | `MvrFocusPoint` |
| `Geometry3D`, `Symbol` | `MvrGeometry.Geometry3D`, `MvrGeometry.Symbol` |
| `AUXData`: `Class`, `Symdef`, `Position` | `MvrAuxData`, `MvrClass`, `MvrSymdef`, `MvrPosition` |
| `Addresses` | `MvrAddresses` (DMX-Adressen und `Network` als RawXml) |

Konventionen:

- **Matrix** wie in der Datei: Achsen u, v, w und Offset o in Millimetern,
  Z nach oben (`MvrMatrix`). `MvrScene.placements()` liefert jedes Objekt mit
  seiner Lage in Szenenkoordinaten (Layer, Gruppen und Eltern multipliziert).
- **Adressen:** `MvrAddress(dmxBreak, absolute)`. Der Break zählt wie in MVR ab
  0 (Break 0 ist `DMXBreak="1"` in GDTF). `absolute` zählt über alle
  Universen (Universum 2, Adresse 1 = 513), `"2.1"` wird beim Lesen umgerechnet.
  0 heißt nicht gepatcht.
- **Dateiverweise:** Programme schreiben `GDTFSpec` mit oder ohne `.gdtf` und
  in anderer Groß-/Kleinschreibung. `MvrFile.resource(name)` findet die Datei
  im Archiv.

## Bauen und testen

```bash
mvn install
mvn test -Dmvr.samples=/pfad/zu/mvrs   # zusätzlich echte Dateien: Stream = Archiv, Round-Trip
```

Getestet mit 55 echten Dateien (MVR 1.4 bis 1.6 aus Vectorworks, pymvr und
BlenderDMX): alle gelesen, ohne Warnungen, Round-Trip ohne Unterschied.

## MVR-xchange

Package `de.verschwiegener.mvr.xchange`, ebenfalls ohne Abhängigkeiten: mDNS,
TCP und WebSocket kommen aus dem JDK.

```java
MvrExchange exchange = MvrExchange.start(
		ExchangeConfig.tcp("FOH", stationUuid, "ZeusLightingX", "default"),   // oder ExchangeConfig.webSocket(…, URI)
		fileUuid -> Files.newInputStream(fileOf(fileUuid)),                     // eigene Dateien ausliefern
		new ExchangeListener() {                                                // auf Threads der Library, nicht blockieren
			public void commitReceived(Station from, Commit commit) { … }
		});
exchange.stations();                                                            // Stationen der Gruppe
exchange.commit(Commit.of(UUID.randomUUID(), stationUuid, "Halle.mvr", "Neue Traverse", Files.size(rig)));
Path file = exchange.request(fileUuid, (data, size) -> { Files.copy(data, target); return target; });
exchange.close();                                                               // MVR_LEAVE, mDNS-Goodbye, Threads beenden
```

- **TCP-Modus:** Jede Station hat einen Server und kündigt ihn per mDNS als
  `<Gruppe>._mvrxchange._tcp.local.` an, mit `StationName` und `StationUUID` im
  TXT-Record (wie Spezifikation und BlenderDMX). Gefundene Stationen der Gruppe
  werden mit `MVR_JOIN` begrüßt. Eine Nachricht ist eine Verbindung, eine Datei
  kommt als Paket vom Typ 1 zurück. Stationen ohne Multicast lassen sich mit
  `withPeers(…)` direkt eintragen. Andere Responder benennen eine zweite
  Station derselben Gruppe um (`Gruppe #2` bei Avahi, `Gruppe (2)` bei
  Bonjour), das wird erkannt. Gegen Avahi geprüft (`avahi-browse`,
  `avahi-publish`), in beide Richtungen.
- **WebSocket-Modus:** Alle Stationen verbinden sich mit einem Server. JSON als
  Text-Nachricht, Dateien als Binär-Nachricht (in Stücken, mit Gegendruck).
  Eine Datei nach der anderen, weil Binär-Nachrichten keine Kennung haben.
- **Dateien als Stream** in beide Richtungen, nie ganz im Speicher.
- **Nachrichten:** `MVR_JOIN`, `MVR_LEAVE`, `MVR_COMMIT`, `MVR_REQUEST` mit
  ihren `_RET`. `MVR_NEW_SESSION_HOST` wird mit `OK: false` beantwortet. Beim
  Lesen tolerant: `OK` als Boolean oder Text, UUIDs in beliebiger Schreibweise,
  leere `FileUUID` in einer Anfrage heißt „neueste Version“.
- **Threads:** virtuelle Threads der Library, beim `close()` beendet. Events
  kommen der Reihe nach auf einem eigenen Thread.

Tests: zwei Stationen über TCP auf localhost, zwei über einen WebSocket-Relay im
Test, Codec für DNS und JSON. Mit echtem Multicast:
`mvn test -Dmvrx.mdns=true`.
