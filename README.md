# Trading Pro 3.0 — v0.16 Relative Strength (experimenteel)

Zie [RELEASE-v0.16-NL.md](RELEASE-v0.16-NL.md), [BACKTEST-v0.16.csv](BACKTEST-v0.16.csv) en [TEST-v0.16.txt](TEST-v0.16.txt).

# Trading Pro 3.0 — v0.14 Adaptive Intelligence (test branch)

- Live dashboard: compacte portefeuille/cash/positievelden, directe Settings (alleen bewerkbaar bij gestopte service), scanner, AI-analyse, inklapbare diagnostiek en beheer. Restposities apart. Koopstop en servicecontrole blijven zichtbaar.
- Scan: 5/15/60-minuten momentum uit werkelijk geobserveerde publieke quotes, met opbouw vanaf iedere sessie. Uitbraak boven lokaal 5-minutenhoogtepunt en verandering van rollende 24u-omzet; dit is een indicatie en geen werkelijk intervalvolume. Geen extra API-calls voor de scanner. De bestaande harde momentum-, spread-, volume- en veiligheidseisen blijven ongewijzigd.
- Geldige kandidaten gerangschikt op momentum, uitbraak en begrensde recente leeruitkomsten; volgende kandidaat wordt getest als de eerste niet in de limieten past. Maximaal drie aankoop-marktregelopvragingen per scan, bij API-fout geen fallback-order. Rotatie alleen als zichtbare observatie, geen automatische verkopen om te roteren.
- Leerhistorie v0.13 blijft bruikbaar; recency (halfwaardetijd 30 dagen), markt, momentumband en contextgroepen met minimaal 20 observaties. Bounded ranking 0,8–1,2. Geen automatische wijziging van ordergrootte of risico. Matched 15-minuten shadow-paper vergelijking tussen baseline en adaptief (indicatieve spread, fee en slippage), sessiegebonden, geen echte/paper account orders en geen training op verzonnen P&L.
- Winst: één gedeeltelijke winstname van maximaal 40% bij ten minste 8% gemarkeerde winst én sterk kort momentum, alleen als beide delen boven het marktminimum blijven. Een bevestigde deeluitvoering wordt bijgehouden; het restant blijft bewaakt. Verplichte exits, hard stop, dagverlies en trailing stop blijven voorrang houden. Geen nieuwe trim tijdens koopstop.
- Bestaande journal versie/pakketnaam behouden; aanvullende velden optioneel, geen reset. Geen echte testorders of signingmateriaal in repository. Pure Java tests lokaal; Android/JSON-regressie en APK-build via CI. Geen bewezen winstgevendheid en geen device-test.

# Trading Pro 3.0 — v0.13 (experimental source branch)
## v0.13 — Langer winsttrades vasthouden en leren van live resultaten
- Bij sterk, vers, doorlopend momentum kan het koersdoel in grotere stappen (4% van instap in plaats van 2,5%) worden verhoogd tot maximaal 20% boven de instap. Zonder sterk momentum blijft de take-profit gelden. Stop-loss, trailing stop die nooit daalt, dagverlies en reeds vastgezette uitstap hebben altijd voorrang.
- Live leermodel verzamelt maximaal 600 volledig gesloten botposities, inclusief de netto-opbrengst en kosten van bevestigde deeluitvoeringen. Geen paper-, externe of verzonnen historie. Open orders en bestaande posities zonder leercontext tellen niet mee als afgeronde training.
- Na minimaal 20 vergelijkbare uitkomsten per markt of momentumgroep kan het model de rangorde van reeds geldige signalen binnen een begrensde factor 0,8–1,2 aanpassen. Geen automatische verhoging van ordergrootte, risico of andere veiligheidslimieten; geen winstgarantie. Historie en context worden lokaal opgeslagen; geen live-testorders.
- Pure-Java tests zijn offline uitgevoerd. JSON-journaltests en Android-build moeten nog slagen voordat een live APK wordt gebruikt. Dit is een afzonderlijke experimentele branch, niet in de v0.12 hoofdversie gemengd.


