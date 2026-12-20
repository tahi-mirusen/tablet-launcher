
/* =========================================================
   v2.8 batch: multi-select / preview / search filter /
   push(SSE) / xfer log / settings history / custom widgets
   ========================================================= */

/* ---------- 1. selection persistence + shift-range + bulk ops ---------- */
const FE_SEL_KEY = "feSelPaths";
function feSelSet(){ try{ return new Set(JSON.parse(sessionStorage.getItem(FE_SEL_KEY)||"[]")); }catch(e){ return new Set(); } }
function feSelHas(p){ return feSelSet().has(p); }
function feSelSave(s){ try{ sessionStorage.setItem(FE_SEL_KEY, JSON.stringify([...s].slice(-1000))); }catch(e){} }
let feAnchorIdx = -1;
(function(){
  const box = document.getElementById("winFiles");
  if(!box) return;
  box.addEventListener("change", e=>{
    if(!e.target.classList.contains("selc")) return;
    const s = feSelSet();
    if(e.target.checked) s.add(e.target.value); else s.delete(e.target.value);
    feSelSave(s);
    if(e.target.checked && e.target.dataset.idx!==undefined) feAnchorIdx = +e.target.dataset.idx;
    updSel();
  });
  box.addEventListener("click", e=>{
    const cb = e.target.closest(".selc");
    if(cb && e.shiftKey && cb.dataset.idx!==undefined){
      e.preventDefault();
      feShiftSel(+cb.dataset.idx);
    }
  });
})();
function feShiftSel(idx){
  const boxes=[...document.querySelectorAll("#winFiles .selc")];
  if(!boxes.length) return;
  if(feAnchorIdx<0 || feAnchorIdx>=boxes.length) feAnchorIdx=idx;
  const a=Math.min(feAnchorIdx,idx), b=Math.max(feAnchorIdx,idx);
  const s=feSelSet();
  for(let i=a;i<=b;i++){ const cb=boxes[i]; if(cb){ cb.checked=true; s.add(cb.value); } }
  feSelSave(s); feAnchorIdx=idx; updSel();
}
function selPaths(){ return [...document.querySelectorAll("#winFiles .selc:checked")].map(c=>c.value); }
function clearSel(){
  document.querySelectorAll("#winFiles .selc").forEach(c=>c.checked=false);
  feSelSave(new Set()); updSel();
}
function toggleSelAll(v){
  const s = feSelSet();
  document.querySelectorAll("#winFiles .selc").forEach(c=>{
    c.checked=v; if(v) s.add(c.value); else s.delete(c.value);
  });
  feSelSave(s); updSel();
}
async function dlSelected(){
  const paths = selPaths();
  if(!paths.length){ alert(T("項目を選択してください")); return; }
  if(paths.length===1){
    const a=document.createElement("a");
    a.href="/api/file?path="+encodeURIComponent(paths[0]);
    a.download=paths[0].split("/").pop(); a.click(); return;
  }
  try{
    const r = await api("/api/zipmulti",{method:"POST",
      headers:{"Content-Type":"application/json"},body:JSON.stringify({paths})});
    if(!r.ok){ alert(T("ダウンロードに失敗しました")); return; }
    const blob=await r.blob();
    const a=document.createElement("a");
    a.href=URL.createObjectURL(blob); a.download="selected_"+paths.length+".zip"; a.click();
    URL.revokeObjectURL(a.href);
  }catch(e){ alert(T("ダウンロードに失敗しました")+": "+e.message); }
}
async function delSelected(){
  const paths = selPaths();
  if(!paths.length){ alert(T("項目を選択してください")); return; }
  if(!confirm(paths.length+T("件を削除しますか？（ゴミ箱へ移動）"))) return;
  let ok=0, fail=0;
  for(const p of paths){
    try{
      const r = await api("/api/delete?path="+encodeURIComponent(p),{method:"POST"});
      if(r.ok) ok++; else fail++;
    }catch(e){ fail++; }
  }
  toast(T("削除"), ok+T("件削除")+(fail?(" / "+fail+T("件失敗")):""));
  clearSel(); loadFiles(currentPath);
}

/* ---------- 2. preview: pinch zoom / swipe / media nav ---------- */
let previewList = [], previewIdx = -1;
function previewNavMedia(d){
  if(previewIdx<0 || !previewList.length) return;
  previewIdx = (previewIdx + d + previewList.length) % previewList.length;
  const f = previewList[previewIdx];
  previewFile(f.path, f.name);
}
function previewFile(path,name){
  const ext = (name.includes(".")?name.split(".").pop():"").toLowerCase();
  if(isImgExt(name)){ openImgView(path, name); return; }
  previewPath = path; previewName2 = name;
  const url = "/api/file?path=" + encodeURIComponent(path) + "&inline=1";
  const fr = document.getElementById("previewFrame");
  const vd = document.getElementById("previewVideo");
  const ad = document.getElementById("previewAudio");
  fr.style.display = "none"; vd.style.display = "none"; ad.style.display = "none";
  document.getElementById("pvPrev").style.display = "none";
  document.getElementById("pvNext").style.display = "none";
  if(VID_EXTS.includes(ext) || AUD_EXTS.includes(ext)){
    previewList = fileEntries.filter(e=>!e.dir && (VID_EXTS.includes((e.name.includes(".")?e.name.split(".").pop():"").toLowerCase()) || AUD_EXTS.includes((e.name.includes(".")?e.name.split(".").pop():"").toLowerCase())));
    previewIdx = previewList.findIndex(e=>e.path===path);
    if(previewIdx>=0 && previewList.length>1){
      document.getElementById("pvPrev").style.display = "";
      document.getElementById("pvNext").style.display = "";
    }
    if(VID_EXTS.includes(ext)){ vd.src = url; vd.style.display = ""; }
    else { ad.src = url; ad.style.display = ""; }
  }else{
    fr.src = url; fr.style.display = "";
  }
  document.getElementById("previewName").textContent = name;
  document.getElementById("previewOverlay").classList.add("open");
}
(function(){
  const body = document.querySelector("#imgView .iv-body");
  const img = document.getElementById("ivImg");
  if(!body || !img) return;
  img.style.transformOrigin = "center center";
  let scale=1, tx=0, ty=0, pts=new Map(), last=null;
  let pinchD=0, moved=false, sx=0, sy=0;
  function apply(){ img.style.transform = `translate(${tx}px,${ty}px) scale(${scale})`; }
  function resetZoom(){ scale=1; tx=0; ty=0; apply(); }
  window.__ivResetZoom = resetZoom;
  function clampPan(){
    const r = body.getBoundingClientRect();
    const maxX = r.width*(scale-1)/2, maxY = r.height*(scale-1)/2;
    tx = Math.max(-maxX, Math.min(maxX, tx));
    ty = Math.max(-maxY, Math.min(maxY, ty));
  }
  body.addEventListener("pointerdown", e=>{
    if(ivEditing) return;
    pts.set(e.pointerId,{x:e.clientX,y:e.clientY});
    try{ body.setPointerCapture(e.pointerId); }catch(err){}
    if(pts.size===1){ last={x:e.clientX,y:e.clientY}; sx=e.clientX; sy=e.clientY; moved=false; }
    if(pts.size===2){
      const p=[...pts.values()];
      pinchD = Math.hypot(p[0].x-p[1].x, p[0].y-p[1].y);
      last=null;
    }
  });
  body.addEventListener("pointermove", e=>{
    if(!pts.has(e.pointerId) || ivEditing) return;
    pts.set(e.pointerId,{x:e.clientX,y:e.clientY});
    if(pts.size>=2){
      const p=[...pts.values()];
      const d = Math.hypot(p[0].x-p[1].x, p[0].y-p[1].y);
      if(pinchD>0){
        const ns = Math.min(6, Math.max(1, scale * d/pinchD));
        if(ns!==scale){ scale=ns; clampPan(); apply(); moved=true; }
      }
      pinchD = d;
      return;
    }
    if(!last) return;
    const dx=e.clientX-last.x, dy=e.clientY-last.y;
    last={x:e.clientX,y:e.clientY};
    if(Math.abs(e.clientX-sx)+Math.abs(e.clientY-sy)>10) moved=true;
    if(scale>1){ tx+=dx; ty+=dy; clampPan(); apply(); }
  });
  function endPtr(e){
    pts.delete(e.pointerId);
    if(pts.size<2) pinchD=0;
    if(pts.size===0){
      if(!ivEditing && scale<=1.01 && moved){
        const dx=e.clientX-sx;
        if(Math.abs(dx)>60){ ivNav(dx<0?1:-1); moved=true; }
      }
      if(moved) setTimeout(()=>{moved=false;},50);
      last=null;
    }
  }
  body.addEventListener("pointerup", endPtr);
  body.addEventListener("pointercancel", endPtr);
  body.addEventListener("click", e=>{
    if(moved){ e.stopPropagation(); e.preventDefault(); moved=false; }
  }, true);
  const _showIv = showIv;
  showIv = function(){ _showIv(); resetZoom(); };
})();

