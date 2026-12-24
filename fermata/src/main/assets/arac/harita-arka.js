"use strict";
/* Araç Medya: hız kadranının arkasında, konumu izleyen hareketli harita.
   Harita verisi OpenFreeMap (OpenStreetMap). Ayarlar › "Kadranda harita" ile kapatılabilir.
   Kullanım: arkaHarita(kapsayiciEleman) → { goster(bool) } */
(function () {
  let libSoz = null;
  function libYukle() {
    if (window.maplibregl) return Promise.resolve();
    if (libSoz) return libSoz;
    libSoz = new Promise((tamam, hata) => {
      const l = document.createElement("link"); l.rel = "stylesheet"; l.href = "lib/maplibre-gl.css"; document.head.appendChild(l);
      const s = document.createElement("script"); s.src = "lib/maplibre-gl.js"; s.onload = tamam; s.onerror = hata; document.head.appendChild(s);
    });
    return libSoz;
  }
  const acikMi = () => { try { return localStorage.getItem("kadranHarita") !== "kapali"; } catch (e) { return true; } };

  window.arkaHarita = function (kap) {
    const st = document.createElement("style");
    st.textContent = ".arkaHarita{position:absolute;inset:0;z-index:0;overflow:hidden;opacity:0;transition:opacity .6s;pointer-events:none}" +
      ".arkaHarita.hazir{opacity:1}.arkaHarita .hk{position:absolute;inset:0}" +
      ".arkaHarita::after{content:\"\";position:absolute;inset:0;pointer-events:none;" +
      "background:radial-gradient(70% 80% at 50% 55%,rgba(5,5,8,.05),rgba(5,5,8,.5) 100%)}" +
      ".arkaHarita .maplibregl-ctrl-attrib{font-size:9px;opacity:.55}" +
      ".arkaHarita .ben{width:20px;height:20px;border-radius:50%;background:#3D8BFF;border:3px solid #fff;box-shadow:0 0 0 7px rgba(61,139,255,.3)}";
    document.head.appendChild(st);
    const d = document.createElement("div"); d.className = "arkaHarita"; d.setAttribute("aria-hidden", "true");
    const h = document.createElement("div"); h.className = "hk"; d.appendChild(h);
    kap.insertBefore(d, kap.firstChild);

    let harita = null, isaret = null, izle = null, gorunur = false, son = null, kuruluyor = false;
    function kur() {
      if (harita || kuruluyor) return;
      kuruluyor = true;
      libYukle().then(() => {
        harita = new maplibregl.Map({ container: h, style: "https://tiles.openfreemap.org/styles/liberty",
          center: son ? [son.lon, son.lat] : [31.6061, 40.7350], zoom: 16, pitch: 50, interactive: false,
          attributionControl: { compact: true }, fadeDuration: 0 });
        const e = document.createElement("div"); e.className = "ben";
        isaret = new maplibregl.Marker({ element: e });
        if (son) isaret.setLngLat([son.lon, son.lat]).addTo(harita);
        harita.on("load", () => { d.classList.add("hazir"); kap.classList.add("haritali"); });
        try { new ResizeObserver(() => harita.resize()).observe(d); } catch (x) {}
      }).catch(() => { kuruluyor = false; });
    }
    function konum(p) {
      const c = p.coords;
      const y = { lat: c.latitude, lon: c.longitude };
      const hiz = (c.speed != null && c.speed >= 0) ? c.speed : 0;
      const yon = (c.heading != null && !isNaN(c.heading) && hiz > 2) ? c.heading : null;
      son = y;
      if (!harita) return;
      isaret.setLngLat([y.lon, y.lat]).addTo(harita);
      const o = { center: [y.lon, y.lat], duration: 900, zoom: hiz > 22 ? 14.5 : hiz > 12 ? 15.5 : 16.5 };
      if (yon !== null) o.bearing = yon;
      harita.easeTo(o);
    }
    function izleBasla() {
      if (izle !== null || !navigator.geolocation) return;
      izle = navigator.geolocation.watchPosition(konum, () => {}, { enableHighAccuracy: true, maximumAge: 1000, timeout: 20000 });
    }
    function izleDur() { if (izle !== null) { navigator.geolocation.clearWatch(izle); izle = null; } }
    return {
      goster(v) {
        v = !!v && acikMi();
        if (v === gorunur) return;
        gorunur = v;
        d.style.display = v ? "" : "none";
        kap.classList.toggle("haritali", v && d.classList.contains("hazir"));
        if (v) { kur(); izleBasla(); if (harita) setTimeout(() => harita.resize(), 50); }
        else izleDur();
      }
    };
  };
})();
