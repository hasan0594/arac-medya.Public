"use strict";
/* Araç Medya: TV kanalları, Türk Radyoları ve Favoriler listesi (aynı kod, farklı görünüm). */
(function () {
  const p = new URLSearchParams(location.search);
  const kaynak = p.get("k") || document.body.dataset.kaynak; // tv | radyo | fav
  const radyoGorunum = kaynak !== "tv";
  const BASLIK = { tv: "TV kanalları", radyo: "Türk Radyoları", fav: "Favoriler" };
  document.getElementById("baslik").textContent = BASLIK[kaynak];
  if (kaynak === "fav") document.body.dataset.ray = "fav";

  const izgara = document.getElementById("izgara");
  const ciplerEl = document.getElementById("cipler");
  const altEl = document.getElementById("altBaslik");
  const ara = document.getElementById("ara");
  let hepsi = [], grup = "Tümü", sorgu = "", gosterilen = 0, suzulmus = [];
  const PARCA = 120;

  function grupAdi(x) { return (x.grup || "").split(",")[0].trim(); }

  function ciplerKur() {
    const say = {};
    hepsi.forEach((x) => { const g = grupAdi(x); if (g) say[g] = (say[g] || 0) + 1; });
    const gruplar = Object.keys(say).sort((a, b) => say[b] - say[a]).slice(0, 14);
    const liste = ["Tümü"];
    if (kaynak !== "fav") liste.push("Favoriler");
    gruplar.forEach((g) => liste.push(g));
    ciplerEl.innerHTML = "";
    liste.forEach((g) => {
      const b = document.createElement("button");
      b.type = "button";
      b.className = "cip" + (g === grup ? " secili" : "");
      b.textContent = g;
      b.onclick = () => { grup = g; ciplerKur(); suz(); };
      ciplerEl.appendChild(b);
    });
  }

  function suz() {
    const q = sorgu.toLocaleLowerCase("tr");
    suzulmus = hepsi.filter((x) => {
      if (grup === "Favoriler" && !x.fav) return false;
      if (grup !== "Tümü" && grup !== "Favoriler" && grupAdi(x) !== grup) return false;
      return !q || x.ad.toLocaleLowerCase("tr").includes(q);
    });
    izgara.innerHTML = ""; gosterilen = 0;
    if (!suzulmus.length) {
      izgara.innerHTML = '<p class="bos">' + (hepsi.length ? "Bu seçimde bir şey yok." :
        (kaynak === "fav" ? "Henüz favori yok. Bir kanala ya da radyoya basılı tutunca favorilere eklenir." :
          kaynak === "tv" ? "Kanal listesi bulunamadı. Ayarlar › IPTV listem'den liste ekleyebilirsin." : "Radyo listesi hazırlanıyor, biraz sonra tekrar bak.")) + "</p>";
      return;
    }
    dahaGoster();
  }

  function kart(x) {
    const b = document.createElement("button");
    b.type = "button";
    b.className = "oge" + (radyoGorunum ? " satir" : "");
    const logo = radyoGorunum ? logoKutu(x.ad, x.logo, 64, 16, 18) : logoKutu(x.ad, x.logo, 104, 16, 22);
    if (!radyoGorunum) { logo.style.width = "112px"; logo.style.height = "68px"; }
    b.appendChild(logo);
    const yazi = document.createElement("span");
    yazi.className = "yazi";
    const ad = document.createElement("span"); ad.className = "ad"; ad.textContent = temizAd(x.ad); yazi.appendChild(ad);
    if (radyoGorunum) {
      const alt = document.createElement("span"); alt.className = "alt2";
      alt.textContent = [grupAdi(x), x.alt].filter(Boolean).join(" · ") || (x.video ? "TV" : "Radyo");
      yazi.appendChild(alt);
    }
    b.appendChild(yazi);
    const k = document.createElement("span"); k.className = "kalp"; k.innerHTML = svg("kalp", 18, true);
    k.style.display = x.fav ? "block" : "none";
    b.appendChild(k);
    const no = document.createElement("span"); no.className = "no"; no.textContent = suzulmus.indexOf(x) + 1; b.appendChild(no);
    const oy = document.createElement("span"); oy.className = "oyn"; oy.textContent = x.video ? "OYNUYOR" : "ÇALIYOR"; b.appendChild(oy);
    b.dataset.id = x.id;
    // Kısa dokunuş: çal. Basılı tutma: favorilere ekle / çıkar.
    let zaman = null, uzun = false;
    b.addEventListener("pointerdown", () => { uzun = false; zaman = setTimeout(() => { uzun = true; favori(x, k); }, 650); });
    ["pointerup", "pointerleave", "pointercancel"].forEach((e) => b.addEventListener(e, () => clearTimeout(zaman)));
    b.addEventListener("contextmenu", (e) => e.preventDefault());
    b.addEventListener("click", () => { if (!uzun) cal(x); });
    return b;
  }

  function dahaGoster() {
    const eski = document.getElementById("daha"); if (eski) eski.remove();
    const son = Math.min(suzulmus.length, gosterilen + PARCA);
    for (let i = gosterilen; i < son; i++) izgara.appendChild(kart(suzulmus[i]));
    gosterilen = son;
    if (gosterilen < suzulmus.length) {
      const d = document.createElement("button");
      d.id = "daha"; d.type = "button"; d.className = "cip daha";
      d.textContent = "Daha fazla göster (" + (suzulmus.length - gosterilen) + ")";
      d.onclick = dahaGoster;
      izgara.appendChild(d);
    }
  }

  function favori(x, kalpEl) {
    if (!K) return;
    K.favori(x.id);
    x.fav = !x.fav;
    kalpEl.style.display = x.fav ? "block" : "none";
    if (navigator.vibrate) navigator.vibrate(30);
    bildir(x.fav ? "Favorilere eklendi" : "Favorilerden çıkarıldı");
  }

  function cal(x) {
    if (!K) return;
    K.cal(x.id);
    if (!x.video) setTimeout(() => { location.href = "calan.html"; }, 250);
  }

  function bildir(t) {
    const n = document.getElementById("bildirim");
    n.textContent = t; n.classList.add("acik");
    clearTimeout(n._z); n._z = setTimeout(() => n.classList.remove("acik"), 1800);
  }

  // Çalan öğeyi işaretle
  function calanIsaretle() {
    const c = calanBilgi();
    izgara.querySelectorAll(".oge").forEach((e) => e.classList.toggle("caliyor", !!c.var && e.dataset.id === c.id));
  }

  window.__liste = function (l) {
    if (!Array.isArray(l)) l = [];
    hepsi = l;
    try { if (l.length) localStorage.setItem("liste_" + kaynak, JSON.stringify(l)); } catch (e) {}
    altEl.textContent = l.length ? (l.length + (kaynak === "radyo" ? " istasyon" : kaynak === "tv" ? " kanal" : " öğe")) : "";
    ciplerKur(); suz(); calanIsaretle();
  };

  ara.addEventListener("input", () => { sorgu = ara.value.trim(); suz(); });

  // Önce son liste hemen görünür, sonra güncel liste gelir
  const onbellek = json(depoOku("liste_" + kaynak, "[]"), []);
  if (onbellek.length) window.__liste(onbellek);
  else izgara.innerHTML = '<p class="bos">Yükleniyor…</p>';
  if (K && K.liste) K.liste(kaynak, "__liste");
  setInterval(calanIsaretle, 3000);
})();