/* ---------- 3. search filter ---------- */
let smLastRaw = [];
function smFPass(f){
  const ext=(document.getElementById("smFExt")?.value||"").trim().toLowerCase().replace(/^\./,"");
  if(ext){
    const fe=(f.name.includes(".")?f.name.split(".").pop():"").toLowerCase();
    if(fe!==ext) return false;
  }
  const sv=document.getElementById("smFSize")?.value||"";
  if(sv){
    const sz=f.size||0, mb=parseFloat(sv);
    if(sv==="1000"){ if(sz < 100*1024*1024) return false; }
    else if(sz >= mb*1024*1024) return false;
  }
  const dv=document.getElementById("smFDate")?.value||"";
  if(dv && f.mtime){
    const days=(Date.now()-f.mtime)/86400000;
    if(days > parseInt(dv)) return false;
  }
  if(document.getElementById("smFImg")?.checked && !(f.name&&isImgExt(f.name))) return false;
  if(document.getElementById("smFFolder")?.checked && !f.dir) return false;
  return true;
}
function smRenderFiles(){
  const sec=document.getElementById("smFileSec");
  const box=document.getElementById("smFiles");
  const list=smLastRaw.filter(smFPass);
  document.getElementById("smFBar").style.display = smLastRaw.length?"":"none";
  document.getElementById("smFCount").textContent = smLastRaw.length?`(${list.length}/${smLastRaw.length})`:"";
  sec.style.display = smLastRaw.length?"":"none";
  if(list.length) document.getElementById("smEmpty").style.display="none";
  box.innerHTML = list.map((f,i)=>
    `<div class="sm-file" data-i="${i}" style="display:flex;align-items:center;gap:8px;padding:6px 8px;border-radius:6px;cursor:pointer;font-size:12px">`+
    `<span style="font-size:16px">${f.dir?"📁":"📄"}</span>`+
    `<span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${f.snippet?`<span class="meta" style="color:#888">…${esc(f.snippet)}… </span>`:""}${esc(f.name)}</span>`+
    `<span class="meta" style="font-size:10px">${esc((f.apath||f.path||"").split("/").slice(0,-1).join("/"))}</span></div>`
  ).join("");
  box.querySelectorAll(".sm-file").forEach(el=>{
    el.onclick=()=>{
      const f=list[+el.dataset.i];
      closeStart();
      if(f.dir){ openWin("winFiles"); loadFiles(f.path); }
      else previewFile(f.path, f.name);
    };
    el.onmouseenter=()=>el.style.background="#e5f1fb";
    el.onmouseleave=()=>el.style.background="";
  });
}
async function smFileSearch(q){
  const sec = document.getElementById("smFileSec");
  const box = document.getElementById("smFiles");
  if(q.length < 2){
    smLastRaw=[]; sec.style.display="none"; box.innerHTML="";
    document.getElementById("smFBar").style.display="none";
    document.getElementById("smFCount").textContent="";
    return;
  }
  const seq = ++smSearchSeq;
  const contentMode = document.getElementById("smContent")?.checked ? "&content=1" : "";
  try{
    const j = await (await api("/api/search?q="+encodeURIComponent(q)+contentMode)).json();
    if(seq !== smSearchSeq) return;
    const contentHits = j.content || [];
    smLastRaw = (j.results || []).concat(contentHits);
    smRenderFiles();
  }catch(e){ sec.style.display="none"; box.innerHTML=""; smLastRaw=[]; }
}
["smFExt","smFSize","smFDate","smFImg","smFFolder"].forEach(id=>{
  const el=document.getElementById(id);
  if(el) el.addEventListener("input", smRenderFiles);
});

/* ---------- 4. push notifications via SSE ---------- */
(function(){
  if(!window.EventSource) return;
  try{
    const es = new EventSource("/api/events");
    es.addEventListener("notif", ev=>{
      try{
        const n = JSON.parse(ev.data);
        const body=(n.text||n.big||"").slice(0,80);
        toast("🔔 "+(n.title||n.pkg||T("通知")), body);
        if(document.getElementById("winNotif")?.classList.contains("open")) loadNotif();
      }catch(e){}
    });
    es.addEventListener("quake", ev=>{
      try{
        const q = JSON.parse(ev.data);
        const sh = q.maxi ? T("震度")+q.maxi : "";
        toast("🌊 "+(q.ttl||T("地震情報")), `${q.anm||""} ${sh} ${q.mag?("M"+q.mag):""}`.trim());
        if(document.getElementById("winQuake")?.classList.contains("open")) loadQuake();
        if(typeof dbQuake==="function" && !document.getElementById("dashboard")?.classList.contains("hidden")) dbQuake();
        quakeAlertCheck(q);
      }catch(e){}
    });
    es.onerror = ()=>{};
  }catch(e){}
})();

/* ---------- 5. notif read state (server-side) ---------- */
function notifMarkRead(){
  try{ localStorage.setItem(NF_READ_KEY, String(Date.now())); }catch(e){}
  api("/api/notif/read",{method:"POST",headers:{"Content-Type":"application/json"},body:"{\"all\":true}"}).catch(()=>{});
  renderNotif();
}
async function notifReadOne(key){
  try{ await api("/api/notif/read",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({key:key})}); }catch(e){}
  const n = NF_ALL.find(x=>x.key===key); if(n) n.read = true;
  renderNotif();
}
function renderNotif(){
  const q = (document.getElementById("nfFilter")?.value||"").toLowerCase();
  const readAt = notifReadAt();
  const unreadOnly = document.getElementById("nfUnreadOnly")?.checked;
  const ongoingOnly = document.getElementById("nfOngoing")?.checked;
  const hidePkgs = new Set((()=>{try{return (localStorage.getItem("nfHidePkg")||"").split(",").map(s=>s.trim()).filter(Boolean)}catch(e){return[]}})());
  const nfHideEl = document.getElementById("nfHidePkg");
  if(nfHideEl && !nfHideEl.value){ try{ nfHideEl.value = localStorage.getItem("nfHidePkg")||""; }catch(e){} }
  const isRead = n => n.read===true || ((n.time||0) <= readAt && n.read!==false);
  const list = NF_ALL.filter(n=>{
    if(unreadOnly && isRead(n)) return false;
    if(ongoingOnly && !n.ongoing) return false;
    if(n.pkg && hidePkgs.has(n.pkg)) return false;
    return !q ||
    (n.title||"").toLowerCase().includes(q) ||
    (n.text||"").toLowerCase().includes(q) ||
    (n.big||"").toLowerCase().includes(q) ||
    (n.pkg||"").toLowerCase().includes(q) ||
    (n.sub||"").toLowerCase().includes(q);
  });
  document.getElementById("nfList").innerHTML = list.map(n=>{
      const t = n.time ? new Date(n.time).toLocaleString("ja-JP") : "";
      const body = n.big || n.text || "";
      const unread = !isRead(n);
      return `<div style="padding:6px 0;border-bottom:1px solid #eee;${unread?"border-left:3px solid #1e88e5;padding-left:6px;background:#f5f9ff":""}">`+
        `<div><b>${esc(n.title||T("(タイトルなし)"))}</b> `+
        `<span class="meta">${esc(n.pkg||"")}${n.ongoing?" "+T("常駐"):""}</span>`+
        (unread?`<button class="mini" style="font-size:9px;margin-left:4px" onclick="notifReadOne(${JSON.stringify(n.key)})">${T("既読")}</button>`:"")+
        `</div>`+
        (body ? `<div style="margin-top:2px;white-space:pre-wrap">${esc(body)}</div>` : "")+
        (n.sub ? `<div class="meta">${esc(n.sub)}</div>` : "")+
        ((n.actions||[]).length ? `<div style="display:flex;gap:4px;flex-wrap:wrap;margin-top:4px">`+
          (n.actions||[]).map((a,i)=>`<button class="mini" onclick="notifAction(${JSON.stringify(n.key)},${i})">${esc(a)}</button>`).join("")+
          `<button class="mini danger" onclick="notifAction(${JSON.stringify(n.key)},-1)">✕ 消去</button></div>` : "")+
        ((n.replyable||[]).some(Boolean) ? `<div style="display:flex;gap:4px;flex-wrap:wrap;margin-top:4px;align-items:center">`+
          `<span class="meta" style="font-size:10px">${T("定型返信:")}</span>`+
          nfTemplates().map(t=>`<button class="mini" style="font-size:10px" onclick="notifReply(${JSON.stringify(n.key)},${(n.replyable||[]).indexOf(true)},${JSON.stringify(t)})">${esc(t)}</button>`).join("")+
          `<button class="mini" style="font-size:10px" onclick="editNotifTemplates()">✎</button></div>` : "")+
        `<div class="meta" style="font-size:10px">${esc(t)}</div></div>`;
    }).join("") || `<div class="meta">${T("通知はまだありません")}</div>`;
}

