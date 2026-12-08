# Glosor

Android-app för veckans glosläxa. Fungerar helt utan nätverk – appen saknar internetbehörighet.

## Så tränar appen
Byggd på inlärningsprinciperna: aktiv återkallning, intervallrepetition, dubbelriktad träning, egna meningar och uppläsning.

- **Tre högar:** Kan (repetera senare) · Osäker (repetera snart) · Kan inte (repetera ofta – kommer tillbaka i samma pass).
- **Schema:** lär in → 10 min → 1 dag → 3 dagar → 7 dagar → 14 dagar → 30 dagar (→ 60 dagar).
- **Veckoplan inför förhöret** (räknas bakåt från förhörsdagen):
  lär in samtliga → aktiv återkallning → stavning och svåra ord → simulerat glosförhör → snabb repetition på förhörsdagen → sedan repetition för långtidsminnet.
- **Dagligt pass (~10 min):** nya ord (läs, lyssna, säg högt) → svenska → engelska utan facit → skriv orden → orden som blev fel → egen mening med det svåraste ordet.
- **När kan man en glosa?** Fem prickar per ord: förstå (läsa), översätta svenska → främmande, stava, egen mening, minnas efter veckor.
- **Påminnelser:** på valda tider, bara när det finns något att träna, plus "första minnestestet" 10 minuter efter inlärning.

## Läsa in glosor
- Fota läxan, välj bilder, PDF eller textfil, eller klistra in text. Dela en skärmdump till appen fungerar också.
- Textigenkänning med Tesseract (svenska, engelska, tyska, franska, spanska) direkt på telefonen.
- Kolumner känns igen automatiskt; allt kan rättas innan listan sparas.

## Bygga
GitHub Actions bygger en APK vid varje push till `main` (fliken Actions → senaste körningen → Artifacts).

För att APK:n ska kunna uppdateras utan avinstallation, lägg in signeringsnyckeln som repo-secrets:
`SIGNING_KEYSTORE_B64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.
Utan dem signeras APK:n med en tillfällig debug-nyckel.

Språkdata: `tessdata_fast` (Apache 2.0). Typsnitt: Patrick Hand (SIL OFL).
