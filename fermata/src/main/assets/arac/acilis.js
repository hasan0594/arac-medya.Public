/* Araç Medya: açılış animasyonu (HK logosu). H ve K harfleri sırayla derinden gelip ortada birleşir,
   halka döner, logo yanıp söner. Uygulama her açıldığında bir kez (sayfa geçişlerinde değil).
   Bitince Java'ya haber verir: kaldığı yerden çalma ancak o zaman başlar. */
(function () {
  const bitti = () => { try { if (window.AracMedya && AracMedya.acilisBitti) AracMedya.acilisBitti(); } catch (e) {} };
  try { if (sessionStorage.getItem("acilisGosterildi")) return bitti(); sessionStorage.setItem("acilisGosterildi", "1"); } catch (e) { return bitti(); }
  const oku = (k, v) => (typeof depoOku === "function") ? depoOku(k, v) : v;
  if (oku("acilis", "acik") === "kapali") return bitti();
  const d = document.createElement("div"); d.id = "acilis";
  d.innerHTML = '<div class="ac-isik"></div><div class="ac-sahne"><div class="ac-logo">' +
    '<img class="ac-halka" src="img/logo_halka.webp" alt=""><img class="ac-h" src="img/logo_h.webp" alt=""><img class="ac-k" src="img/logo_k.webp" alt="">' +
    '<img class="ac-tam" src="img/logo.jpg" alt=""><i class="ac-patla"></i></div></div><div class="ac-yazi">ARAÇ MEDYA</div>';
  const st = document.createElement("style");
  st.textContent = '#acilis{position:fixed;inset:0;z-index:9999;background:#000;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:2px;transition:opacity .5s ease,transform .6s ease;overflow:hidden}' +
    '#acilis.bitti{opacity:0;transform:scale(1.06);pointer-events:none}' +
    '#acilis .ac-isik{position:absolute;width:80vh;height:50vh;border-radius:50%;background:radial-gradient(ellipse,rgba(255,40,40,.35) 0%,rgba(255,180,40,.12) 40%,transparent 70%);opacity:0;animation:acIsik .8s 1.25s ease forwards}' +
    '#acilis .ac-sahne{perspective:900px}' +
    '#acilis .ac-logo{position:relative;width:min(78vw,96vh);max-width:620px;aspect-ratio:3/2;transform-style:preserve-3d;animation:acSars .35s 1.22s ease-out}' +
    '#acilis .ac-logo img{position:absolute;inset:0;width:100%;height:100%;opacity:0}' +
    '#acilis .ac-h{transform:translate3d(-70%,0,-1400px) rotateY(40deg);filter:blur(6px);animation:acGelH .75s .12s cubic-bezier(.2,.8,.25,1.05) forwards}' +
    '#acilis .ac-k{transform:translate3d(70%,0,-1400px) rotateY(-40deg);filter:blur(6px);animation:acGelK .75s .52s cubic-bezier(.2,.8,.25,1.05) forwards}' +
    '#acilis .ac-halka{transform:rotate(-35deg) scale(1.35);animation:acHalka .65s 1.3s cubic-bezier(.2,.8,.3,1) forwards}' +
    '#acilis .ac-tam{-webkit-mask-image:radial-gradient(ellipse 72% 72% at 50% 50%,#000 60%,transparent 100%);mask-image:radial-gradient(ellipse 72% 72% at 50% 50%,#000 60%,transparent 100%);animation:acTam .01s 1.95s forwards,acYan .6s 1.95s steps(1) forwards,acParla .5s 2.55s ease forwards}' +
    '#acilis .ac-patla{position:absolute;left:50%;top:50%;width:10%;aspect-ratio:1;border-radius:50%;transform:translate(-50%,-50%) scale(0);background:radial-gradient(circle,#fff 0%,rgba(255,220,150,.6) 30%,transparent 70%);opacity:0;animation:acPatla .55s 1.22s ease-out forwards}' +
    '#acilis .ac-yazi{color:#EEF2FA;font-weight:800;letter-spacing:.5em;font-size:clamp(13px,3.2vh,20px);padding-left:.5em;opacity:0;transform:translateY(10px);animation:acYazi .6s 2.45s ease forwards}' +
    '@keyframes acGelH{to{opacity:1;transform:none;filter:none}}@keyframes acGelK{to{opacity:1;transform:none;filter:none}}' +
    '@keyframes acHalka{to{opacity:1;transform:none}}@keyframes acTam{to{opacity:1}}' +
    '@keyframes acYan{0%{filter:brightness(2.2)}16%{filter:brightness(.25)}33%{filter:brightness(1.9)}50%{filter:brightness(.3)}66%{filter:brightness(2.1)}83%{filter:brightness(.6)}100%{filter:brightness(1.6)}}' +
    '@keyframes acParla{from{filter:brightness(1.6)}to{filter:brightness(1)}}' +
    '@keyframes acPatla{0%{opacity:1;transform:translate(-50%,-50%) scale(0)}100%{opacity:0;transform:translate(-50%,-50%) scale(14)}}' +
    '@keyframes acSars{25%{transform:translate(-6px,3px)}50%{transform:translate(5px,-3px)}75%{transform:translate(-3px,2px)}}' +
    '@keyframes acIsik{to{opacity:1}}@keyframes acYazi{to{opacity:.85;transform:none}}';
  document.head.appendChild(st);
  // Açılış sesi (Ayarlar'dan kapatılabilir)
  let ses = null;
  if (oku("acilisSes", "acik") !== "kapali") { try { ses = new Audio("ses/acilis.mp3"); ses.volume = 0.8; } catch (e) { ses = null; } }
  let kapandi = false;
  const kapat = (hizli) => {
    if (kapandi) return; kapandi = true;
    d.classList.add("bitti"); setTimeout(() => { d.remove(); try { window.dispatchEvent(new Event("acilisBitti")); } catch (e) {} }, 600);
    if (ses && hizli) { try { ses.pause(); } catch (e) {} }
    setTimeout(bitti, hizli ? 300 : 500);
  };
  const ekle = () => {
    document.body.appendChild(d);
    if (ses) { const p = ses.play(); if (p && p.catch) p.catch(() => {}); }
    setTimeout(() => kapat(false), 3500);
  };
  d.addEventListener("click", () => kapat(true));
  if (document.body) ekle(); else document.addEventListener("DOMContentLoaded", ekle);
})();