/* ---------- 6. transfer history ---------- */
async function loadXfer(){
  const el = document.getElementById("xferHist");
  if(!el) return;
  try{
    const j = await (await api("/api/xferlog")).json();
    const list = j.list||[];
    if(!list.length){ el.innerHTML = `<div class="meta">履歴はありません</div>`; return; }
    el.innerHTML = `<table style="width:100%;border-collapse:collapse;font-size:11px">`+
      list.slice(0,30).map((x,i)=>{
        const t = x.ts?new Date(x.ts).toLocaleString("ja-JP",{month:"numeric",day:"numeric",hour:"2-digit",minute:"2-digit"}):"";
        const names = (x.from||[]).map(f=>f.split("/").pop()).join(", ");
        return `<tr><td style="padding:2px 4px;vertical-align:top">${t}</td>`+
          `<td style="padding:2px 4px">${x.op==="copy"?T("📄コピー"):T("✂移動")} ${esc(names)}${(x.from||[]).length>2?` ${T("他")}${x.from.length-2}${T("件")}`:""}<br>`+
          `<span class="meta" style="font-size:10px">→ ${esc(x.to||"")}</span></td>`+
          `<td style="width:36px"><a href="#" onclick="xferReRun(${i});return false">↻</a></td></tr>`;
      }).join("") + `</table>`;
    window.__xferList = list;
  }catch(e){ el.innerHTML = `<div class="meta">取得失敗</div>`; }
}
async function xferReRun(i){
  const x = (window.__xferList||[])[i];
  if(!x || !(x.from||[]).length) return;
  if(!confirm(T("再実行")+": "+x.op+" "+(x.from||[]).length+T("件 → ")+x.to+" ?")) return;
  const r = await api("/api/move",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({paths:x.from, to:x.to, copy:x.op==="copy"})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("失敗しました")); return; }
  toast(T("転送"), T("再実行しました"));
  loadXfer();
}

/* ---------- 7. settings generations ---------- */
async function loadSetHist(){
  const el = document.getElementById("setHistList");
  if(!el) return;
  el.innerHTML = `<div class="meta">読み込み中...</div>`;
  try{
    const j = await (await api("/api/settings/history")).json();
    const list = j.list||[];
    if(!list.length){ el.innerHTML = `<div class="meta">世代はまだありません（1時間毎に自動作成）</div>`; return; }
    el.innerHTML = `<table style="width:100%;border-collapse:collapse;font-size:11px">`+
      list.map(g=>{
        const t = g.at?new Date(g.at).toLocaleString("ja-JP"):"?";
        return `<tr><td style="padding:2px 4px">${esc(t)}</td>`+
          `<td style="width:60px"><a href="#" onclick="restoreSetGen(${g.idx},'${esc(t)}');return false">復元</a></td></tr>`;
      }).join("") + `</table>`;
  }catch(e){ el.innerHTML = `<div class="meta">取得失敗</div>`; }
}
async function restoreSetGen(idx, label){
  if(!confirm(T("この世代に設定を復元しますか？")+"\n"+label+"\n\n"+T("復元後はアプリの再起動が必要です"))) return;
  const r = await api("/api/settings/restore",{method:"POST",
    headers:{"Content-Type":"application/json"},body:JSON.stringify({idx:idx})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("復元に失敗しました")); return; }
  toast(T("復元"), T("復元しました。アプリを再起動してください"));
}

/* ---------- 8. custom widget SDK ---------- */
const CW_KEY = "tbl_custom_widgets";
function customWidgets(){ try{ return JSON.parse(localStorage.getItem(CW_KEY)||"[]"); }catch(e){ return []; } }
function saveCustomWidgets(a){
  try{ localStorage.setItem(CW_KEY, JSON.stringify(a)); }catch(e){}
  renderWidgets(); renderCwSettings();
}
let cwEditId = null;
function openCwEditor(id){
  cwEditId = id || null;
  const c = id ? customWidgets().find(x=>x.id===id) : null;
  document.getElementById("cwTitle").value = c ? c.title : "";
  document.getElementById("cwHtml").value = c ? c.html : "";
  document.getElementById("cwJs").value = c ? c.js : "";
  renderCwOverlayList();
  document.getElementById("cwOverlay").classList.add("open");
  cwPreview();
}
function closeCwEditor(){ document.getElementById("cwOverlay").classList.remove("open"); }
function addCustomWidget(){ openCwEditor(null); }
function editCustomWidget(id){ openCwEditor(id); }
function renderCwOverlayList(){
  const el = document.getElementById("cwOverlayList");
  if(!el) return;
  const a = customWidgets();
  if(!a.length){ el.innerHTML = `<div class="meta">なし</div>`; return; }
  el.innerHTML = a.map(c=>
    `<div style="display:flex;gap:6px;align-items:center;padding:3px 0;font-size:12px">`+
    `<span style="flex:1">🧩 ${esc(c.title)}</span>`+
    `<button class="mini" onclick='openCwEditor("${c.id}")'>✎</button>`+
    `<button class="mini danger" onclick='delCustomWidget("${c.id}")'>×</button></div>`).join("");
}
function cwPreview(){
  const pv = document.getElementById("cwPreview");
  if(!pv) return;
  try{ pv.innerHTML = document.getElementById("cwHtml").value || ""; }
  catch(e){ pv.textContent = "HTML error: "+e.message; return; }
  initCustomWidget(pv, {js:document.getElementById("cwJs").value||""});
}
function cwSave(){
  const title = document.getElementById("cwTitle").value.trim();
  const html = document.getElementById("cwHtml").value;
  const js = document.getElementById("cwJs").value;
  if(!html.trim()){ alert(T("HTMLを入力してください")); return; }
  const a = customWidgets();
  if(cwEditId){
    const c = a.find(x=>x.id===cwEditId);
    if(c){ c.title = title||"Widget"; c.html = html; c.js = js; }
  }else{
    a.push({id:Date.now().toString(36), title:title||"Widget", html:html, js:js});
  }
  saveCustomWidgets(a);
  renderCwOverlayList();
  toast(T("保存"), T("保存しました"));
}
function delCustomWidget(id){
  if(!confirm(T("削除しますか？"))) return;
  saveCustomWidgets(customWidgets().filter(c=>c.id!==id));
  renderCwOverlayList();
}
function buildCustomWidget(c){
  return mkWidget("custom:"+c.id, "🧩 "+c.title, c.html);
}
function initCustomWidget(w,c){
  try{ new Function("w","api","T","wGet","wSet", c.js||"")(w,api,T,wGet,wSet); }catch(e){}
}
function renderCwSettings(){
  const el = document.getElementById("cwList");
  if(!el) return;
  const a = customWidgets();
  if(!a.length){ el.innerHTML = `<div class="meta">なし</div>`; return; }
  el.innerHTML = a.map(c=>
    `<div style="display:flex;gap:6px;align-items:center;padding:3px 0;font-size:12px">`+
    `<span style="flex:1">🧩 ${esc(c.title)}</span>`+
    `<button class="mini" onclick='editCustomWidget("${c.id}")'>✎</button>`+
    `<button class="mini danger" onclick='delCustomWidget("${c.id}")'>×</button></div>`).join("");
}
function anyWidget(){ return widgetOn() || W_NAMES.some(n=>wCount(n)>0) || customWidgets().length>0; }
async function renderWidgets(){
  const el = document.getElementById("deskWidgets");
  if(!el) return;
  const customs = customWidgets();
  if(!anyWidget()){ el.innerHTML=""; return; }
  el.innerHTML = "";
  if(widgetOn()) el.appendChild(await buildStatsWidget());
  for(const [name,fn] of W_TYPES){
    const cnt = wCount(name);
    for(let k=0;k<cnt;k++){
      const key = name + (k===0?"":(k+1));
      el.appendChild(await window[fn](key));
    }
  }
  for(const c of customs){
    const w = buildCustomWidget(c);
    el.appendChild(w);
    requestAnimationFrame(()=>initCustomWidget(w,c));
  }
}

