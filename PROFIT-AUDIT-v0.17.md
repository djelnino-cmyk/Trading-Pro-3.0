# v0.17 — netto winstgevendheid kandidaat (29 december 2026)

**Experiment, niet gereed voor live gebruik.** Gebaseerd op de broncode in het v0.16-buildpakket; de nieuwste GitHub-branch was v0.15. De bestaande app, live database, API-sleutels en account zijn niet aangeraakt.

## Aanleiding en audit

De aanleiding is een momentopname met gerealiseerd en ongerealiseerd verlies en restposities onder het verkoopminimum. Geen volledige fill-/quotehistorie beschikbaar; de exacte oorzaken of bijdrage per coin zijn daarom niet vastgesteld. Privé-accountgegevens en screenshots zijn niet opgenomen in deze openbare repository.

| Onderdeel | v0.16 | v0.17 kandidaat |
|---|---|---|
| Stop-loss | 2–5% op korte quote-range; snelle beweging kan deze domineren | Max van oude afstand en 2,5 × 5m ATR(14), weigert boven 5%; herberekent omvang met bestaande risk cap |
| Markt | Candletrend individuele coin; BTC uursterkte optioneel en verschillende meetvensters | Vereist actuele BTC-quote plus gesloten BTC 15m/1u/4u positief; vergelijk beide 1u candle-trends, ontbrekend benchmark blokkeert |
| Kosten | Grof minimum target > tweemaal geschatte kosten; werkelijke fillfees al in boekhouding | Netto doel / netto stoprisico ≥1,5, met 0,25% aan beide kanten, waargenomen spread en 0,1% slippage per kant; actual fills blijven leidend |
| Restposities | Partiële winstname mogelijk en stopverkoop kan onder minimum achterblijven | Koop weigeren als verkoop bij geplande stop onder marktminimum valt; geen discretionaire trims in productie-kandidaat; verplichte exits nooit om dust-redenen tegenhouden indien verkoopbaar |
| Instap | 6 quotes/145s, kort momentum en vlak bij lokale top | Minstens 8 quotes/210s en ≥60% stijgende tussenstappen, bestaande anti-FOMO en candlefilters behouden |
| Winstdoel | Minimaal 5%, 2,5× stop; uitbreiding tot 20% bij kracht | Doel niet verlaagd; alleen nieuwe posities krijgen eerder beschermende trailing op basis van afstand; stop kan nooit terug |
| Leren | Vooral rangschikking; cooldown na verliezen | Tijdelijke coinpauze na twee verliezen (1u) en regimepauze (6u) bij ≥20 recente gesloten resultaten, negatieve netto P&L en profit factor <1; aparte strategie-identiteit |

0,25% is de openbare standaard EUR-taker fee (https://bitvavo.com/en/fees, geraadpleegd 29-12-2026). Werkelijke fee hangt af van fee-tier/order; slippage is een aanname, geen bovengrens. De conservatieve 1%-fee-reserve in de bestaande sizing blijft ongewijzigd.

## Veiligheid

Geen aanpassing in TradingSettings of Store/LiveStore schema, applicationId, budget, maxOrder, dagverlieslimiet, totale/per-coin-allocatielimiet, noodstop, orderafwikkeling of sleutelopslag. Geen echte orders geplaatst; geen live installatie. Bestaande stops niet versoepeld. De kandidaat schakelt optionele winsttrim uit; verplichte exits en gedeeltelijke IOC-fills blijven mogelijk. Gaps, geringe diepte, fees in base, tick- en hoeveelheidprecisie kunnen nog steeds restposities of verliezen boven gepland risico veroorzaken; dust wordt niet automatisch weggeboekt of aangevuld.

## Resultaten offline

`bash tooling/test-profit-offline.sh`: 239 checks in 11 suites (16 nieuwe winst/spot-papertests). Uitgevoerd met JVM, Java 8 source/target. Android SDK en org.json testdependency waren niet beschikbaar; Android build, JSON-marktregels en opslagtests niet opnieuw uitgevoerd. De opslagcode is niet gewijzigd.

Vier onafhankelijke **synthetische** 30s-paden, steeds €800 en dezelfde instellingen/max order €150. LiveCore zelf gebruikt uitsluitend mock broker, mock journaal en vooraf gedefinieerde trend-signalen; fills tegen IOC-limiet, 0,25% EUR fee per fill, vaste diepte. Geen markt-API, account, sleutel of ordertransport gebruikt.

| Scenario | v0.16 netto gerealiseerd | v0.17 netto gerealiseerd |
|---|---:|---:|
| Dalende BTC + omslag altcoin | -€10,42 | €0,00 |
| BTC ontbreekt | -€10,42 | €0,00 |
| Opwaartse trend, daarna plotselinge omslag | -€10,42 | -€11,44 |
| Opwaartse trend, rally en terugval | +€13,47 | +€8,81 |

De kandidaat vermijdt twee onnodige entries, maar realiseert minder winst in de rally en verliest iets meer bij de plotselinge omslag. Deze gevallen zijn functionele stresscases, **geen bewijs van hoger verwacht rendement**. Er is geen historisch marktdata-backtest of real-time forward-paper run uitgevoerd. De bestaande Android-paper-engine is een ander (ook leverage/short)-model; deze test simuleert juist de LIVE spotkern.

Reproduceer dezelfde simulatie tegen v0.16 door het bronpakket uit te pakken en `tests/ProfitReplay.java` met die kern en de bestaande tests EngineTest, AdaptiveTest en LiveStrategyTest te compileren. De kandidaat draait automatisch als onderdeel van bovenstaande testscript.

## Voor vrijgave

1. Exporteer geanonimiseerde gesloten trades (tijd, coin, instap/uitstap, hoeveelheid, fee, reden, netto P&L) en bij voorkeur bid/ask- en candlehistorie; geen API-keys.
2. Walk-forward replay met dezelfde €800, identieke risicolimieten en kosten voor v0.16 en kandidaat; verschillende marktregimes, realistische gedeeltelijke fills, slippage- en fee-stress.
3. Vergelijk netto P&L, maximum drawdown, profit factor, expectancy, gemiddelde winst/verlies, winpercentage, fee/turnover, dust en resultaten per coin/regime. Houd train/test-periodes strikt gescheiden.
4. Draai real-time paper met dezelfde spotlogica, zonder ordertransport. Ga alleen verder bij voldoende transacties in verschillende regimes en netto verbetering zonder slechtere drawdown/risico.
5. Bouw en verifieer APK met originele signing key, behoud applicationId en journal; installatie pas na afzonderlijke beslissing. Geen kapitaalverhoging.