## v0.12 — Kapitaalcontrole en transparantie
- Standaardprofielen blijven ongewijzigd. Live Custom kan na expliciete bevestiging tot 100% allocatie worden ingesteld, zonder automatisch te starten of aankopen te activeren. Paper blijft maximaal 80%.
- Bij 100% wordt het vaste toegewezen botbudget als totale kostprijsgrens gebruikt. Bij lagere percentages blijft de bestaande conservatieve grens op basis van de laagste van botwaarde en budget behouden. Beschikbaar EUR, botkas, maximale order, dynamische coinlimiet, fee-buffer, risicopercentage, positielimiet, dagverliesstop, verse marktdata en orderjournaal blijven leidend. Het is geen garantie dat elk restant wordt geïnvesteerd.
- Dashboard toont botkas, aankoopkosten, actuele positiewaarde, allocatielimiet en -ruimte, vrij en gereserveerd EUR van de beurs, en de maximale reservering van een lokale nog niet bevestigde koop. Gereserveerd EUR wordt niet dubbel afgetrokken van beschikbaar EUR. Bij een afwijkend vrij saldo blijft de bestaande harde blokkade actief.
- Elke succesvolle marktregelcontrole wordt in de diagnostiek geregistreerd; bestaande object/singleton-array parsing behouden en base-identiteit extra gecontroleerd. Ongeldige saldodata krijgt een veilige veldspecifieke foutmelding. Een oude fout blijft als historie staan.
- Geen echte orders, geen API-credentials en geen privé signingmateriaal gebruikt. Offline pure Java tests: zie TEST_RESULTS.txt. Android/JSON-tests en unsigned APK-build staan in de CI-workflow; een geslaagde build en passende bestaande signing key zijn vereist voor een in-place APK-update. Geen installatie of live validatie uitgevoerd.
- Langere winstbewaking en verbeterd leermodel zijn vervolgwensen, niet gewijzigd in deze versie.

## v0.11 — Dynamische live-allocatie en winstbewaking

Live Aggressive/Ultra Aggressive: maximaal 25% per coin, dynamisch op basis van momentum, spread, diepte en volatiliteit. Lagere aangepaste limieten blijven behouden; paper is ongewijzigd. De bestaande absolute orderlimiet, saldo-, dagverlies-, totaalallocatie-, risicobudget- en journaalcontroles gelden nog steeds. Nieuw bevestigde aankopen krijgen een doel van 5–12,5%, uitbreidbaar tot 15% bij aanhoudend vers momentum, en een trailing stopafstand van 2–4% die pas bij 5% gunstige koersbeweging geactiveerd wordt. De initiële stop blijft 2–5%; de stop wordt nooit versoepeld. Bestaande posities en reeds ingediende orders behouden hun oude exitbeleid. Restposities onder het actuele marktminimum blijven geboekt en worden niet verkocht met een ongeldige order; ze blokkeren andere uitstappen niet. Een uitvoerbare maar tijdelijk geblokkeerde uitstap verhindert nieuwe aankopen. Afronding is uitsluitend voor de weergave. Geen winst- of uitvoeringsgarantie; stops kunnen worden overschreden.

## v0.10 — Bitvavo marktregels: objectrespons en veilige controletest

De openbare Bitvavo-API `GET /v2/markets?market=BTC-EUR` gaf rechtstreeks een JSON-object terug, terwijl de documentatie een array beschrijft. v0.9 verwachtte een array en stopte aankopen zodra het eerste geldige signaal de marktregels ophaalde. v0.10 accepteert uitsluitend een passend object of een singleton-objectarray; identiteit, EUR, handelsstatus, limit-ondersteuning, minimum/maximum, tick size en precisie blijven gevalideerd. Afwijkende gegevens geven een veilige veldspecifieke fout en mogen niet tot een order leiden. In lege-portefeuillecontrole toont het dashboard een read-only steekproef van marktregels; die wordt ook opnieuw gedaan bij expliciete hervatting (zonder POST). Risico- en orderjournaalinstellingen blijven ongewijzigd.

De CI-build test de rechtstreeks waargenomen publieke BTC-EUR-fixture en afwijkende antwoorden met een Android-compatible JSON-testdependency (niet in APK). Geen echte API-keys, saldi of orders in tests.

## v0.9 — Live diagnose en gecontroleerd hervatten

De live-service toont beschikbaar EUR met gecontroleerde tijd, laatste scan/poging, verse EUR-markten, warm-up en momentumsignalen. De laatste fout (alleen veilige foutlabels en numerieke API-codes) blijft lokaal zichtbaar, ook na een geslaagde scan of schermherstart. Bij een tijdelijke markt-/API-storing blijft koopstop actief; de service probeert weer te scannen na de passende rate-limit-wachttijd. Herstel alleen na expliciete bevestiging met **Hervat aankopen**: een nieuwe scan controleert saldo, botposities, verse koersen, dagverlies en open orders vóór toestemming voor een latere scan. Noodstop en nieuwe fouten annuleren een lopend hervatverzoek. Een hard journal-/orderblock of dagstop wordt niet door deze knop verwijderd. Start **Alleen controle** kan met een lege botportefeuille zonder pending order; pas na afzonderlijke bevestiging kunnen nieuwe kooporders volgen. Geen wijziging in ordergroottes, risicopercentages, vereiste momentum of journal-schema. Stop-loss werkt alleen bij beschikbare verbinding, service en geldige gegevens. Geen werkelijke testorders, API-sleutels of echte fondsen gebruikt.