/* ---------- 9. widget snap + alignment guides ---------- */
const W_SNAP = 8, W_ALIGN_TH = 6;
let _wgv=null, _wgh=null;
function wGuideEls(){
  const c = document.getElementById("deskWidgets");
  if(!_wgv){
    _wgv=document.createElement("div"); _wgv.className="w-guide w-guide-v";
    _wgh=document.createElement("div"); _wgh.className="w-guide w-guide-h";
    c.appendChild(_wgv); c.appendChild(_wgh);
  }
  return [_wgv,_wgh];
}
function dragWidget(ev,w,key){
  ev.preventDefault();
  const cont = document.getElementById("deskWidgets").getBoundingClientRect();
  const r = w.getBoundingClientRect();
  const dx = ev.clientX - r.left, dy = ev.clientY - r.top;
  w.classList.add("dragging");
  w.style.bottom = "auto";
  const [gv,gh] = wGuideEls();
  function mv(e){
    let x = e.clientX - cont.left - dx, y = e.clientY - cont.top - dy;
    x = Math.max(0, Math.min(cont.width - r.width, x));
    y = Math.max(0, Math.min(cont.height - r.height, y));
    let showV=false, showH=false;
    let bestX=1e9, bestY=1e9, gx=0, gy=0;
    document.querySelectorAll("#deskWidgets .widget").forEach(o=>{
      if(o===w || o.classList.contains("w-guide")) return;
      const or=o.getBoundingClientRect();
      const ol=or.left-cont.left, ot=or.top-cont.top;
      const orr=ol+or.width, ob=ot+or.height;
      [ol, orr-r.width, ol+or.width/2-r.width/2].forEach(cx=>{
        const d=Math.abs(x-cx); if(d<bestX){bestX=d;gx=cx;}
      });
      [ot, ob-r.height, ot+or.height/2-r.height/2].forEach(cy=>{
        const d=Math.abs(y-cy); if(d<bestY){bestY=d;gy=cy;}
      });
    });
    if(bestX<W_ALIGN_TH){ x=gx; showV=true; }
    if(bestY<W_ALIGN_TH){ y=gy; showH=true; }
    x=Math.round(x/W_SNAP)*W_SNAP; y=Math.round(y/W_SNAP)*W_SNAP;
    x=Math.max(0,Math.min(cont.width-r.width,x));
    y=Math.max(0,Math.min(cont.height-r.height,y));
    w.style.left=x+"px"; w.style.top=y+"px";
    gv.style.display = showV?"block":"none";
    if(showV) gv.style.left = gx+"px";
    gh.style.display = showH?"block":"none";
    if(showH) gh.style.top = gy+"px";
  }
  function up(){
    document.removeEventListener("pointermove", mv);
    document.removeEventListener("pointerup", up);
    w.classList.remove("dragging");
    if(_wgv) _wgv.style.display="none";
    if(_wgh) _wgh.style.display="none";
    saveWPos(key, parseFloat(w.style.left), parseFloat(w.style.top));
  }
  document.addEventListener("pointermove", mv);
  document.addEventListener("pointerup", up);
}

