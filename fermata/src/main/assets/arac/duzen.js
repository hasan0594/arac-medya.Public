/* Gösterge ekranı düzeni: 1 = gosterge.html (yeni), 2 = gosterge2.html (ilk gösterge), 3 = gosterge3.html (ibreli + ivme), 4 = gosterge4.html (kırmızı yarış).
 * Seçim localStorage "gostergeDuzen"de. Her gösterge sayfası <head>'de bunu yükler; seçili düzen başka sayfaysa oraya geçer. */
(function () {
  const SAYFALAR = ["gosterge.html", "gosterge2.html", "gosterge3.html", "gosterge4.html"];
  const ADLAR = ["Düzen 1", "Düzen 2", "Düzen 3", "Düzen 4"];
  const oku = () => { let n = 1; try { n = +(localStorage.getItem("gostergeDuzen") || 1); } catch (e) {} return (n >= 1 && n <= SAYFALAR.length) ? n : 1; };
  const bu = location.pathname.split("/").pop() || "gosterge.html";
  const hedef = SAYFALAR[oku() - 1];
  if (SAYFALAR.includes(bu) && bu !== hedef) { location.replace(hedef + location.search); return; }
  window.gostergeDuzenSonraki = function () {
    const n = oku() % SAYFALAR.length + 1;
    try { localStorage.setItem("gostergeDuzen", String(n)); } catch (e) {}
    try { sessionStorage.setItem("duzenBildir", ADLAR[n - 1]); } catch (e) {}
    location.replace(SAYFALAR[n - 1]);
  };
  addEventListener("DOMContentLoaded", () => {
    let d = document.getElementById("duzenDug");
    if (!d) {
      // Düğmesi olmayan sayfada (Düzen 2) sağ altta küçük düğme
      d = document.createElement("button"); d.id = "duzenDug"; d.type = "button"; d.setAttribute("aria-label", "Gösterge düzenini değiştir");
      d.style.cssText = "position:fixed;right:12px;bottom:12px;z-index:50;width:46px;height:46px;border-radius:14px;border:1px solid rgba(255,255,255,.18);background:rgba(10,14,24,.8);color:#C9D6EE;display:flex;align-items:center;justify-content:center";
      d.innerHTML = '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"><rect x="3" y="4" width="7" height="16" rx="2"/><rect x="14" y="4" width="7" height="7" rx="2"/><rect x="14" y="13" width="7" height="7" rx="2"/></svg>';
      document.body.appendChild(d);
    }
    d.addEventListener("click", (e) => { e.stopPropagation(); gostergeDuzenSonraki(); });
    let b = null; try { b = sessionStorage.getItem("duzenBildir"); sessionStorage.removeItem("duzenBildir"); } catch (e) {}
    if (b) {
      const t = document.createElement("div"); t.textContent = b;
      t.style.cssText = "position:fixed;left:50%;top:14px;transform:translateX(-50%);z-index:99;background:rgba(8,12,24,.9);color:#fff;border:1px solid rgba(120,170,255,.35);border-radius:14px;padding:7px 16px;font:700 16px system-ui,sans-serif;pointer-events:none;transition:opacity .4s";
      document.body.appendChild(t); setTimeout(() => { t.style.opacity = "0"; }, 1400); setTimeout(() => t.remove(), 1900);
    }
  });
})();