## v0.8 — Live-botbudget wijzigen

Via **Botbudget / maximumorder aanpassen** kan de gebruiker het totale toegewezen budget en de absolute maximumorder aanpassen wanneer de service is gestopt, zonder open botposities, lopende orders of blokkade. De app controleert het beschikbare EUR-saldo met de bestaande API-koppeling. Een budgetwijziging is een allocatie, geen storting, opname of handel. Cash en dag-startbasis worden met de budgetdelta gecorrigeerd; gerealiseerd resultaat, dagstop, events en cooldowns blijven behouden. De gebruiker herstart live expliciet.

## v0.7 — Live-overzicht, trendzoom en screenshots

Het live-scherm blijft standaard beveiligd. Met **Screenshots toestaan** kan de gebruiker tijdelijk een screenshot van de status, posities en transacties maken. Het invoerscherm voor API-sleutels blijft altijd beschermd; bij het verlaten van het live-scherm wordt de blokkade hersteld. Het live-overzicht toont botwaarde, totaalresultaat, lopende ordercontrole, botposities en bevestigde transacties. Een afzonderlijke marktweergave toont echte publieke OHLCV-candles met volume, intervalkeuze en zoom; tik op een live-positie of open de marktgrafiek, kies een EUR-markt. De aparte, display-only trendcache registreert actuele botwaardes vanaf deze update, maximaal 48 uur; zoomen met plus/min en twee vingers. Geen verandering aan de handelsbeslissingen, het live-orderjournaal of risicolimieten. Stop de live-service alleen als de bot geen open posities of onopgeloste orders meer heeft, vóór installatie.

# Trading Pro 3.0 — v0.6 live spot pilot (BRONCODE)
**Status: experimentele broncode, NIET een gevalideerde live APK.** De Android SDK/build-tools en org.json-testdependency ontbreken in de huidige werkruimte. De pure Java-handelsmotor en HMAC-signer zijn getest met nagebootste beursantwoorden; nooit een echte order verzonden, geen echte API-key gebruikt, Android/Keystore/JSON/foreground-service integratie niet uitgevoerd. Gebruik geen echt geld voordat die integratie en device-reconciliatie zijn getest en je zelf expliciet instemt. Geen winstgarantie.