/* ---------- 10. loadSettings hook ---------- */
const _loadSettings = loadSettings;
loadSettings = function(){
  _loadSettings();
  renderCwSettings();
  loadXfer();
  loadSetHist();
};
/* ---------- 9b. widget maker (no-code builder) ---------- */
const WM_TYPES = {
  text:{label:"📝 テキスト", fields:[
    {k:"text",label:"文字",d:"Hello"},
    {k:"size",label:"サイズ(px)",d:16,t:"num"},
    {k:"bold",label:"太字",d:false,t:"chk"},
    {k:"color",label:"色",d:"#263238",t:"color"},
    {k:"align",label:"揃え",d:"left",t:"sel",opts:[["left","左"],["center","中央"],["right","右"]]}]},
  clock:{label:"🕐 時計", fields:[
    {k:"fmt",label:"形式",d:"time",t:"sel",opts:[["time","時刻"],["datetime","日時"],["date","日付"]]},
    {k:"size",label:"サイズ(px)",d:26,t:"num"},
    {k:"color",label:"色",d:"#263238",t:"color"}]},
  battery:{label:"🔋 バッテリー", fields:[]},
  system:{label:"📊 システム", fields:[
    {k:"cpu",label:"CPU",d:true,t:"chk"},
    {k:"mem",label:"メモリ",d:true,t:"chk"},
    {k:"temp",label:"温度",d:true,t:"chk"},
    {k:"net",label:"通信量",d:true,t:"chk"}]},
  weather:{label:"🌤 天気", fields:[
    {k:"city",label:"都市",d:"Tokyo"}]},
  bar:{label:"▬ プログレスバー", fields:[
    {k:"label",label:"ラベル",d:"進捗"},
    {k:"value",label:"値(0-100)",d:50,t:"num"}]},
  button:{label:"🔘 ボタン", fields:[
    {k:"label",label:"ラベル",d:"開く"},
    {k:"action",label:"動作",d:"url",t:"sel",opts:[["url","URLを開く"],["api","APIを呼ぶ(GET)"]]},
    {k:"target",label:"URL / APIパス",d:"https://example.com"}]},
  image:{label:"🖼 画像", fields:[
    {k:"src",label:"URL / ファイルパス",d:""}]},
  todo:{label:"✅ ToDo件数", fields:[]},
  divider:{label:"─ 区切り線", fields:[]}
};
let wmParts = [], wmSel = -1, wmId = null;
function openWidgetMaker(id){
  wmId = id || null;
  const c = id ? customWidgets().find(x=>x.id===id) : null;
  wmParts = (c && c.maker && Array.isArray(c.parts)) ? JSON.parse(JSON.stringify(c.parts)) : [];
  wmSel = -1;
  document.getElementById("wmTitle").value = c ? c.title : "";
  document.getElementById("wmDelBtn").style.display = c ? "" : "none";
  wmRenderParts(); wmRenderPalette(); wmRenderProps();
  document.getElementById("wmOverlay").classList.add("open");
  wmPreview();
}
function closeWidgetMaker(){ document.getElementById("wmOverlay").classList.remove("open"); }
function wmRenderPalette(){
  document.getElementById("wmPalette").innerHTML = Object.keys(WM_TYPES).map(t=>{
    const d = WM_TYPES[t];
    return `<button class="ghost" style="padding:6px 4px;font-size:11px" onclick="wmAddPart('${t}')">${d.label}</button>`;
  }).join("");
}
function wmAddPart(t){
  const cfg = {};
  (WM_TYPES[t].fields||[]).forEach(f=>cfg[f.k]=f.d);
  wmParts.push({type:t, cfg});
  wmSel = wmParts.length-1;
  wmRenderParts(); wmRenderProps(); wmPreview();
}
function wmDelPart(i){ wmParts.splice(i,1); if(wmSel>=wmParts.length) wmSel=wmParts.length-1; wmRenderParts(); wmRenderProps(); wmPreview(); }
function wmMovePart(i,d){
  const j=i+d; if(j<0||j>=wmParts.length) return;
  [wmParts[i],wmParts[j]]=[wmParts[j],wmParts[i]];
  wmSel=j; wmRenderParts(); wmRenderProps(); wmPreview();
}
function wmRenderParts(){
  const el = document.getElementById("wmParts");
  if(!wmParts.length){ el.innerHTML = `<div class="meta">パーツがありません。下から追加してください</div>`; return; }
  el.innerHTML = wmParts.map((p,i)=>{
    const sel = i===wmSel;
    return `<div onclick="wmSel=${i};wmRenderParts();wmRenderProps()" style="display:flex;gap:4px;align-items:center;padding:4px 6px;margin:2px 0;border-radius:6px;cursor:pointer;font-size:12px;${sel?"background:var(--accSoft);border:1px solid var(--acc)":"border:1px solid #eee"}">`+
      `<span style="flex:1">${WM_TYPES[p.type].label}</span>`+
      `<button class="mini" onclick="event.stopPropagation();wmMovePart(${i},-1)">↑</button>`+
      `<button class="mini" onclick="event.stopPropagation();wmMovePart(${i},1)">↓</button>`+
      `<button class="mini danger" onclick="event.stopPropagation();wmDelPart(${i})">×</button></div>`;
  }).join("");
}
function wmRenderProps(){
  const el = document.getElementById("wmProps");
  const p = wmParts[wmSel];
  if(!p){ el.innerHTML=""; return; }
  const fields = WM_TYPES[p.type].fields||[];
  if(!fields.length){ el.innerHTML = `<div class="meta">このパーツに設定項目はありません</div>`; return; }
  el.innerHTML = fields.map(f=>{
    const v = p.cfg[f.k];
    let inp;
    if(f.t==="chk") inp = `<input type="checkbox" ${v?"checked":""} onchange="wmSetCfg('${f.k}',this.checked)">`;
    else if(f.t==="num") inp = `<input type="number" value="${v}" style="width:90px;padding:4px" oninput="wmSetCfg('${f.k}',parseFloat(this.value)||0)">`;
    else if(f.t==="color") inp = `<input type="color" value="${v}" style="width:42px;height:26px;padding:0;border:none" oninput="wmSetCfg('${f.k}',this.value)">`;
    else if(f.t==="sel") inp = `<select style="padding:4px" onchange="wmSetCfg('${f.k}',this.value)">`+
      f.opts.map(o=>`<option value="${o[0]}" ${o[0]===v?"selected":""}>${o[1]}</option>`).join("")+`</select>`;
    else inp = `<input type="text" value="${esc(v)}" style="width:100%;padding:4px" oninput="wmSetCfg('${f.k}',this.value)">`;
    return `<div style="display:flex;gap:8px;align-items:center;margin:4px 0"><span class="meta" style="width:110px;flex:none">${f.label}</span>${inp}</div>`;
  }).join("");
}
function wmSetCfg(k,v){
  const p = wmParts[wmSel]; if(!p) return;
  p.cfg[k]=v; wmPreview();
}
function wmClockExpr(fmt){
  if(fmt==="date") return `d.toLocaleDateString("ja-JP",{weekday:"long",month:"long",day:"numeric"})`;
  if(fmt==="datetime") return `d.toLocaleDateString("ja-JP",{month:"numeric",day:"numeric"})+" "+d.toLocaleTimeString("ja-JP",{hour12:false})`;
  return `d.toLocaleTimeString("ja-JP",{hour12:false})`;
}
function wmBuild(){
  let html="", js="";
  wmParts.forEach((p,i)=>{
    const id="wmp"+i, c=p.cfg||{};
    const escH = s=>String(s??"").replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;").replace(/"/g,"&quot;");
    switch(p.type){
      case "text":
        html+=`<div id="${id}" style="font-size:${c.size||16}px;${c.bold?"font-weight:700;":""}color:${c.color||"#263238"};text-align:${c.align||"left"};line-height:1.3">${escH(c.text)}</div>`;
        break;
      case "clock":
        html+=`<div id="${id}" style="font-size:${c.size||26}px;font-weight:300;color:${c.color||"#263238"};font-variant-numeric:tabular-nums">--:--</div>`;
        js+=`(function(){const el=w.querySelector("#${id}");if(!el)return;const f=()=>{const d=new Date();el.textContent=${wmClockExpr(c.fmt)}};f();setInterval(f,1000);})();\n`;
        break;
      case "battery":
        html+=`<div id="${id}" style="font-size:15px">🔋 <span class="wmpv">-</span></div>`;
        js+=`(async function(){const el=w.querySelector("#${id} .wmpv");if(!el)return;const f=async()=>{try{const j=await(await api("/api/battery")).json();el.textContent=j.level>=0?j.level+"%":"-";}catch(e){}};f();setInterval(f,30000);})();\n`;
        break;
      case "system":
        html+=`<div id="${id}"></div>`;
        js+=`(async function(){const el=w.querySelector("#${id}");if(!el)return;const show=${JSON.stringify({cpu:!!c.cpu,mem:!!c.mem,temp:!!c.temp,net:!!c.net})};const f=async()=>{try{const st=await(await api("/api/stats")).json();const bt=await(await api("/api/battery")).json().catch(()=>({}));let h="";if(show.cpu)h+='<div class="w-row"><span>CPU</span><span>'+(st.cpu&&st.cpu.pct!=null?st.cpu.pct+"%":"-")+'</span></div>';if(show.mem)h+='<div class="w-row"><span>MEM</span><span>'+(st.mem&&st.mem.pct!=null?st.mem.pct+"%":"-")+'</span></div>';if(show.temp)h+='<div class="w-row"><span>TEMP</span><span>'+(st.tempC!=null?st.tempC+"°C":"-")+'</span></div>';if(show.net)h+='<div class="w-row"><span>NET</span><span>'+((st.net&&st.net.rxKBs||0)+(st.net&&st.net.txKBs||0))+" KB/s</span></div>';if(bt.level>=0)h+='<div class="w-row"><span>🔋</span><span>'+bt.level+"%</span></div>";el.innerHTML=h;}catch(e){}};f();setInterval(f,5000);})();\n`;
        break;
      case "weather":
        html+=`<div id="${id}" style="font-size:15px">🌤 読込中…</div>`;
        js+=`(async function(){const el=w.querySelector("#${id}");if(!el)return;const city=${JSON.stringify(c.city||"Tokyo")};const WMO={0:["☀️","晴れ"],1:["🌤","晴れ時々曇"],2:["⛅","曇り時々晴れ"],3:["☁️","曇り"],45:["🌫","霧"],48:["🌫","霧"],61:["🌧","雨"],63:["🌧","雨"],65:["🌧","大雨"],71:["🌨","雪"],73:["🌨","雪"],75:["❄️","大雪"],80:["🌦","にわか雨"],81:["🌧","にわか雨"],82:["⛈","豪雨"],95:["⛈","雷雨"],96:["⛈","雷雨"],99:["⛈","雷雨"]};const f=async()=>{try{const g=await(await fetch("https://geocoding-api.open-meteo.com/v1/search?name="+encodeURIComponent(city)+"&count=1&language=ja")).json();const loc=g.results&&g.results[0];if(!loc){el.textContent="都市が見つかりません";return;}const r=await(await fetch("https://api.open-meteo.com/v1/forecast?latitude="+loc.latitude+"&longitude="+loc.longitude+"&current=temperature_2m,weather_code&timezone=auto")).json();const cur=r.current||{};const ic=(WMO[cur.weather_code]||["🌡",""])[0];el.innerHTML=ic+" "+Math.round(cur.temperature_2m??0)+"°C "+((WMO[cur.weather_code]||["",""])[1]||"")+" <span style='font-size:10px;color:#78909c'>"+esc(loc.name)+"</span>";}catch(e){el.textContent="取得失敗";}};f();setInterval(f,600000);})();\n`;
        break;
      case "bar":
        {const v=Math.max(0,Math.min(100,parseFloat(c.value)||0));
        html+=`<div style="font-size:11px;color:#546e7a;margin-bottom:2px">${escH(c.label)}</div>`+
          `<div style="height:10px;background:#eceff1;border-radius:5px;overflow:hidden"><div style="width:${v}%;height:100%;background:var(--acc,#0067C0)"></div></div>`+
          `<div style="font-size:10px;color:#78909c;margin-top:1px">${v}%</div>`;}
        break;
      case "button":
        html+=`<button id="${id}" class="mini" style="width:100%;padding:6px">${escH(c.label)}</button>`;
        js+=`(function(){const el=w.querySelector("#${id}");if(!el)return;el.addEventListener("click",()=>{try{${c.action==="api"?`api(${JSON.stringify(c.target||"")}).catch(()=>{});`:`window.open(${JSON.stringify(c.target||"about:blank")},"_blank");`}}catch(e){}});})();\n`;
        break;
      case "image":
        if(c.src) html+=`<img src="${escH(c.src)}" style="max-width:100%;max-height:120px;border-radius:6px;object-fit:cover" onerror="this.style.display='none'">`;
        else html+=`<div class="meta">画像URL未設定</div>`;
        break;
      case "todo":
        html+=`<div id="${id}" style="font-size:14px">✅ <span class="wmpv">-</span></div>`;
        js+=`(async function(){const el=w.querySelector("#${id} .wmpv");if(!el)return;const f=async()=>{try{const j=await(await api("/api/todo")).json();const list=j.list||j.items||j.todos||[];const n=list.filter(t=>!(t.done||t.checked)).length;el.textContent=n+"件";}catch(e){el.textContent="-";}};f();setInterval(f,30000);})();\n`;
        break;
      case "divider":
        html+=`<hr style="border:none;border-top:1px solid #e0e0e0;margin:4px 0">`;
        break;
    }
  });
  return {html, js};
}
function wmPreview(){
  const pv = document.getElementById("wmPreview");
  if(!pv) return;
  const b = wmBuild();
  pv.innerHTML = b.html || `<div class="meta">パーツを追加してください</div>`;
  if(b.js){
    try{ new Function("w","api","T","wGet","wSet", b.js)(pv, api, T, wGet, wSet); }catch(e){}
  }
}
function wmSave(){
  const title = document.getElementById("wmTitle").value.trim();
  if(!wmParts.length){ alert(T("パーツを追加してください")); return; }
  const b = wmBuild();
  const a = customWidgets();
  if(wmId){
    const c = a.find(x=>x.id===wmId);
    if(c){ c.title=title||c.title; c.html=b.html; c.js=b.js; c.maker=true; c.parts=JSON.parse(JSON.stringify(wmParts)); }
  }else{
    a.push({id:Date.now().toString(36), title:title||"Widget", html:b.html, js:b.js, maker:true, parts:JSON.parse(JSON.stringify(wmParts))});
  }
  saveCustomWidgets(a);
  toast(T("保存"), T("保存しました"));
  closeWidgetMaker();
}
function wmDelete(){
  if(!wmId || !confirm(T("削除しますか？"))) return;
  saveCustomWidgets(customWidgets().filter(c=>c.id!==wmId));
  closeWidgetMaker();
}
// メーカー製ウィジェットはメーカーで、コード製はコードエディタで開く
const _editCustomWidget = editCustomWidget;
editCustomWidget = function(id){
  const c = customWidgets().find(x=>x.id===id);
  if(c && c.maker) openWidgetMaker(id); else openCwEditor(id);
};

