# Glosor

Android-app för veckans glosläxa. Fungerar helt utan nätverk – appen saknar internetbehörighet.

## Så tränar appen
Byggd på inlärningsprinciperna: aktiv återkallning, intervallrepetition, dubbelriktad träning, egna meningar och uppläsning.

- **Tre högar:** Kan (repetera senare) · Osäker (repetera snart) · Kan inte (repetera ofta – kommer tillbaka i samma pass).
- **Schema:** lär in → 10 min → 1 dag → 3 dagar → 7 dagar → 14 dagar → 30 dagar (→ 60 dagar).
- **Veckoplan inför förhöret** (räknas bakåt från förhörsdagen):
  lär in samtliga → aktiv återkallning → stavning och svåra ord → simulerat glosförhör → snabb repetition på förhörsdagen → sedan repetition för långtidsminnet.
- **Dagligt pass (~10 min):** nya ord (läs, lyssna, säg högt) → svenska → engelska utan facit → skriv orden → orden som blev fel → egen mening med det svåraste ordet.
- **När kan man en glosa?** Sju prickar per ord enligt punkt 6: förstå när man hör det, förstå när man läser det, översätta från svenska, uttala korrekt, stava korrekt (två gånger utan hjälp), egen mening, minnas efter flera veckor. Först när alla är gröna räknas ordet som kunskap (⭐).
- **Rättstavning:** felaktiga bokstäver markeras, och efter ett fel skriver man av rätt stavning innan man går vidare.
- **Uttal:** 🔊 och 🐢 (långsamt) på varje kort. Uttalsövning med taligenkänning på enheten om telefonen har den offline, annars lyssna–säg–jämför.
- **Djupförståelse (kan slås av/på):** förklaring och mening på gloskorten, lucktexter i passen och en egen flik med betydelse, ordet i sammanhang, synonymer, egen mening och andra betydelser.
- **Synonymläge (av/på):** visar och tränar synonymer och godtar synonymer när man skriver (inte i glosförhöret).
- **Påminnelser:** på valda tider, bara när det finns något att träna, plus "första minnestestet" 10 minuter efter inlärning.

## Grammatik
Tre fördjupningsdelar för 13–15 år: svensk (9 ämnen), engelsk (10) och fransk (12) grammatik. Varje ämne har förklaringar, tabeller, exempel (engelska och franska går att lyssna på), minnesramsor och ett självtest där svarsalternativen blandas. Resultaten sparas och ämnen som behöver repeteras (under 80 % eller efter 1, 3, 7, 14, 30 dagar) markeras.

## Slå upp
Sökrutan på startsidan slår upp ord på svenska, engelska och franska: betydelse (svensk definition ur Folkets lexikon, engelsk ur WordNet), översättningar, exempelmeningar med översättning, synonymer, böjningar, genus och uttal. Tryck på ett ord för att slå upp det; uppslagna ord kan läggas till i en gloslista.

## Stavningsläge
Med stavningsläget på (listsidan eller Inställningar) skriver man svaret på kortet innan det vänds. Sedan vänds kortet, felaktiga bokstäver markeras och rätt stavning skrivs av. Hörövningen blir diktamen.

## Franska
- Genus: le/la visas på korten i blått (maskulinum) och rosa (femininum); övningen "Le eller la?" tränar genus.
- När man skriver: artikeln hör till glosan (saknad eller fel artikel = Osäker), accentfel = Osäker.
- Accenttangenter (é è ê à â ç ù û ô î ï ë œ) under skrivfälten. Även för tyska och spanska.
- Inbyggd fransk ordbok: genus ur Lefff, franska synonymer och betydelse (på engelska) ur WOLF/Open Multilingual Wordnet.

## Läsa in glosor
- Skriv in listan själv rad för rad, fota läxan, välj bilder, PDF eller textfil, eller klistra in text. Dela en skärmdump till appen fungerar också.
- Textigenkänning med Tesseract (svenska, engelska, tyska, franska, spanska) direkt på telefonen.
- Kolumner känns igen automatiskt; allt kan rättas innan listan sparas.

## Ladda ner
Senaste versionen: **https://github.com/DadCoo1/Glosor/releases/latest/download/Glosor.apk** (kräver inloggning så länge repot är privat).
Alla versioner: https://github.com/DadCoo1/Glosor/releases

## Bygga
GitHub Actions bygger och signerar en APK vid varje push till `main` och publicerar den som en release (v1.0.<körningsnummer>).

För att APK:n ska kunna uppdateras utan avinstallation, lägg in signeringsnyckeln som repo-secrets:
`SIGNING_KEYSTORE_B64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.
Utan dem signeras APK:n med en tillfällig debug-nyckel.

Språkdata: `tessdata_fast` (Apache 2.0). Ordbok: WordNet 3.0 © Princeton University (WordNet-licens), filtrerad till vanliga ord. Franska: WOLF (CeCILL-C) via Open Multilingual Wordnet 1.4 och Lefff 3.4 (LGPL-LR). Svenska–engelska: Folkets lexikon, KTH (CC BY-SA 2.5). Typsnitt: Patrick Hand (SIL OFL).