## Live pilot 0.6
- Vanaf het eigen Paper-dashboard opent **Open LIVE Trading** een onafhankelijk live-spotdashboard. Paper en de live-interface hebben afzonderlijke rekeningen, voorkeuren, logs en services. Geen automatisch overschrijven of omzetten van paperposities.
- Eerst kies je in Settings > Live Trading een eigen handelsprofiel; vervolgens configureer je in Live instellen zelf het startbudget, de absolute maximumorder en een unieke positieve operator-ID. De API-sleutel/secret worden uitsluitend op het toestel ingevoerd, versleuteld met Android Keystore AES-GCM. De code bevat geen opname-, transfer- of marge-endpoint.
- De eerste verbinding leest alleen saldo; configuratie slaagt alleen bij voldoende beschikbaar EUR-saldo. Beginnen met echt geld vereist een tweede, expliciete bevestiging. De key moet via Bitvavo-web worden aangemaakt met Read-only + Trade digital assets, **nooit Withdraw**. IP-whitelist waar mogelijk; mobiele IP-wijzigingen kunnen API-toegang onderbreken. Open liveposities vereisen continu internet en werkende service. Trek de key in via Bitvavo als die is gelekt of je toegang wilt stoppen. Deel nooit sleutels in chat.
- Werkelijke spotlongs worden via `POST /v2/order` als prijsbegrensde IOC-limitorders met clientOrderId, ordertype limit, unieke operatorId en self-trade-protection verzonden. API ondersteunt publieke geautomatiseerde margeorders volgens de actuele helptekst nog niet, dus live is uitsluitend 1× spot. Paper blijft automatische hefboom 1–3× ondersteunen.
- Vóór POST wordt het ordervoornemen duurzaam in het lokale livejournal opgeslagen. Maximaal één onopgeloste request. Na timeout/afwijkende order-ID of onduidelijke uitvoering geen tweede POST; originele clientOrderId wordt alleen via GET gecontroleerd. De bot boekt pas terminale, afgehandelde fills en werkelijke fees. Onbekende situaties blokkeren de bot; controleer de Bitvavo-website handmatig. Een blokkade kan alleen expliciet worden opgeheven als er geen onopgeloste order is en de bekende tegoeden beschikbaar zijn.
- Exacte decimalen, beschikbare euro en botbudget, eigen positielimieten, totale allocatie, orderboekdiepte, marktminimum, maximale base/quote, tick size en quantity decimals begrenzen nieuwe orders. De prijsbuffer is een 0,1% IOC-limiet en fee-reserve 1%; werkelijke kosten kunnen afwijken. Ongewenste uitvoeringsgegevens blokkeren het vervolg. Geen margin, short, martingale of overboeking. Een bestaande externe coin wordt niet gekocht; verkopen alleen op basis van door de bot bevestigde hoeveelheid. Handel dezelfde munten niet tegelijk handmatig.
- Verkoop op lokaal bewaakte stop, target, trailing stop of dagverliesgrens. IOC kan deels of helemaal niet gevuld worden; restanten en dust onder beursminimum zijn mogelijk en kunnen handmatig beheer vereisen. Geen beursgehoste beschermingsorders; bij offline toestand, geblokkeerde status, ontbrekende koersen of systeemstop kunnen exits uitvallen. Bij verlies zijn grotere werkelijke verliezen dan het geplande risicopercentage mogelijk.
- **Noodstop** stopt nieuwe kooporders en laat het proces proberen bestaande posities te bewaken. **Stop service** stopt ook exitbewaking; een reeds verzonden request kan nog worden uitgevoerd. Service herstart niet automatisch na reboot. Er is geen VPS of abonnement voor de app vereist; normale kosten bij de beurs gelden.
- Live gebruikt de vaste momentumstrategie uit het gekozen liveprofiel. Geen overdracht van papieren P&L of zelflerende hefboom naar echte orders. De paper-leerlaag blijft intact; live observeert uitsluitend echte bevestigde transacties. De botbudgetadministratie is onafhankelijk van overig Bitvavo-bezit. Eerste livepilot kan het toegewezen budget niet automatisch vergroten. Budget aanpassen, keyrotatie en reset van een gestarte liveadministratie moeten later met betrouwbare reconciliatie worden geïmplementeerd; verwijder de app niet terwijl posities/pending orders bestaan.
- Geen API-transacties aangeroepen tijdens ontwikkeling. De APK moet nog met Android SDK 35 gebouwd, met dezelfde eerdere pilotsleutel getekend en op Android inclusief testaccount en foutscenario's geverifieerd worden.

## v0.6 verificatie
111 JVM-controles geslaagd: 51 basis, 19 learning, 24 automatische hefboom, 17 live (o.a. HMAC-vector, risicocap, IOC-precisie, partial fills, timeout, restart-reconciliatie, externe holdings en noodstop). Java syntax en manifest-XML geparseerd. **Geen Android-compile, geen opslag/API-integratietest en geen praktijkorders.** De 15 bestaande opslagcontroles zijn niet uitgevoerd. Niet bewezen winstgevend.

```bash
mkdir -p out
javac -d out app/src/main/java/nl/bitvavotradingpro/paper/{Engine,TradingSettings,TradeLearner,AutoLeverage,ScanSession,LiveCore,LiveSignature,EntryGate,LiveFailure}.java tests/{EngineTest,LearningTest,AutoLeverageTest,LiveCoreTest}.java
for test in EngineTest LearningTest AutoLeverageTest LiveCoreTest; do
  java -cp out nl.bitvavotradingpro.paper.$test
done
```

Officiële API-documentatie geraadpleegd:
- https://docs.bitvavo.com/docs/rest-api/introduction/
- https://docs.bitvavo.com/docs/rest-api/create-order/
- https://docs.bitvavo.com/docs/rest-api/get-order/
- https://docs.bitvavo.com/docs/rest-api/get-markets/
- https://docs.bitvavo.com/docs/faqs/
- https://support.bitvavo.com/hc/nl/articles/47112628358289-Hoe-open-beheer-en-sluit-ik-een-positie-met-marge
- https://support.bitvavo.com/hc/en-us/articles/4405059841809-What-are-API-keys-and-how-do-I-create-them

---

## Historie: paperpilot v0.5 en eerder

## Belangrijk
Dit is uitsluitend een paper-tradingapp voor Android. Geen API-sleutel, toegang tot je echte Bitvavo-saldo, live order, storting of opname. Deze broncode-update is niet omgezet naar een APK: de Android SDK/build-tools zijn in de huidige werkruimte niet beschikbaar. De handelsmotor en leerlaag zijn wel gecompileerd en met JVM-tests gecontroleerd. Winstgevendheid is niet bewezen.