// ===== v2.9: 画像一括加工 / 重複検出 / 容量 / TOTP / サイネージ / 地震アクション / GPS =====

/* --- 画像一括変換ダイアログは convertSelected/doConvert を参照 --- */

/* --- 重複ファイル検出 --- */
let DUPE_ITEMS = [];
function openDupes(){
  openWin("winDupes");
  const inp = document.getElementById("dupeDir");
  if(inp && !inp.value) inp.value = currentPath || ".";
  document.getElementById("dupeList").innerHTML = "";
  document.getElementById("dupeSummary").textContent = "";
}
async function scanDupes(){
  const dir = document.getElementById("dupeDir").value.trim() || ".";
  const btn = document.getElementById("dupeScanBtn");
  btn.disabled = true; btn.textContent = T("スキャン中...");
  document.getElementById("dupeSummary").textContent = T("スキャン中...（大きいフォルダは時間がかかります）");
  document.getElementById("dupeList").innerHTML = "";
  try{
    const r = await api("/api/dupes",{method:"POST",headers:{"Content-Type":"application/json"},
      body:JSON.stringify({path:dir, minSize: document.getElementById("dupeMin").checked ? 1024 : 0})});
    const j = await r.json().catch(()=>({}));
    if(!r.ok){ document.getElementById("dupeSummary").textContent = j.error||T("失敗しました"); return; }
    DUPE_ITEMS = j.items||[];
    const wasted = DUPE_ITEMS.reduce((s,g)=>s+(g.wasted||0),0);
    document.getElementById("dupeSummary").textContent =
      `${T("スキャン")}: ${j.scanned}${T("件")} / ${T("重複グループ")}: ${j.groups}${T("件")} / `+
      `${T("重複ファイル")}: ${j.dupFiles}${T("件")} / ${T("削減可能")}: ${fmtSize(wasted)}`;
    document.getElementById("dupeList").innerHTML = DUPE_ITEMS.map((g,gi)=>{
      const files = (g.files||[]).map((f,fi)=>{
        const newest = fi===0;
        return `<div style="display:flex;gap:6px;align-items:center;padding:2px 0;${newest?"":"opacity:.75"}">`+
          `<span class="meta" style="width:110px">${fmtSize(f.size)}</span>`+
          `<span style="flex:1;word-break:break-all">${newest?"🕒 ":""}${esc(f.path||f.name)}</span>`+
          `<span class="meta">${esc(fmtTime(f.mtime))}</span></div>`;
      }).join("");
      return `<div style="border:1px solid #e0e0e0;border-radius:6px;padding:6px 8px;margin-bottom:8px">`+
        `<div style="display:flex;gap:8px;align-items:center;margin-bottom:4px">`+
        `<b>${T("サイズ")} ${fmtSize(g.size)} × ${(g.files||[]).length}${T("個")}</b>`+
        `<span class="meta">${T("削減可能")}: ${fmtSize(g.wasted)}</span>`+
        `<button class="mini danger" style="margin-left:auto" onclick="delDupGroup(${gi})">${T("重複を削除（最新を残す）")}</button></div>`+
        files+`</div>`;
    }).join("") || `<div class="meta">${T("重複ファイルはありません")}</div>`;
  }catch(e){
    document.getElementById("dupeSummary").textContent = T("失敗")+": "+e.message;
  }finally{
    btn.disabled = false; btn.textContent = T("スキャン");
  }
}
async function delDupGroup(gi){
  const g = DUPE_ITEMS[gi];
  if(!g) return;
  const dups = (g.files||[]).slice(1); // 先頭=最新を残す
  if(!dups.length) return;
  if(!confirm(`${T("重複を削除しますか？")}\n${dups.length}${T("件をゴミ箱へ移動")}`)) return;
  let ok=0, ng=0;
  for(const f of dups){
    try{
      const r = await api("/api/delete?path="+encodeURIComponent(f.path||f.name),{method:"POST"});
      if(r.ok) ok++; else ng++;
    }catch(e){ ng++; }
  }
  toast(T("重複削除"), `${ok}${T("件削除")}${ng?`（${T("失敗")} ${ng}）`:""}`);
  scanDupes();
}

