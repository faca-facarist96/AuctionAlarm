# AuctionAlarm (Android)

Meldet aufs Handy, wenn deine Auktionen in WoW Forever verkauft wurden, und schlägt Alarm,
wenn ein Item zu deinem Wunschpreis angeboten wird. Daten: Blizzard Battle.net Game Data API
(stündliches Abbild des Auktionshauses).

## APK bauen
- **GitHub:** Repository hochladen; der Workflow `Build APK` baut die App und legt sie unter
  *Releases → latest → AuctionAlarm.apk* ab.
- **Android Studio:** Ordner öffnen, warten bis Gradle fertig ist, dann *Build → Build App Bundle(s) / APK(s) → Build APK(s)*.

## Einrichten
1. Battle.net-API-Client anlegen: https://develop.battle.net → API Access → Create Client.
2. App öffnen, Client ID und Secret eintragen, Auktionshaus wählen (oder «Automatisch»).
3. «+ Auktion»: Item, Menge, Preis pro Stück und Laufzeit eintragen.
4. «+ Alarm»: Item und Höchstpreis pro Stück.

Die App prüft etwa alle 15 Minuten (Android kann das im Stromsparmodus verzögern).
Abgebrochene Auktionen in der App löschen, sonst werden sie als verkauft gemeldet.
