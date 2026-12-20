/* Araç Medya: açılış animasyonu (HK logosu). Uygulama her açıldığında bir kez (sayfa geçişlerinde değil). */
(function () {
  try { if (sessionStorage.getItem("acilisGosterildi")) return; sessionStorage.setItem("acilisGosterildi", "1"); } catch (e) { return; }
  if (typeof depoOku === "function" && depoOku("acilis", "acik") === "kapali") return;
  const d = document.createElement("div"); d.id = "acilis";
  d.innerHTML = '<div class="ac-isik"></div><div class="ac-logo"><img src="img/logo.jpg" alt=""><i class="ac-parlak"></i></div><div class="ac-yazi">ARAÇ MEDYA</div>';
  const st = document.createElement("style");
  st.textContent = '#acilis{position:fixed;inset:0;z-index:9999;background:#000;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:4px;transition:opacity .5s ease,transform .6s ease;overflow:hidden}' +
    '#acilis.bitti{opacity:0;transform:scale(1.06);pointer-events:none}' +
    '#acilis .ac-isik{position:absolute;width:80vh;height:50vh;border-radius:50%;background:radial-gradient(ellipse,rgba(255,40,40,.35) 0%,rgba(255,180,40,.12) 40%,transparent 70%);opacity:0;animation:acIsik 1.2s .7s ease forwards,acNabiz 1.4s 1.9s ease-in-out infinite}' +
    '#acilis .ac-logo{position:relative;width:min(78vw,96vh);max-width:620px;aspect-ratio:3/2;overflow:hidden;opacity:0;transform:scale(.7) rotate(-4deg);filter:brightness(.3);animation:acGel .9s .1s cubic-bezier(.2,.9,.3,1.15) forwards,acParla .5s 1s ease forwards}' +
    '#acilis .ac-logo img{width:100%;height:100%;display:block;-webkit-mask-image:radial-gradient(ellipse 72% 72% at 50% 50%,#000 60%,transparent 100%);mask-image:radial-gradient(ellipse 72% 72% at 50% 50%,#000 60%,transparent 100%)}' +
    '#acilis .ac-parlak{position:absolute;top:-10%;bottom:-10%;width:22%;left:-30%;background:linear-gradient(100deg,transparent,rgba(255,255,255,.55),transparent);mix-blend-mode:overlay;transform:skewX(-18deg);animation:acSupur .8s 1.2s ease-in-out forwards}' +
    '#acilis .ac-yazi{color:#EEF2FA;font-weight:800;letter-spacing:.5em;font-size:clamp(13px,3.2vh,20px);padding-left:.5em;opacity:0;transform:translateY(10px);animation:acYazi .6s 1.5s ease forwards}' +
    '@keyframes acGel{to{opacity:1;transform:none}}@keyframes acParla{to{filter:brightness(1)}}' +
    '@keyframes acSupur{90%{opacity:1}to{left:150%;opacity:0}}@keyframes acIsik{to{opacity:1}}@keyframes acNabiz{50%{opacity:.6}}' +
    '@keyframes acYazi{to{opacity:.85;transform:none}}';
  document.head.appendChild(st);
  const ekle = () => { document.body.appendChild(d); setTimeout(() => d.classList.add("bitti"), 2800); setTimeout(() => d.remove(), 3400); };
  d.addEventListener("click", () => { d.classList.add("bitti"); setTimeout(() => d.remove(), 600); });
  if (document.body) ekle(); else document.addEventListener("DOMContentLoaded", ekle);
})();