/* --- 共有フォルダ容量グラフ --- */
async function showCapacity(){
  document.getElementById("capDlg").style.display = "flex";
  document.getElementById("capList").innerHTML = `<div class="meta">${T("読込中...")}</div>`;
  try{
    const j = await (await api("/api/folders")).json();
    const folders = (j.folders||[]).filter(f=>f.size>0 || f.total>0);
    const totalUsed = folders.reduce((s,f)=>s+Math.max(0,f.total-f.free),0);
    const totalFree = folders.reduce((s,f)=>s+f.free,0);
    // 円グラフ: 使用/空き + 各フォルダ使用量を積み上げ
    const cv = document.getElementById("capCanvas");
    const ctx2 = cv.getContext("2d");
    const cx=180, cy=180, R=150;
    ctx2.clearRect(0,0,360,360);
    if(!folders.length){ ctx2.fillStyle="#999"; ctx2.font="14px sans-serif"; ctx2.textAlign="center"; ctx2.fillText(T("データなし"),180,185); }
    const colors = ["#42a5f5","#66bb6a","#ffa726","#ab47bc","#ef5350","#26c6da","#8d6e63","#78909c"];
    let ang = -Math.PI/2;
    const items = folders.map((f,i)=>{
      const used = Math.max(0,(f.total||0)-(f.free||0));
      return {f, used, color: colors[i%colors.length]};
    }).filter(x=>x.used>0 || x.f.size>0);
    const sum = items.reduce((s,x)=>s+x.used,0);
    items.forEach((x,i)=>{
      const frac = sum>0 ? x.used/sum : 0;
      const a2 = ang + frac*Math.PI*2;
      ctx2.beginPath(); ctx2.moveTo(cx,cy);
      ctx2.arc(cx,cy,R,ang,a2); ctx2.closePath();
      ctx2.fillStyle = x.color; ctx2.fill();
      ctx2.strokeStyle="#fff"; ctx2.stroke();
      // ラベル
      if(frac>0.06){
        const mid=(ang+a2)/2;
        ctx2.fillStyle="#fff"; ctx2.font="bold 11px sans-serif"; ctx2.textAlign="center";
        ctx2.fillText(Math.round(frac*100)+"%", cx+Math.cos(mid)*R*0.62, cy+Math.sin(mid)*R*0.62+4);
      }
      ang=a2;
    });
    ctx2.beginPath(); ctx2.arc(cx,cy,R*0.55,0,Math.PI*2); ctx2.fillStyle="#fff"; ctx2.fill();
    ctx2.fillStyle="#37474f"; ctx2.font="bold 13px sans-serif"; ctx2.textAlign="center";
    ctx2.fillText(T("使用容量"), cx, cy-8);
    ctx2.font="bold 15px sans-serif";
    ctx2.fillText(fmtSize(sum), cx, cy+14);
    document.getElementById("capList").innerHTML = items.map(x=>{
      const f=x.f;
      return `<div style="display:flex;gap:6px;align-items:center;margin:4px 0">`+
        `<span style="width:12px;height:12px;border-radius:3px;background:${x.color};display:inline-block"></span>`+
        `<b style="flex:1;word-break:break-all">${esc(f.name||f.path)}</b>`+
        `<span class="meta">${fmtSize(x.used)} / ${fmtSize(f.total||0)}</span>`+
        `<span class="meta">${fmtSize(f.free||0)}${T("空き")}</span></div>`;
    }).join("") +
    `<div class="meta" style="margin-top:6px;border-top:1px solid #eee;padding-top:4px">`+
    `${T("合計")}: ${fmtSize(totalUsed)}${T("使用")} / ${fmtSize(totalFree)}${T("空き")}</div>`;
  }catch(e){
    document.getElementById("capList").innerHTML = `<div class="meta">${T("失敗")}: ${e.message}</div>`;
  }
}

/* --- TOTP 2FA --- */
async function loadTotp(){
  try{
    const j = await (await api("/api/totp")).json();
    document.getElementById("totpState").textContent = j.enabled
      ? T("状態: 有効（ログイン時に6桁コードが必要）")
      : T("状態: 無効");
    document.getElementById("totpSetup").style.display = j.enabled ? "none" : "block";
    document.getElementById("totpOff").style.display = j.enabled ? "block" : "none";
    document.getElementById("totpCreds").style.display = j.secret ? "block" : "none";
    if(!j.enabled && j.secret){
      document.getElementById("totpSecret").textContent = j.secret;
      document.getElementById("totpQr").src = "/api/qrcode.png?what=custom&data="+encodeURIComponent(j.uri||"");
    }
  }catch(e){ document.getElementById("totpState").textContent = T("取得失敗"); }
}
async function totpSetup(){
  const r = await api("/api/totp",{method:"POST",headers:{"Content-Type":"application/json"},body:'{"action":"setup"}'});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("失敗しました")); return; }
  document.getElementById("totpCreds").style.display = "block";
  document.getElementById("totpSecret").textContent = j.secret;
  document.getElementById("totpQr").src = "/api/qrcode.png?what=custom&data="+encodeURIComponent(j.uri||"");
  document.getElementById("totpCode").focus();
}
async function totpEnable(){
  const code = document.getElementById("totpCode").value.trim();
  if(!/^\d{6}$/.test(code)){ alert(T("6桁のコードを入力してください")); return; }
  const r = await api("/api/totp",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({action:"enable",code:code})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("失敗しました")); return; }
  toast(T("2段階認証"), T("有効化しました"));
  loadTotp();
}
async function totpDisable(){
  const code = document.getElementById("totpOffCode").value.trim();
  if(!/^\d{6}$/.test(code)){ alert(T("6桁のコードを入力してください")); return; }
  const r = await api("/api/totp",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({action:"disable",code:code})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("失敗しました")); return; }
  toast(T("2段階認証"), T("無効化しました"));
  loadTotp();
}

/* --- 地震アラート / 自動アクション設定 --- */
async function saveQuakeAuto(){
  const lvl = parseInt(document.getElementById("quakeAlertLvl").value)||0;
  const backup = document.getElementById("quakeAutoBackup").checked;
  await api("/api/quake",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({alertLvl:lvl, autoBackup:backup})});
  window.__quakeAlertLvl = lvl;
  toast(T("保存"), T("保存しました"));
}
function quakeIntensityNum(maxi){
  const d = String(maxi||"").match(/\d/);
  return d ? parseInt(d[0]) : 0;
}
function quakeAlertCheck(q){
  const lvl = window.__quakeAlertLvl||0;
  if(lvl<=0 || !q || !q.maxi) return;
  const src = q.src||"";
  if(src==="backfill"||src==="catchup") return;
  if(quakeIntensityNum(q.maxi) < lvl) return;
  const el = document.getElementById("quakeAlert");
  document.getElementById("qaBody").innerHTML =
    `<div style="font-size:.55em;color:#ffcccc">${T("震度")}${esc(String(q.maxi))} — ${esc(q.ttl||T("地震情報"))}</div>`+
    `<div>${esc(q.anm||"")}${q.mag?" M"+esc(String(q.mag)):""}</div>`+
    (q.at?`<div style="font-size:.6em;margin-top:10px">${esc(fmtQakeTime(q.at))}</div>`:"");
  el.style.display = "block";
  clearTimeout(window.__qaTimer);
  window.__qaTimer = setTimeout(()=>{ el.style.display="none"; }, 120000);
}

