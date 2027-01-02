/* Araç Medya: asistan konuşma görseli (Küre / Dalga / Çubuklar). Yalnızca en üst sayfada gösterilir. */
(function () {
  if (window.top !== window) return;
  let kutu, cv, x, yazi, alt, W = 0, H = 0, acik = false, raf = 0, durum = "dinliyor", sev = 0, hedef = 0, sonGercek = 0, ad = "Asistan";
  let stil = "kure";
  function stilOku() { try { stil = localStorage.getItem("asistanGorsel") || "kure"; } catch (e) {} }
  function kur() {
    const st = document.createElement("style");
    st.textContent = "#asGorsel{position:fixed;inset:0;z-index:9500;pointer-events:none;opacity:0;transition:opacity .3s}" +
      "#asGorsel.acik{opacity:1;pointer-events:auto}" +
      "#asGorsel .perde{position:absolute;inset:0;background:linear-gradient(to top,rgba(4,6,12,.94) 0,rgba(4,6,12,.6) 45%,rgba(4,6,12,.15) 100%)}" +
      "#asGorsel .ic{position:absolute;left:50%;bottom:5%;width:min(70%,560px);transform:translateX(-50%) translateY(24px);transition:transform .3s;display:grid;justify-items:center;gap:8px}" +
      "#asGorsel.acik .ic{transform:translateX(-50%)}" +
      "#asGorsel canvas{width:100%;height:clamp(100px,26vh,200px);display:block}" +
      "#asGorsel .yazi{font-size:clamp(17px,3.4vh,26px);font-weight:600;color:#EEF2FA;text-align:center;min-height:1.4em;max-width:100%;text-shadow:0 2px 12px rgba(0,0,0,.6);display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}" +
      "#asGorsel .yazi.soluk{color:#9AA3B8}" +
      "#asGorsel .alt{font-size:13px;color:#8B93A8}";
    document.head.appendChild(st);
    kutu = document.createElement("div"); kutu.id = "asGorsel"; kutu.setAttribute("role", "status");
    kutu.innerHTML = '<div class="perde"></div><div class="ic"><canvas></canvas><div class="yazi"></div><div class="alt"></div></div>';
    document.body.appendChild(kutu);
    cv = kutu.querySelector("canvas"); x = cv.getContext("2d");
    yazi = kutu.querySelector(".yazi"); alt = kutu.querySelector(".alt");
    kutu.onclick = () => { try { const K = window.AracMedya; if (K && K.sesDurdur) K.sesDurdur(); } catch (e) {} kapat(); };
    new ResizeObserver(boyut).observe(cv);
  }
  function boyut() {
    const d = Math.min(2, devicePixelRatio || 1); W = cv.clientWidth; H = cv.clientHeight;
    cv.width = W * d; cv.height = H * d; x.setTransform(d, 0, 0, d, 0, 0);
  }
  function kapat() { acik = false; if (kutu) kutu.classList.remove("acik"); cancelAnimationFrame(raf); raf = 0; }
  window.asistanSeviye = function (v) { sonGercek = performance.now(); hedef = Math.max(0.05, Math.min(1, +v || 0)); };
  window.asistanGorsel = function (o) {
    if (!o) return;
    if (o.d === "kapat") { kapat(); return; }
    if (!kutu) kur();
    stilOku();
    if ((o.d === "karsila" || o.d === "dinliyor") && o.m) ad = o.m;
    durum = o.d === "karsila" ? "konusuyor" : o.d === "kismi" ? "dinliyor" : o.d;
    yazi.classList.toggle("soluk", o.d === "dusunuyor");
    if (o.d === "karsila") { yazi.textContent = ""; alt.textContent = ad; }
    else if (o.d === "dinliyor") { yazi.textContent = ""; alt.textContent = ad + " dinliyor"; }
    else if (o.d === "kismi") { yazi.textContent = o.m; alt.textContent = ad + " dinliyor"; }
    else if (o.d === "dusunuyor") { yazi.textContent = o.m; alt.textContent = "Bakıyorum…"; }
    else if (o.d === "konusuyor") { yazi.textContent = o.m; alt.textContent = ad; }
    if (!acik) { acik = true; kutu.classList.add("acik"); if (!raf) raf = requestAnimationFrame(ciz); }
  };
  function sesTaklit(t) {
    if (durum === "dusunuyor") { hedef = 0.08; return; }
    if (durum === "dinliyor" && performance.now() - sonGercek < 600) return; // gerçek mikrofon seviyesi geliyor
    if (durum === "dinliyor") { hedef = 0.1 + 0.05 * Math.sin(t * 2); return; }
    const hece = Math.max(0, Math.sin(t * 5.5 * Math.PI)) * (0.55 + 0.45 * Math.sin(t * 1.3) + 0.2 * Math.sin(t * 7.1));
    hedef = Math.min(1, Math.max(0.05, hece));
  }
const RENK=["#3DDBC4","#7C8CFF","#FF6FA8","#FFC857"];
  
  function kure(t){
   const cx=W/2,cy=H/2,R=Math.min(H*.3,W*.18),d=durum==="dusunuyor";
   const h=x.createRadialGradient(cx,cy,R*.5,cx,cy,R*(2+sev));
   h.addColorStop(0,"rgba(61,219,196,.35)");h.addColorStop(1,"rgba(61,219,196,0)");
   x.fillStyle=h;x.fillRect(0,0,W,H);
   x.globalCompositeOperation="lighter";
   for(let k=0;k<3;k++){
    const r=R*(1.02+sev*(.18+k*.1))+(d?Math.sin(t*2+k)*3:0),n=90;
    x.beginPath();
    for(let i=0;i<=n;i++){const a=i/n*Math.PI*2+(d?t*(1+k*.4):t*.4*(k%2?1:-1));
     const w=1+Math.sin(a*3+t*2.2+k*2)*(.04+sev*.14)+Math.sin(a*5-t*3+k)*(.02+sev*.07);
     const px=cx+Math.cos(a)*r*w,py=cy+Math.sin(a)*r*w;i?x.lineTo(px,py):x.moveTo(px,py)}
    x.strokeStyle=RENK[k];x.lineWidth=3;x.shadowColor=RENK[k];x.shadowBlur=18;x.stroke();
   }
   x.shadowBlur=0;x.globalCompositeOperation="source-over";
   const g=x.createRadialGradient(cx-R*.3,cy-R*.3,2,cx,cy,R);
   g.addColorStop(0,"#ffffff");g.addColorStop(.35,"#bff5ee");g.addColorStop(1,"#22b8a6");
   x.fillStyle=g;x.beginPath();x.arc(cx,cy,R*(.78+sev*.14),0,Math.PI*2);x.fill();
  }
  function dalga(t){
   const cy=H/2,d=durum==="dusunuyor";
   x.globalCompositeOperation="lighter";
   RENK.forEach((c,k)=>{
    const gen=(d?.12:.18+sev*.82)*H*.38*(1-k*.13);
    x.beginPath();
    for(let px=0;px<=W;px+=4){
     const u=px/W,zarf=Math.sin(u*Math.PI)**2;
     const y=cy+Math.sin(u*(6+k*1.7)*Math.PI+t*(2+k*.6)*(k%2?-1:1))*gen*zarf;
     px?x.lineTo(px,y):x.moveTo(px,y)}
    x.strokeStyle=c;x.lineWidth=3.5-k*.5;x.shadowColor=c;x.shadowBlur=14;x.stroke();
   });
   x.shadowBlur=0;x.globalCompositeOperation="source-over";
  }
  const CN=21,cb=new Array(CN).fill(0);
  function cubuk(t){
   const bw=Math.min(14,W/(CN*2.2)),gap=bw*.9,top=CN*bw+(CN-1)*gap,sx=(W-top)/2,cy=H/2;
   for(let i=0;i<CN;i++){
    const m=1-Math.abs(i-(CN-1)/2)/((CN-1)/2);
    let h;
    if(durum==="dusunuyor"){const p=(Math.sin(t*4-i*.6)+1)/2;h=.08+p*.22}
    else h=.06+sev*(.35+.65*m)*(.55+.45*Math.abs(Math.sin(t*9+i*1.9)));
    cb[i]+=(h-cb[i])*.35;
    const hh=Math.max(bw,cb[i]*H*.9),px=sx+i*(bw+gap);
    const g=x.createLinearGradient(0,cy-hh/2,0,cy+hh/2);
    g.addColorStop(0,"#7C8CFF");g.addColorStop(.5,"#3DDBC4");g.addColorStop(1,"#7C8CFF");
    x.fillStyle=g;x.beginPath();if(x.roundRect)x.roundRect(px,cy-hh/2,bw,hh,bw/2);else x.rect(px,cy-hh/2,bw,hh);x.fill();
   }
  }
  function ciz(ms) {
    if (!acik) { raf = 0; return; }
    const t = ms / 1000; sesTaklit(t); sev += (hedef - sev) * 0.18;
    if (!W) boyut();
    x.clearRect(0, 0, W, H);
    (stil === "dalga" ? dalga : stil === "cubuk" ? cubuk : kure)(t);
    raf = requestAnimationFrame(ciz);
  }
})();