### Nieuw in 0.5 — Auto Leverage
- De paperbot kiest vóór iedere nieuwe positie zelfstandig 1× (spot), 2× of 3×. De bestaande hefboom van een open positie blijft ongewijzigd.
- Kies een instelbare automatische bovengrens 1×, 2× of 3×. De standaard bij een nieuwe simulatie is Auto max. 2×; bij een update blijft de voorgaande hefboom als maximum gelden, begrensd tot 3× in automatische modus. Bestaande posities bewaren hun individuele hefboom.
- Handmatige vaste 1×, 2×, 3×, 5× en 10× blijven beschikbaar in de simulator. Auto blijft bewust beperkt tot 3×; 5× en 10× worden niet automatisch gekozen.
- Meer hefboom is niet gelijk aan meer vertrouwen. De paperpilot gebruikt koersrichtingconsistentie, spread, momentum, stopafstand (proxy voor recente volatiliteit) en dagverlies. Een zwak of onrustig longsignaal valt terug op 1×; eenzelfde shortsignaal wordt overgeslagen, omdat 1× short in deze spot-simulator niet bestaat.
- Bij stabiele signalen is 2× een conservatief begrensde paper-proef. 3× vereist daarnaast minimaal 20 vergelijkbare afgesloten 2× trades (zelfde richting, momentumgroep en settings), een positieve afgezwakte gemiddelde netto-opbrengst en minimaal 55% winnende trades. Negatieve resultaten per markt of signaalgroep verhinderen escalatie. Zonder adaptieve prioritering is 3× niet automatisch toegestaan.
- Bij dagverlies vanaf de helft van de ingestelde dagverliesgrens kiest Auto geen nieuwe hefboompositie. Geen martingale of automatische verliescompensatie. Het bestaande geplande risico, orderboekdiepte, dagstop en allocatieplafond blijven gelden; stops kunnen worden overschreden.
- Iedere nieuwe positie en het transactielog bevatten de gekozen hefboom en reden. Behoud van de voorgaande paperstaat is ontworpen, niet getest op Android.
- Dit zijn heuristieken voor paperonderzoek, geen bewezen optimale hefboomkeuzes of gegarandeerde winst. Geen live ordertransport. Volgens het Bitvavo Helpcentrum (22 december 2026) is margehandel nog niet publiek beschikbaar via de API; zie de bron onderaan.

### Nieuw in 0.4
- Zelflerende strategie op het toestel: per volledig gesloten positie wordt de oorspronkelijke eigen inzet en het totale gerealiseerde nettoresultaat opgeslagen, samen met handelsrichting, hefboom, initiële momentumsterkte, settings en uitstapreden.
- Eén record per volledig gesloten positie, ook bij meerdere deelverkopen. Geen verwarring van theoretische open PnL of gedeeltelijke exits met voltooide trades. Nettoresultaat gebruikt de bestaande gesimuleerde kosten en rente.
- De laatste 600 uitkomsten blijven lokaal bewaard bij pauze, reboot, wijziging van instellingen en normale reset van de paperportefeuille. Wissen kan apart tijdens pauze. Reboot herstart de bot niet automatisch.
- De v0.3-portfolio en bestaande transactielog blijven bij een correct ondertekende update behouden; oude trades en reeds open posities hebben geen volledige entry-context, krijgen geen fictieve leerdata en blijven volgens de bestaande handelsregels afgewikkeld worden.
- De bot past uitsluitend de rangschikking van bestaande geldige signalen aan. Markt/richting/hefboom/settings en momentumgroep/richting/hefboom/settings worden apart vergeleken. Elke groep heeft minimaal 20 afgesloten uitkomsten nodig. Resultaten worden per oorspronkelijke inzet genormaliseerd, begrensd tot ±15% voor het model en afgezwakt met een neutrale prior van 20 trades. De uiteindelijke scorefactor blijft tussen 0,80 en 1,20. De opgeslagen werkelijke paperuitkomst zelf wordt niet afgeknipt.
- **Zelflerende strategie** toont aantal resultaten, winpercentage, nettoresultaat voor opgeslagen uitkomsten en de rangscore voor de laatst gekozen nieuwe positie. Tijdens pauze is adaptieve prioritering aan/uit te zetten; observaties blijven in beide modi opgeslagen.
- Geen wijziging van instellingen, stop-loss, targets, hefboom of positiegrootte door het model. Correctere label voor een trailing stop zodra die richting winst is verplaatst.
- Dit is een voorzichtig online leermodel, geen getraind neuraal netwerk; met weinig data of weinig concurrerende signalen ziet de gebruiker mogelijk geen verschil. Resultaten zijn afhankelijk van de simulatie, marktregime en selectie; niet bewezen winstgevend. Geen live integratie, geen API-sleutel.