/* --- GPS 現在地マップ --- */
async function locateMe(){
  if(!qkMapOn) await toggleQuakeMap();
  toast(T("現在地"), T("取得中..."));
  try{
    const r = await api("/api/location");
    const j = await r.json().catch(()=>({}));
    if(!j.ok){
      alert(j.error==="location permission denied"
        ? T("位置情報の権限がありません。アプリの権限設定で位置情報を許可してください")
        : T("現在地を取得できませんでした（GPS未測位の可能性）"));
      return;
    }
    if(!window.L || !qkMapObj){ toast(T("現在地"), T("地図がまだ準備できていません")); return; }
    if(window.__meMarker){ try{ qkMapObj.removeLayer(window.__meMarker); }catch(e){} }
    const acc = j.acc||50;
    window.__meMarker = L.circleMarker([j.lat,j.lon],{
      radius: Math.max(8, Math.min(30, acc/10)),
      color:"#1e88e5", weight:3, fillColor:"#64b5f6", fillOpacity:.4
    }).addTo(qkMapObj).bindPopup(
      `<b>${T("現在地")}</b><br>${j.lat.toFixed(5)}, ${j.lon.toFixed(5)}<br>`+
      `${T("精度")}: ±${Math.round(acc)}m<br>${j.provider||""} ${j.ageSec!=null?("("+j.ageSec+"s)"):""}`);
    qkMapObj.setView([j.lat,j.lon], 14);
    toast(T("現在地"), `${j.lat.toFixed(4)}, ${j.lon.toFixed(4)} (${Math.round(acc)}m)`);
  }catch(e){ alert(T("取得失敗")+": "+e.message); }
}

/* --- デジタルサイネージ --- */
const SG_KEY="sgCfg";
let sgTimer=null, sgIdx=0, sgSlides=[], sgWeatherTxt="";
function sgCfg(){
  try{ return JSON.parse(localStorage.getItem(SG_KEY))||{}; }catch(e){ return {}; }
}
function sgLoadForm(){
  const c = sgCfg();
  const p=document.getElementById("sgPath"); if(p) p.value=c.path||"";
  const ci=document.getElementById("sgCity"); if(ci) ci.value=c.city||"";
  const it=document.getElementById("sgInterval"); if(it) it.value=c.interval||15;
  const tx=document.getElementById("sgTexts"); if(tx) tx.value=(c.texts||[]).join("\n");
}
function sgSave(){
  const c = {
    path: document.getElementById("sgPath").value.trim(),
    city: document.getElementById("sgCity").value.trim(),
    interval: Math.max(5, Math.min(600, parseInt(document.getElementById("sgInterval").value)||15)),
    texts: document.getElementById("sgTexts").value.split("\n").map(s=>s.trim()).filter(Boolean).slice(0,50)
  };
  localStorage.setItem(SG_KEY, JSON.stringify(c));
  toast(T("保存"), T("保存しました"));
}
async function sgLoadSlides(){
  const c = sgCfg();
  sgSlides = [];
  // 画像スライド
  try{
    const dir = c.path || ".";
    const j = await (await api("/api/files?path="+encodeURIComponent(dir))).json();
    const exts = /\.(jpe?g|png|webp|gif|bmp)$/i;
    (j.entries||[]).filter(e=>!e.dir && exts.test(e.name))
      .forEach(e=>sgSlides.push({type:"img", path:e.path}));
  }catch(e){}
  // テキストスライド
  (c.texts||[]).forEach(t=>sgSlides.push({type:"text", text:t}));
  // 時計スライド
  sgSlides.push({type:"clock"});
  // 天気スライド
  if(c.city) sgSlides.push({type:"weather", city:c.city});
  if(!sgSlides.length) sgSlides.push({type:"clock"});
}
function sgShow(i){
  sgIdx = (i+sgSlides.length)%sgSlides.length;
  const s = sgSlides[sgIdx];
  const box = document.getElementById("sgSlide");
  if(s.type==="img"){
    box.innerHTML = `<img src="/api/file?path=${encodeURIComponent(s.path)}&inline=1" style="max-width:96vw;max-height:88vh;object-fit:contain">`;
  }else if(s.type==="text"){
    box.innerHTML = `<div style="font-size:clamp(30px,6vw,90px);font-weight:700;text-align:center;white-space:pre-wrap">${esc(s.text)}</div>`;
  }else if(s.type==="clock"){
    box.innerHTML = `<div id="sgBigClock" style="font-size:clamp(80px,18vw,260px);font-weight:800;font-variant-numeric:tabular-nums"></div>`+
      `<div style="font-size:clamp(20px,3vw,40px);opacity:.85" id="sgBigDate"></div>`;
  }else if(s.type==="weather"){
    box.innerHTML = `<div id="sgWx" style="font-size:clamp(40px,8vw,120px);font-weight:700">読込中...</div>`;
    sgFetchWeather(s.city);
  }
  sgTickClock();
}
function sgTickClock(){
  const lang = I18N_LOCALE[curLang()]||"ja-JP";
  const c = document.getElementById("sgBigClock");
  if(c) c.textContent = new Date().toLocaleTimeString(lang,{hour12:false});
  const d = document.getElementById("sgBigDate");
  if(d) d.textContent = new Date().toLocaleDateString(lang,{weekday:"long",year:"numeric",month:"long",day:"numeric"});
  const sc = document.getElementById("sgClock");
  if(sc) sc.textContent = new Date().toLocaleTimeString([], {hour12:false});
}
async function sgFetchWeather(city){
  const el = document.getElementById("sgWx");
  if(!el) return;
  try{
    const g = await (await fetch("https://geocoding-api.open-meteo.com/v1/search?name="+encodeURIComponent(city)+"&count=1&language=ja")).json();
    const loc = g.results&&g.results[0];
    if(!loc){ el.textContent = T("都市が見つかりません"); return; }
    const f = await (await fetch(`https://api.open-meteo.com/v1/forecast?latitude=${loc.latitude}&longitude=${loc.longitude}&current=temperature_2m,weather_code&timezone=auto`)).json();
    const cur = f.current||{};
    const ic = (WMO[cur.weather_code]||["🌡",""])[0];
    sgWeatherTxt = `${ic} ${Math.round(cur.temperature_2m??0)}°C ${((WMO[cur.weather_code]||["",""])[1]||"")} — ${loc.name}`;
    el.innerHTML = `${ic}<br><span style="font-size:.5em">${Math.round(cur.temperature_2m??0)}°C ${esc(loc.name)}</span>`;
    const sw = document.getElementById("sgWeather");
    if(sw) sw.textContent = sgWeatherTxt;
  }catch(e){ el.textContent = T("取得失敗"); }
}
async function startSignage(){
  await sgLoadSlides();
  document.getElementById("signage").style.display = "block";
  const iv = (sgCfg().interval||15)*1000;
  sgShow(0);
  sgTimer = setInterval(()=>sgShow(sgIdx+1), iv);
  sgWeatherTimer = setInterval(()=>{ if(sgSlides[sgIdx]&&sgSlides[sgIdx].type==="weather") sgFetchWeather(sgSlides[sgIdx].city); }, 600000);
  toast(T("サイネージ"), T("開始しました"));
}
function stopSignage(){
  clearInterval(sgTimer); clearInterval(sgWeatherTimer); sgTimer=null; sgWeatherTimer=null;
  document.getElementById("signage").style.display = "none";
}
function toggleSignage(){
  if(document.getElementById("signage").style.display==="block") stopSignage();
  else startSignage();
}
let sgWeatherTimer=null;

// ESCでサイネージ/警告を閉じる
document.addEventListener("keydown", e=>{
  if(e.key==="Escape"){
    if(document.getElementById("signage").style.display==="block"){ stopSignage(); e.preventDefault(); }
    else if(document.getElementById("quakeAlert").style.display==="block"){
      document.getElementById("quakeAlert").style.display="none"; e.preventDefault();
    }
  }
});

// 地震ウィンドウを開いている間は30秒毎に自動更新
setInterval(()=>{
  if(document.getElementById("winQuake")?.classList.contains("open")) loadQuake();
}, 30000);
// 初回描画（カスタムウィジェット含む）
try{ renderWidgets(); }catch(e){}
