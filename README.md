# Auction Mod

Client-seitige Fabric-Mod für Stream-Auktionen auf SMPs wie Donut. Zuschauer zahlen dir mit `/pay`, die Mod erkennt
die Zahlung im Chat und zeigt Gebote live auf einer Tafel vor dir an, mit schwebendem Item, Countdown, Top 3 und
Snipe-Schutz. Der Server braucht nichts, andere Spieler sehen die Mod nicht.

**Version:** Minecraft 1.21.11, Fabric Loader ≥ 0.17, Fabric API.

## Installation

1. Fabric Loader für 1.21.11 installieren.
2. Fabric API und `auction-mod-<version>.jar` in den `mods`-Ordner legen.
3. Spiel starten, Taste **K** öffnet das Menü, **N** startet eine Schnell-Auktion mit dem Item in der Hand.

## Bedienung

- **Neue Auktion:** Item aus der Hand nehmen oder suchen, Dauer (`60s`, `5m`, `1h`), optional Mindestgebot und
  Itemwert, dann starten. Die Tafel erscheint vor dir.
- **Schnell-Auktion:** Item in die Hand nehmen und **N** drücken. Startet sofort mit Standarddauer und
  -mindestgebot aus den Einstellungen. Verzauberungen und Namen werden mit übernommen.
- **Schnellwahl im Menü:** Knöpfe für Dauer (30s bis 5m) und Mindestgebot/Preis (1M bis 50M). Zuletzt versteigerte
  Items stehen oben im Raster.
- **Sofortkauf:** Preis festlegen. Wer den Preis zuerst zahlt (auch in Teilzahlungen), bekommt das Item.
- **Gebote:** Jede Zahlung zählt, Zahlungen eines Spielers werden addiert. Unter dem Mindestgebot gilt sie als Spende.
- **Mehrere Auktionen:** Zahlungen gehen an die fokussierte Auktion (Taste **J** wechselt). Ein Sofortkauf bekommt
  eine Zahlung, die genau seinem Restpreis entspricht. Falsch zugeordnete Zahlungen lassen sich im Menü verschieben.
- **Gewinn/Verlust:** Kaufst du im Donut-Auktionshaus, merkt sich die Mod den Preis aus "You bought …" und schlägt ihn
  als Itemwert vor.
- **Blockoptik:** Unter "Blockoptik" einen echten Block und einen Zielblock wählen. Der Block sieht dann in deinem
  Client wie der Zielblock aus und heißt auch so. Optional per Taste an/aus (in den Steuerungs-Einstellungen belegen).

## Tafel und Effekte

- Tafel mit Führendem samt Spielerkopf, Zeitbalken mit Verlauf (Akzent → Orange → Rot), Top 3 in zwei Spalten.
- Neben der Tafel schwebt das Item über einem drehenden Neon-Ring, darunter die Verzauberungen. Der Name hat die
  Farbe der Seltenheit.
- Jedes Gebot steigt als "+$2M Name" über der Tafel auf. Wird jemand überboten, blitzt "ÜBERBOTEN!" auf.
- Viele Gebote in kurzer Zeit: Anzeige "HEISS", Flammen am Ring.
- Letzte 5 Sekunden: großer Countdown über dem Item mit steigenden Tönen.
- Sieg: Banner "GEWONNEN" (bzw. "VERKAUFT"), großer Kopf des Gewinners, Konfetti, Siegesmelodie.
- Einstellungen: Farbschema (Gold, Neon, Eis, Minimal), Größe (0.6–1.6), Höhe, Seite (Links, Mitte, Rechts).
  Standard ist links vom Fadenkreuz, damit Mitte und Hand frei bleiben.

## Andere Server

Eingebaut sind die Formate von Donut (`Name paid you $5M`), EssentialsX (`$5,000 has been received from Name.`) und
deutschen Servern (`Name hat dir $ 1 gezahlt`). Dazu viele englische und deutsche Varianten (`has paid you`,
`You received $1 from Name`, `hat dir … überwiesen`, `Du hast $ 1 von Name erhalten`), auch mit Rang in Klammern
vor dem Namen. Die Spielsprache ist dabei egal.
Für andere Server ein Muster in `config/auctionmod/config.json` unter `paymentPatterns` ergänzen, mit den Gruppen
`(?<player>…)` und `(?<amount>…)`. Im Menü unter "Einstellungen" kannst du eine Chat-Zeile einfügen und siehst sofort,
ob sie erkannt wird.

## Entwicklung

```bash
./gradlew build          # Jar in build/libs, inklusive Tests
./gradlew test           # nur die Tests des Auktionskerns
./gradlew runClient      # Testclient
```

In der Entwicklungsumgebung gibt es zusätzlich `/auctiondev pay <Spieler> <Betrag>`, `/auctiondev line <Text>` und
`/auctiondev demo`. Diese Befehle sind in der fertigen Mod nicht vorhanden.

Plan und Entscheidungen: [PLAN.md](PLAN.md).
