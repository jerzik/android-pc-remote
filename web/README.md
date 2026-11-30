# Web stránka projektu PC Ovladač

Prezentační stránka pro web **Jerzikova dílna**, sekce Vývoj: <https://jerzik.cz/vyvoj/pc-ovladac/>

| Soubor | Cíl na serveru |
|---|---|
| `pc-ovladac/index.html` | `/vyvoj/pc-ovladac/index.html` |
| `pc-ovladac/assets/project.css` | `/vyvoj/pc-ovladac/assets/project.css` |
| `pc-ovladac/img/klavesnice.jpg` | `/vyvoj/pc-ovladac/img/klavesnice.jpg` |

Stránka používá společný styl webu `/hry/portal.css` a ikonu `/hry/incredible_machine/icon.svg`, které na serveru už jsou.

## Nasazení

Repozitář nemá automatické nasazení. Složku `pc-ovladac/` nahraj do `vyvoj/` ve webrootu jerzik.cz, například:

```bash
rsync -av web/pc-ovladac/ server:/cesta/k/webroot/vyvoj/pc-ovladac/
```

## Karta v přehledu /vyvoj/

Do `vyvoj/index.html` na webu vlož za kartu Chicken home (dovnitř `<div class="cards">`):

```html
<a class="card" href="/vyvoj/pc-ovladac/"><div class="content"><div class="icon">⌨</div><h2>PC Ovladač</h2><p>Telefon s Androidem jako myš a klávesnice pro Windows přes domácí Wi-Fi. Aplikace ke stažení.</p><span class="action">Otevřít projekt →</span></div></a>
```