### Nieuw in 0.3
- **Settings** rechtsboven. Kies Paper Trading of Live Trading (concept). Beide profielen worden onafhankelijk lokaal bewaard.
- Paper kent Conservative, Balanced, Aggressive (de bestaande 0.2-strategie), Ultra Aggressive en Custom. Handmatige aanpassing van positielimiet, risicopercentage, dagverliesgrens, totale inzet, inzet per positie, momentum, minimumvolume, spread en cooldown wordt door de paper-engine gebruikt. De zes koerspunten en polling van circa 30 seconden blijven ongewijzigd.
- Paper-instellingen veranderen alleen wanneer de bot gepauzeerd is en er geen open paperposities zijn. Bestaande paperposities en historie worden bij installatie als update behouden; de nieuwe instellingen krijgen de oude Aggressive-waarden.
- Live Trading (concept) is uitsluitend een lokaal bewaarbare configuratie voor een latere fase. Er is geen toegang tot Bitvavo-tegoeden, ordertransport, live-hefboom of API-sleutel. Live-startkapitaal blijft onbepaald. De live-conceptinstellingen hebben geen effect op paper.
- De profielen zijn gekozen startwaarden, geen backtested strategieën of winstgarantie. Ultra Aggressive verlaagt de momentumdrempel naar 0,4% en cooldown naar twee minuten; risicoplafonds blijven gelijk aan Aggressive. Wijzigingen kunnen meer verliezen en kosten opleveren.

### Nieuw in 0.2
- De Android-service houdt één handelsmotor per gestarte sessie aan. Voorheen werd de motor per koersupdate opnieuw geladen en verloor deze de koershistorie; daardoor kwam de bot niet voorbij de opwarming. Nu blijven de zes of meer koerspunten behouden totdat de bot wordt gepauzeerd of een lang koersgat optreedt.
- Dashboard toont maximaal opgebouwde koerspunten, filtergeschikte markten, markten met voldoende geschiedenis en daadwerkelijke kandidaat-signalen. Een signaal is geen gegarandeerde uitvoering.
- Optioneel 1× spot of 2×, 3×, 5× en 10× geïsoleerde paper-hefboom; vanaf 2× zoekt de bot automatisch long- en shortsignalen.
- Open posities tonen bruto blootstelling, netto waarde, richting, hefboom, stop, koersdoel, gesimuleerde liquidatieprijs en rente. Liquidatie wordt apart gelogd.

## Installatie (zodra een 0.5-APK is gebouwd en met dezelfde pilotsleutel ondertekend)
Er is nu nog geen installeerbare 0.5-APK. Laat de huidige versie staan.
1. Pauzeer de oude bot. Versie 0.5 heeft dezelfde pakketnaam als 0.3, maar de APK moet nog worden gebouwd en met dezelfde pilotsleutel worden ondertekend om als update te installeren; verwijder de oude app niet. Wacht bij open posities bij voorkeur totdat zij zijn gesloten: pauzeren onderbreekt de gesimuleerde stops. Indien Android een onverwachte handtekeningfout geeft, stop dan en verwijder de bestaande app niet.
2. Open de APK op Android. Sta alleen de vertrouwde bestandsapp tijdelijk toe deze app te installeren wanneer Android daarom vraagt, en herstel die toestemming na installatie. Negeer geen beveiligingswaarschuwingen over schadelijke software of onjuiste handtekening.
3. Open Trading Pro 3.0 (na installatie van de toekomstige APK). Standaard € 1.000 fictief saldo en Auto max. 2×. Kies eventueel tijdens pauze zonder posities een hogere paper-hefboom via **Hefboom**; bevestig de risicowaarschuwing.
4. Kies desgewenst via **Settings → Paper Trading** een handelsprofiel. Tik op **Start paper bot**, geef toestemming voor zichtbare meldingen en wacht ongeveer drie minuten (zes verse koerspunten over ten minste 145 seconden). Alleen bij een passend signaal opent een positie. Het dashboard moet van opwarmen naar marktbewaking gaan.
5. Met **Pauzeer paper bot** stopt alle bewaking, inclusief stops. **Reset simulatie** wist de posities en portefeuillehistorie en herstelt Auto max. 2×, € 1.000 en Aggressive. Het leergeheugen en het aparte live-concept blijven bij normale reset bewaard.

