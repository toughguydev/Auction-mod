# Auction Mod – Plan

Client-seitige Fabric-Mod für Streamer auf SMPs wie Donut oder Hugo. Zuschauer zahlen mit `/pay`, die Mod erkennt
die Zahlung im Chat und zeigt sie auf einer Tafel in der Welt an. Andere Spieler sehen von der Mod nichts.

## Entscheidungen

| Thema | Entscheidung |
|---|---|
| Plattform | Fabric, nur Client. Zuerst 1.21.11, danach 26.2 |
| Gebote | Jede Zahlung zählt. Zahlungen eines Spielers addieren sich. Das höchste Gebot gewinnt, niemand bekommt Geld zurück |
| Gleichstand | Wer den Betrag zuerst erreicht hat, führt |
| Mindestgebot | Optional. Darunter zählt die Zahlung als Spende und wird so angezeigt |
| Sofortkauf | Wer als Erster den Preis erreicht (auch in Teilzahlungen), bekommt das Item. Ohne Zeitlimit möglich |
| Anti-Snipe | Gebot in den letzten 10 s, mind. 10 % über dem Top-Gebot: Restzeit wird auf 30 s gesetzt (max. 2×). Kleinere Erhöhung: Restzeit wird auf 10 s gesetzt (max. 6×). Gesetzt, nicht addiert, deshalb stapelt sich nichts. Alles einstellbar |
| Mehrere Auktionen | Ja. Zuordnung einer Zahlung: 1. Sofortkauf, dessen Restpreis genau passt, 2. fokussierte Auktion, 3. zuletzt gestartete. Ohne laufende Auktion: Liste "nicht zugeordnet", im Menü zuweisbar |
| Gewinn/Verlust | Einnahmen minus Itemwert. Der Itemwert wird aus "You bought 1 X for $Y" (Donut-Auktionshaus) gemerkt und vorgeschlagen, oder von Hand eingetragen |
| Blockoptik | Nur lokal. Ein Block sieht aus wie ein anderer und trägt dessen Namen. Ein- und ausschaltbar, auch per Taste |
| Design | Eigenes Design, keine Kopie der Vorlage |

## Erkennung der Zahlungen

- Nur System-Nachrichten werden ausgewertet, keine signierten Spieler-Chats und keine Actionbar.
- Die Muster sind am Zeilenanfang und -ende verankert. Eine getippte Zeile wie `[VIP] Troll: Mathios7 paid you $5M`
  passt deshalb nicht.
- Eingebaut: Donut (`Mathios7 paid you $5M`, Bedrock-Spieler mit Punkt) und EssentialsX (`$5,000 has been received from X.`).
- Weitere Server: eigenes Muster in `config/auctionmod/config.json` unter `paymentPatterns` eintragen, mit den Gruppen
  `(?<player>…)` und `(?<amount>…)`. Im Menü unter Einstellungen lässt sich eine Chat-Zeile testen.
- Das Format von Hugo SMP ist noch nicht bekannt. Sobald eine echte Zeile vorliegt, kommt ein Muster dazu.

## Aufbau

```
dev.auctionmod.core     Logik ohne Minecraft: Money, ChatParser, Auction, AuctionManager, AntiSnipe (mit Tests)
dev.auctionmod.client   Einstieg, Konfiguration, Speicherung, Steuerung, Blockoptik
  .world                Tafel aus lokalen Display-Entities (negative IDs, nie an den Server gesendet)
  .ui                   Design-System (Theme), eigene Widgets, HUD, Menü
dev.auctionmod.mixin    Blockoptik: Blockmodell, Render-Schicht, Item-Modell, Namen
```

Die Tafel besteht aus Vanilla-Display-Entities statt eigenem Render-Code. Das ist stabil über Versionen und
bringt Interpolation, Glow und Billboard-Ausrichtung mit.

## Design

- Dunkle Fläche (`#0E1116`), Akzent Gold (`#FFC857`) für Auktionen, Cyan (`#4DD8FF`) für Sofortkauf,
  Mint (`#5CFFB0`) für neue Gebote und Gewinner, Violett (`#B58CFF`) für Spenden und Snipe-Schutz,
  Rot (`#FF5A5A`) nur in den letzten 10 Sekunden.
- Tafel: Akzentkante, Status mit Glanz-Verlauf, Itemname, großer Betrag, Führender, Zeitbalken, Top 3, Fußzeile.
- Animationen: Einblenden mit leichtem Überschwingen, Zahlen laufen hoch, Puls und Funken bei Geboten,
  Item dreht und schwebt mit Glow, Countdown rot pulsierend, Totem- und Feuerwerks-Partikel beim Sieg.
- Töne: Glocke beim Start, Chime bei Geboten, Ticken in den letzten 5 Sekunden, Fanfare beim Ende. Abschaltbar.

## Tasten

| Taste | Funktion |
|---|---|
| K | Menü öffnen/schließen |
| J | Fokus auf nächste laufende Auktion |
| (frei) | Blockoptik an/aus |

## Meilensteine

1. [x] Auktionskern mit Tests
2. [x] Zahlungserkennung Donut und EssentialsX
3. [x] Fabric-1.21.11-Gerüst, Menü, Tasten, Speicherung
4. [x] Tafel und Item in der Welt, Animationen
5. [x] Mehrere Auktionen, Übersicht, Gewinner-Ansicht
6. [x] Blockoptik
7. [ ] Test auf Donut mit echtem Account
8. [ ] Hugo-Format ergänzen
9. [ ] Portierung auf 26.2 (braucht Java 25)

## Offene Punkte

- Echte Chat-Zeilen von Hugo SMP fehlen noch.
- Itempreise: Außer dem Einkauf im Auktionshaus gibt es noch keine Preisquelle. `/sell`-Preise stehen auf Donut
  in einer GUI, die müsste man im Spiel ansehen, um sie auszulesen.
- Für 26.2 braucht der Build Java 25, das hier noch nicht installiert ist.
