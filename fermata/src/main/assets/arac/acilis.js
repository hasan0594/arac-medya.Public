/* Araç Medya: açılış animasyonu (yaklaşık 4,8 sn).
   1) Karanlıkta hız çizgileri ve far ışığı (yolda hızlanma hissi)
   2) H ve K harfleri sırayla derinden gelip ortada birleşir
   3) Çarpışma anı: şok dalgası, kıvılcımlar, ekran sarsıntısı
   4) Halka ışık izi bırakarak döner ve yerine oturur
   5) Logo yanıp söner, üzerinden parlama geçer, ARAÇ MEDYA harf harf yazılır
   Uygulama her açıldığında bir kez. Bitince Java'ya haber verir: kaldığı yerden çalma ancak o zaman başlar. */
(function () {
  const bitti = () => { try { if (window.AracMedya && AracMedya.acilisBitti) AracMedya.acilisBitti(); } catch (e) {} };
  try { if (sessionStorage.getItem("acilisGosterildi")) return bitti(); sessionStorage.setItem("acilisGosterildi", "1"); } catch (e) { return bitti(); }
  const oku = (k, v) => (typeof depoOku === "function") ? depoOku(k, v) : v;
  if (oku("acilis", "acik") === "kapali") return bitti();

  const SURE = 4800, CARPMA = 2050;
  const d = document.createElement("div"); d.id = "acilis";
  const harfler = "ARAÇ MEDYA".split("").map((h, i) => '<span style="animation-delay:' + (3.15 + i * 0.06).toFixed(2) + 's">' + (h === " " ? "&nbsp;" : h) + "</span>").join("");
  d.innerHTML = '<canvas class="ac-tuval"></canvas><div class="ac-isik"></div><div class="ac-sahne"><div class="ac-logo">' +
    '<img class="ac-halka" src="img/logo_halka.webp" alt=""><img class="ac-h" src="img/logo_h.webp" alt=""><img class="ac-k" src="img/logo_k.webp" alt="">' +
    '<img class="ac-tam" src="img/logo.jpg" alt=""><div class="ac-parlakKutu"><i class="ac-parlak"></i></div></div></div><div class="ac-yazi">' + harfler + '</div><i class="ac-flas"></i>';
  const st = document.createElement("style");
  st.textContent = '#acilis{position:fixed;inset:0;z-index:9999;background:#000;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:2px;transition:opacity .55s ease,transform .7s ease;overflow:hidden}' +
    '#acilis.bitti{opacity:0;transform:scale(1.08);pointer-events:none}' +
    '#acilis .ac-tuval{position:absolute;inset:0;width:100%;height:100%}' +
    '#acilis .ac-isik{position:absolute;width:90vh;height:56vh;border-radius:50%;background:radial-gradient(ellipse,rgba(255,40,40,.38) 0%,rgba(255,180,40,.14) 40%,transparent 70%);opacity:0;animation:acIsik .9s 2.05s ease forwards,acNabiz 1.6s 3s ease-in-out infinite}' +
    '#acilis .ac-sahne{perspective:900px;position:relative}' +
    '#acilis .ac-logo{position:relative;width:min(78vw,96vh);max-width:620px;aspect-ratio:3/2;transform-style:preserve-3d;animation:acSars .4s 2.05s ease-out}' +
    '#acilis .ac-logo img{position:absolute;inset:0;width:100%;height:100%;opacity:0}' +
    '#acilis .ac-h{transform:translate3d(-80%,-6%,-1600px) rotateY(55deg) rotateZ(-8deg);filter:blur(8px) brightness(2);animation:acGel .8s 1.15s cubic-bezier(.18,.85,.25,1.08) forwards}' +
    '#acilis .ac-k{transform:translate3d(80%,6%,-1600px) rotateY(-55deg) rotateZ(8deg);filter:blur(8px) brightness(2);animation:acGel .8s 1.5s cubic-bezier(.18,.85,.25,1.08) forwards}' +
    '#acilis .ac-halka{transform:rotate(-140deg) scale(1.6);filter:blur(4px) brightness(2.2);animation:acHalka .8s 2.15s cubic-bezier(.2,.8,.25,1) forwards}' +
    '#acilis .ac-tam{-webkit-mask-image:radial-gradient(ellipse 72% 72% at 50% 50%,#000 60%,transparent 100%);mask-image:radial-gradient(ellipse 72% 72% at 50% 50%,#000 60%,transparent 100%);animation:acTam .01s 2.95s forwards,acYan .55s 2.95s steps(1) forwards,acParla .6s 3.5s ease forwards}' +
    '#acilis .ac-parlakKutu{position:absolute;inset:0;overflow:hidden;pointer-events:none;-webkit-mask-image:url(img/logo_h.webp),url(img/logo_k.webp),url(img/logo_halka.webp);mask-image:url(img/logo_h.webp),url(img/logo_k.webp),url(img/logo_halka.webp);-webkit-mask-size:100% 100%;mask-size:100% 100%}' +
    '#acilis .ac-parlak{position:absolute;top:-10%;bottom:-10%;width:22%;left:-35%;opacity:0;background:linear-gradient(100deg,transparent,rgba(255,255,255,.75),transparent);transform:skewX(-18deg);animation:acSupur .85s 3.35s ease-in-out forwards}' +
    '#acilis .ac-yazi{color:#EEF2FA;font-weight:800;letter-spacing:.55em;font-size:clamp(13px,3.3vh,21px);padding-left:.55em;position:relative;display:flex}' +
    '#acilis .ac-yazi span{opacity:0;transform:translateY(12px);filter:blur(6px);animation:acHarf .45s ease forwards;text-shadow:0 0 12px rgba(255,80,80,.6)}' +
    '#acilis .ac-flas{position:absolute;inset:0;background:radial-gradient(circle at 50% 45%,#fff 0%,rgba(255,230,180,.7) 25%,transparent 60%);opacity:0;pointer-events:none;animation:acFlas .5s 2.05s ease-out}' +
    '@keyframes acGel{to{opacity:1;transform:none;filter:none}}' +
    '@keyframes acHalka{60%{opacity:1;filter:blur(0) brightness(1.6)}to{opacity:1;transform:none;filter:none}}@keyframes acTam{to{opacity:1}}' +
    '@keyframes acYan{0%{filter:brightness(2.3)}18%{filter:brightness(.25)}36%{filter:brightness(2)}54%{filter:brightness(.35)}72%{filter:brightness(2.2)}100%{filter:brightness(1.6)}}' +
    '@keyframes acParla{from{filter:brightness(1.6)}to{filter:brightness(1)}}' +
    '@keyframes acSupur{0%{opacity:1}85%{opacity:1}to{left:150%;opacity:0}}' +
    '@keyframes acSars{20%{transform:translate(-9px,4px)}40%{transform:translate(7px,-5px)}60%{transform:translate(-5px,3px)}80%{transform:translate(3px,-2px)}}' +
    '@keyframes acFlas{0%{opacity:0}15%{opacity:.95}100%{opacity:0}}' +
    '@keyframes acIsik{to{opacity:1}}@keyframes acNabiz{50%{opacity:.6}}' +
    '@keyframes acHarf{to{opacity:.9;transform:none;filter:none}}';
  document.head.appendChild(st);

  /* Tuval: hız çizgileri, far ışığı, şok dalgası ve kıvılcımlar */
  const tv = d.querySelector(".ac-tuval"), c = tv.getContext("2d");
  let W = 0, H = 0;
  const oran = Math.min(2, window.devicePixelRatio || 1);
  const boyut = () => { W = tv.clientWidth || innerWidth; H = tv.clientHeight || innerHeight; tv.width = W * oran; tv.height = H * oran; c.setTransform(oran, 0, 0, oran, 0, 0); };
  const rnd = (a, b) => a + Math.random() * (b - a);
  const cizgiler = Array.from({ length: 90 }, () => ({ a: rnd(0, Math.PI * 2), z: rnd(0.05, 1), h: rnd(0.6, 1.6), renk: Math.random() < 0.18 ? "255,60,60" : (Math.random() < 0.25 ? "255,200,90" : "220,230,255") }));
  const kivilcim = [];
  let basla = 0, kare = 0, patladi = false, kapandi = false;
  window.__acilisZaman = null; // önizleme için: verilirse gerçek saat yerine bu kullanılır
  function patlat() {
    patladi = true;
    for (let i = 0; i < 140; i++) {
      const a = rnd(0, Math.PI * 2), h = rnd(2, 11);
      kivilcim.push({ x: W / 2, y: H * 0.45, vx: Math.cos(a) * h, vy: Math.sin(a) * h * 0.7, o: 1, r: rnd(1, 2.6), renk: Math.random() < 0.5 ? "255,190,80" : (Math.random() < 0.5 ? "255,70,60" : "255,255,255") });
    }
  }
  function ciz(t) {
    if (!basla) basla = t;
    const g = (window.__acilisZaman != null) ? window.__acilisZaman : t - basla;
    c.clearRect(0, 0, W, H);
    const mx = W / 2, my = H * 0.45, R = Math.hypot(W, H) * 0.6;
    if (g < 2600) {
      const hiz = g < 1900 ? 0.004 + (g / 1900) ** 2 * 0.05 : 0.054 * Math.max(0, 1 - (g - 1900) / 700);
      const sondur = g < 1900 ? Math.min(1, g / 300) : Math.max(0, 1 - (g - 1900) / 700);
      c.lineCap = "round";
      for (const s of cizgiler) {
        s.z += hiz * s.h; if (s.z > 1.05) { s.z = rnd(0.02, 0.12); s.a = rnd(0, Math.PI * 2); }
        const r1 = R * s.z * s.z, r2 = R * Math.min(1.1, (s.z + 0.05 + hiz * 3) ** 2);
        c.strokeStyle = "rgba(" + s.renk + "," + (0.15 + s.z * 0.75) * sondur + ")";
        c.lineWidth = 0.6 + s.z * 2.4;
        c.beginPath(); c.moveTo(mx + Math.cos(s.a) * r1, my + Math.sin(s.a) * r1); c.lineTo(mx + Math.cos(s.a) * r2, my + Math.sin(s.a) * r2); c.stroke();
      }
      const fr = (g < 1900 ? g / 1900 : Math.max(0, 1 - (g - 1900) / 500));
      const gr = c.createRadialGradient(mx, my, 0, mx, my, 40 + fr * 220);
      gr.addColorStop(0, "rgba(255,245,220," + 0.85 * fr + ")"); gr.addColorStop(0.3, "rgba(255,120,80," + 0.35 * fr + ")"); gr.addColorStop(1, "rgba(0,0,0,0)");
      c.fillStyle = gr; c.beginPath(); c.arc(mx, my, 40 + fr * 220, 0, Math.PI * 2); c.fill();
    }
    if (g >= CARPMA && !patladi) patlat();
    if (patladi) {
      const p = (g - CARPMA) / 900;
      if (p < 1) {
        for (let k = 0; k < 2; k++) {
          const q = Math.max(0, p - k * 0.18); if (q <= 0) continue;
          c.strokeStyle = "rgba(255," + (k ? 200 : 120) + ",90," + (1 - q) * 0.8 + ")";
          c.lineWidth = 2 + (1 - q) * 6;
          c.beginPath(); c.ellipse(mx, my, q * R * 0.9, q * R * 0.55, 0, 0, Math.PI * 2); c.stroke();
        }
      }
      for (const k of kivilcim) {
        if (k.o <= 0) continue;
        k.x += k.vx; k.y += k.vy; k.vy += 0.12; k.vx *= 0.985; k.o -= 0.012;
        c.fillStyle = "rgba(" + k.renk + "," + Math.max(0, k.o) + ")";
        c.beginPath(); c.arc(k.x, k.y, k.r, 0, Math.PI * 2); c.fill();
      }
    }
    if (g < SURE && !kapandi) kare = requestAnimationFrame(ciz);
  }

  let ses = null;
  if (oku("acilisSes", "acik") !== "kapali") { try { ses = new Audio("ses/acilis.mp3"); ses.volume = 0.85; } catch (e) { ses = null; } }
  const kapat = (hizli) => {
    if (kapandi) return; kapandi = true;
    cancelAnimationFrame(kare);
    d.classList.add("bitti");
    setTimeout(() => { d.remove(); try { window.dispatchEvent(new Event("acilisBitti")); } catch (e) {} }, 650);
    if (ses && hizli) { try { ses.pause(); } catch (e) {} }
    setTimeout(bitti, hizli ? 300 : 600);
  };
  const ekle = () => {
    document.body.appendChild(d);
    boyut(); addEventListener("resize", boyut);
    kare = requestAnimationFrame(ciz);
    if (ses) { const p = ses.play(); if (p && p.catch) p.catch(() => {}); }
    setTimeout(() => kapat(false), SURE);
  };
  d.addEventListener("click", () => kapat(true));
  if (document.body) ekle(); else document.addEventListener("DOMContentLoaded", ekle);
})();