Continue foreground-service met melding en stopactie. Android kan de service toch beëindigen, zo nodig handmatig herstarten. Geen automatische start na reboot. Polling en wake lock kunnen batterij en mobiele data gebruiken.

## Defaultconfiguratie (Aggressive)
| Instelling | Waarde |
|---|---:|
| Beginsaldo | € 1.000 fictief |
| Markt | Verhandelbare Bitvavo EUR spotmarkten, ook meme-coins als filters kloppen |
| Posities | maximaal 15 |
| Gepland verlies bij initiële stop | maximaal 1% van paper equity vóór aankoop, inclusief één uur geschatte financiering |
| Dagverliesstop | 5% van dagbaseline, Amsterdamse kalenderdag |
| Max. eigen kapitaal bij nieuwe posities | 80% incl. openingskosten |
| Max. eigen kapitaal per nieuwe positie | 10% incl. openingskosten |
| Hefboom | Auto max. 2× (standaard); Auto max. 1× of 3×; vaste 1×, 2×, 3×, 5×, 10× |
| Leenkosten | aangenomen 0,01% per uur over geleend bedrag, niet actuele venuekosten |
| Onderhoudsmarge | aangenomen 3% |
| Liquidatiekosten | 2% van bruto positiewaarde in simulatie |
| Simulatiecommissie | 0,25% per uitvoering (aanname) |
| Simulatieslippage | 0,10% per uitvoering (aanname) |
| Marktverversing | circa 30 s plus verzoekduur |

Strategie-prototype: minimaal zes verse koerspunten, bij long positief 24-uursmomentum, recente stijging van minimaal 0,6% en nabij recente high; bij short negatief momentum en nabij recente low. 24-uursvolume minimaal €100.000 en spread maximaal 0,5%. Dynamische initiële stop-afstand 2–5%, koersdoel op 2× stopafstand en trailing stop vanaf +2,5% gunstige koersbeweging, met afstand 1,5%. Ordergrootte volgt cash, stoprisico, positie- en portefeuillebovengrens, exchange quote-orderminimum en -maximum en weergegeven orderboekdiepte. Cooldown vijf minuten na sluiting. De app voert geen transacties uit bij verouderde gegevens; bij ontbrekende koersen van open posities worden nieuwe entries geblokkeerd. Na 429 is de wachttijd 15 minuten.

De 80%/10%-limieten hebben bij marge betrekking op eigen kapitaal, niet op de bruto blootstelling. De bot modelleert geïsoleerde marge: de positie kan de gestorte marge verliezen, geen expliciete extra lening of echt geld. Bij liquidatie wordt gesloten op de ontvangen adverse quote met aangenomen slippage, inclusief extra liquidatiefee; die uitvoering kan in de werkelijkheid anders zijn. De liquidatiedrempel/prijs is een eigen approximerend model, geen Bitvavo-calculatie. Rente is een gekozen modeltarief, geen actuele Bitvavo-rente; voor shorts wordt de geleende cryptowaarde bij entry als basis gebruikt. De cryptoprijzen komen uit de openbare spotfeed en alle geschikte markten zijn voor de paper-leverageproef toegestaan, ook als echte Bitvavo-margehandel niet voor die asset beschikbaar is.

Koerssprongen, concentratiedrift, ontbrekende koersen, beperkte bied-/laatdiepte, polling, rentekosten en systeemstops kunnen grotere verliezen veroorzaken dan de initiële risicolimiet. Een dagreset gebruikt de eerste volledig geprijsde momentopname van die Amsterdamse kalenderdag. Bij dagstop worden exits geprobeerd en zijn nieuwe posities geblokkeerd tot de volgende dag. Stop-/doelprijzen zijn lokaal gesimuleerd. De simulator kent geen echte wachtrij, orderbevestiging, beursfrictie of afronding op tick/quantity precision; minimum base-amountregels worden nog niet afgedwongen. Geen echte handelsgeschiktheid afleiden uit deze pilot.

De simulator gebruikt alleen HTTPS GET /v2/markets en GET /v2/ticker/24h.
- https://docs.bitvavo.com/docs/rest-api/get-markets/
- https://docs.bitvavo.com/docs/rest-api/get-ticker-data-24-h/
- https://docs.bitvavo.com/docs/rate-limits/
- https://support.bitvavo.com/hc/nl/articles/47112628358289-Hoe-open-beheer-en-sluit-ik-een-positie-met-marge
- https://support.bitvavo.com/hc/nl/articles/47113521166097-Welke-kosten-betaal-ik-voor-handelen-met-marge
- https://support.bitvavo.com/hc/nl/articles/47113060237329-Wat-zijn-marge-en-liquidatie

Volgens Bitvavo's helpcentrum (22 december 2026) is margehandel nog niet beschikbaar via de API. Paper-leverage simuleert daarom geen echte Bitvavo-margeorders.

## Bron en bouwen
Open deze folder met Android Studio (SDK 35, JDK 17, Android Gradle Plugin 8.7.3, Gradle 8.9). Geen Gradle-wrapper meegeleverd; gebruik Android Studio of een lokaal geïnstalleerde Gradle. De SDK en build-tools ontbreken in de huidige werkruimte. De broncode v0.5 bevat geen APK en is niet op een toestel getest.

Bij het maken van de v0.5-APK moet dezelfde private pilotsleutel als 0.3 worden gebruikt; anders kan de oude app niet zonder gegevensverlies worden bijgewerkt. Een vaste door de eigenaar beheerde sleutel is noodzakelijk voor een definitieve release en updates; de APK verstrekt geen signingmateriaal.

## Controles
Alle 51 bestaande, 19 leercontroles en 24 Auto Leverage JVM-controles zijn geslaagd (94 totaal). Nieuwe scenario's: voorzichtig rangschikken, trading met en zonder model, begrensde invloed, afzonderlijke hefboom/richting/settings, gedeeltelijke exits, één complete trade, neutrale geheugenovergang, uitschakelen van prioriteit zonder verlies van leerdata, geheugenbegrenzing en trailing-stoplabel. De uitgebreidere 15 opslagcontroles zijn meegeleverd maar NIET uitgevoerd: de org.json JAR ontbreekt. Android UI/SDK-compilatie, migratie op een echt toestel, ondertekening en winstbacktest zijn nog niet geverifieerd.

Pure JVM-test (JDK):
```bash
mkdir -p out
javac -d out app/src/main/java/nl/bitvavotradingpro/paper/{Engine,TradingSettings,TradeLearner,AutoLeverage,ScanSession}.java tests/{EngineTest,LearningTest,AutoLeverageTest}.java
java -cp out nl.bitvavotradingpro.paper.EngineTest
java -cp out nl.bitvavotradingpro.paper.LearningTest
java -cp out nl.bitvavotradingpro.paper.AutoLeverageTest
```

Opslagtest gebruikt org.json:json:20240303, productie Store.java, tests/stubs/android/content/*.java en tests/StoreTest.java. Testuitvoer: TEST_RESULTS.txt.

## Volgende fase
Read-only koppeling met saldo: aparte Bitvavo API-sleutel met minimale rechten, Android Keystore-versleuteling, IP-whitelist, foutafhandeling. Live handelen is een aparte bouwfase na testen en expliciete toestemming. Nooit opnamerechten; nooit sleutels delen in chat.

## 0.15 Adaptive Trend (test branch)
- Live production entries require contiguous, completed public 5m OHLCV bars: 5m/15m/1h/4h returns, EMA, MACD, RSI, ATR, approximate Fibonacci retracement, bull/bear flag, head-and-shoulders and Wyckoff spring/upthrust heuristics. The heuristics are not validated trading predictions. No order on missing, stale, bearish, or overheated history. At most one new candle request every 30 seconds; existing exit workflow precedes this.
- Live position exits protect existing stops and extend bounded profit targets on continuing strength; no stop is loosened. The existing one-time trim and day loss controls remain.
- Post-trade observations: actual final fill and subsequent fresh bid quotes at 15/30/60 minutes; no gaps filled. Two recent confirmed same-coin losses extend cooldown to at least 30 minutes. Observations remain diagnostic, not self-modifying strategies. Shadow comparison includes sampled BTC reference, not a full market benchmark.
- Live coin cap opt-in up to 40%; default remains 25%, planned risk remains 1% maximum, day loss 5% maximum, total 100% maximum. Existing account, keys, journal and settings identities unchanged. No new settings activated automatically.
- Costs: existing fee/price risk buffers remain; candidate filter compares target to conservative cost estimate, not account-specific fee tier. No live orders were used in tests. Historical strategy profitability and Android-device behavior remain unverified.

## v0.17 netto-winst kandidaat (niet live vrijgegeven)

Zie [audit en offline vergelijking](PROFIT-AUDIT-v0.17.md).
De nieuwste bron is v0.16 uit het buildpakket; dit is een experimentele branch, niet een live-update.
Draai `bash tooling/test-profit-offline.sh` voor de offline spot-paper- en regressietests. Geen echte orders.
