
let currentPath = "";
let editingPath = "";
const TEXT_EXT = ["txt","html","htm","json","md","js","css","xml","csv","log","sh","py","kt","java","c","cpp","h"];

function esc(s){return (s||"").replace(/[&<>"]/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}[c]));}
function fmtSize(n){ if(n<1024)return n+" B"; if(n<1048576)return (n/1024).toFixed(0)+" KB";
  if(n<1073741824)return (n/1048576).toFixed(1)+" MB"; return (n/1073741824).toFixed(1)+" GB"; }
function fmtTime(t){ return new Date(t).toLocaleString(); }

/* ===== offline queue (POST失敗時にlocalStorageへ退避→復帰時に再送) ===== */
const OFFLINE_PATHS = ["/api/input","/api/clipboard","/api/clip"];
const OFF_Q_KEY = "offlineQueue";
function offQueue(){ try{ return JSON.parse(localStorage.getItem(OFF_Q_KEY))||[]; }catch(e){ return []; } }
function offQueuePush(path, opts){
  const q = offQueue();
  if(q.length >= 50) q.shift();
  q.push({path:path, body:opts && opts.body ? String(opts.body) : "", t:Date.now()});
  try{ localStorage.setItem(OFF_Q_KEY, JSON.stringify(q)); }catch(e){}
  toast(T("オフライン"), T("送信をキューに保存しました")+"（" + q.length + "件）");
}
async function offQueueFlush(){
  const q = offQueue();
  if(!q.length) return;
  let sent = 0;
  while(q.length){
    const it = q[0];
    try{
      const r = await fetch(it.path, {method:"POST",
        headers:{"Content-Type":"application/json"}, body:it.body||"{}"});
      if(!r.ok && r.status >= 500) break; // サーバーエラーは後で再試行
      q.shift(); sent++;
    }catch(e){ break; } // まだオフライン
  }
  try{ localStorage.setItem(OFF_Q_KEY, JSON.stringify(q)); }catch(e){}
  if(sent>0) toast(T("オンライン復帰"), sent + T("件のキューを送信しました"));
  if(q.length) setTimeout(offQueueFlush, 30000);
}
window.addEventListener("online", ()=>setTimeout(offQueueFlush, 1000));
setInterval(()=>{ if(navigator.onLine===false) return; offQueueFlush(); }, 60000);
async function api(path, opts){
  try{ return await fetch(path, opts); }
  catch(e){
    if(opts && opts.method==="POST" && OFFLINE_PATHS.some(p=>path.startsWith(p))){
      offQueuePush(path, opts);
      return new Response('{"queued":true}',{status:202,headers:{"Content-Type":"application/json"}});
    }
    throw e;
  }
}
/* クリップボード書き込み（HTTP/LAN環境では navigator.clipboard が使えないためexecCommandにフォールバック） */
function copyText(t){
  t = String(t ?? "");
  if(navigator.clipboard && navigator.clipboard.writeText){
    navigator.clipboard.writeText(t).catch(()=>copyTextFallback(t));
    return;
  }
  copyTextFallback(t);
}
function copyTextFallback(t){
  try{
    const ta = document.createElement("textarea");
    ta.value = t;
    ta.style.cssText = "position:fixed;top:0;left:0;opacity:0;pointer-events:none";
    document.body.appendChild(ta);
    ta.focus(); ta.select();
    document.execCommand("copy");
    ta.remove();
  }catch(e){}
}

/* ===== window manager ===== */
let zTop = 10;
function openWin(id){
  const it = SM_ITEMS.find(x=>x[2].indexOf("'"+id+"'")>=0);
  if(it) noteRecent(it[1], it[2], it[0]);
  const w = document.getElementById(id);
  w.classList.add("open");
  w.style.zIndex = ++zTop;
  syncTaskbar();
  if(id === "winTerm") setTimeout(()=>document.getElementById("termIn").focus(),50);
}
function closeWin(id){
  document.getElementById(id).classList.remove("open");
  document.getElementById(id).classList.remove("max");
  syncTaskbar();
}
function toggleWin(id){
  const w = document.getElementById(id);
  if(w.classList.contains("open")) closeWin(id); else openWin(id);
}
function toggleMax(id){
  document.getElementById(id).classList.toggle("max");
}
function syncTaskbar(){
  document.getElementById("tbTerm").classList.toggle("active",
    document.getElementById("winTerm").classList.contains("open"));
}
// drag
document.querySelectorAll(".titlebar").forEach(tb=>{
  tb.addEventListener("mousedown", e=>{
    if(e.target.classList.contains("wbtn")) return;
    const w = tb.parentElement;
    w.style.zIndex = ++zTop;
    const r = w.getBoundingClientRect();
    const dx = e.clientX - r.left, dy = e.clientY - r.top;
    function mv(ev){
      let x = ev.clientX - dx, y = ev.clientY - dy;
      x = Math.max(-r.width+80, Math.min(x, innerWidth-60));
      y = Math.max(0, Math.min(y, innerHeight-100));
      w.classList.remove("max");
      w.style.left = x+"px"; w.style.top = y+"px";
    }
    function up(){ document.removeEventListener("mousemove",mv); document.removeEventListener("mouseup",up); }
    document.addEventListener("mousemove",mv);
    document.addEventListener("mouseup",up);
    e.preventDefault();
  });
  tb.addEventListener("dblclick", e=>{
    if(!e.target.classList.contains("wbtn")) toggleMax(tb.parentElement.id);
  });
  tb.addEventListener("contextmenu", e=>{
    if(e.target.classList.contains("wbtn")) return;
    e.preventDefault();
    const id = tb.parentElement.id;
    const w = document.getElementById(id);
    const maxed = w && w.classList.contains("max");
    showCtx(e.clientX, e.clientY, [
      {label: maxed ? "元に戻す" : "最大化", fn:()=>toggleMax(id)},
      "-",
      {label:"閉じる", danger:true, fn:()=>closeWin(id)},
    ]);
  });
});
// focus raise
document.querySelectorAll(".win").forEach(w=>{
  w.addEventListener("mousedown", ()=>{ w.style.zIndex = ++zTop; });
});

/* window resize (右下ハンドル) */
document.querySelectorAll(".win").forEach(w=>{
  const rz = document.createElement("div");
  rz.className = "rz";
  w.appendChild(rz);
  rz.addEventListener("pointerdown", e=>{
    if(w.classList.contains("max")) return;
    e.preventDefault(); e.stopPropagation();
    const r = w.getBoundingClientRect();
    const sx = e.clientX, sy = e.clientY, sw = r.width, sh = r.height;
    function mv(ev){
      w.style.width  = Math.max(280, sw + ev.clientX - sx) + "px";
      w.style.height = Math.max(160, sh + ev.clientY - sy) + "px";
    }
    function up(){
      document.removeEventListener("pointermove", mv);
      document.removeEventListener("pointerup", up);
    }
    document.addEventListener("pointermove", mv);
    document.addEventListener("pointerup", up);
  });
});

/* ===== files ===== */
let curDirAbs = "";
let fileEntries = [];
let curParent = null;
let sortKey = "name", sortAsc = true;
function sortFiles(key){
  if(sortKey === key) sortAsc = !sortAsc; else { sortKey = key; sortAsc = true; }
  ["name","size","mtime","type"].forEach(k=>{
    const el = document.getElementById("sInd-"+k);
    if(el) el.textContent = k===sortKey ? (sortAsc?"▲":"▼") : "";
  });
  renderFileRows();
}
function fileExt(n){ const i=(n||"").lastIndexOf("."); return i>0?(n||"").slice(i+1).toLowerCase():""; }
function sortedEntries(){
  const mul = sortAsc ? 1 : -1;
  return fileEntries.slice().sort((a,b)=>{
    if(a.dir !== b.dir) return a.dir ? -1 : 1;
    let va, vb;
    if(sortKey==="size"){ va=a.size||0; vb=b.size||0; }
    else if(sortKey==="mtime"){ va=a.mtime||0; vb=b.mtime||0; }
    else if(sortKey==="type"){ va=fileExt(a.name); vb=fileExt(b.name); }
    else { va=(a.name||"").toLowerCase(); vb=(b.name||"").toLowerCase(); }
    return (va<vb?-1:va>vb?1:0)*mul;
  });
}
async function loadFiles(path){
  currentPath = path;
  loadFolders();
  const r = await api("/api/files?path="+encodeURIComponent(path));
  const data = await r.json();
  curDirAbs = data.dir || ("/sdcard/" + (path||""));
  curParent = data.parent || null;
  renderAddr();
  renderNav();
  fileEntries = data.entries || [];
  renderFileRows();
  updSel();
}
/* Win11風アドレスバー（パンくず） */
function renderAddr(){
  const bar = document.getElementById("addrBar");
  if(!bar) return;
  const parts = (curDirAbs||"").split("/").filter(Boolean);
  let acc = "";
  const crumbs = [`<span class="fe-crumb" data-p="">🖥 内部ストレージ</span>`];
  parts.forEach((p,i)=>{
    acc += "/" + p;
    const last = i === parts.length-1;
    crumbs.push(`<span class="fe-crumb-sep">›</span>`+
      `<span class="fe-crumb${last?"":""}" data-p="${esc(acc)}"${last?' style="font-weight:600;cursor:default"':""}>${esc(p)}</span>`);
  });
  bar.innerHTML = crumbs.join("") +
    `<button class="fe-addr-copy" title="パスをコピー" onclick="event.stopPropagation();copyPath()">📋</button>`;
  bar.querySelectorAll(".fe-crumb[data-p]").forEach(el=>{
    el.onclick = ()=>{ const p = el.dataset.p; loadFiles(p === "" ? "" : p); };
  });
}
/* Win11風ナビゲーションウィンドウ */
const FAV_KEY = "favFolders";
function favFolders(){ try{ return JSON.parse(localStorage.getItem(FAV_KEY))||[]; }catch(e){ return []; } }
function favHas(path){ return favFolders().some(f=>f.path===path); }
function favToggle(path,name){
  let f = favFolders();
  const i = f.findIndex(x=>x.path===path);
  if(i>=0) f.splice(i,1); else f.push({path:path, name:(name||path).slice(0,40)});
  try{ localStorage.setItem(FAV_KEY, JSON.stringify(f.slice(0,30))); }catch(e){}
  renderNav();
}
async function renderNav(){
  const nav = document.getElementById("feNav");
  if(!nav) return;
  const item = (ico,label,path)=>{
    const on = (curDirAbs||"") === (path==="" ? "/sdcard" : path) ||
               (path!=="" && (curDirAbs||"").startsWith(path+"/"));
    return `<div class="fe-nav-item${on?" on":""}" data-p="${esc(path)}">`+
      `<span class="fe-ico">${ico}</span>${esc(label)}</div>`;
  };
  let html = `<div class="fe-nav-sec">${T("クイック アクセス")}</div>`;
  if(ME) html += item("👤",T("自分のフォルダー"),"/sdcard/users/"+ME);
  html += item("⬇",T("ダウンロード"),"/sdcard/Download");
  const favs = favFolders();
  if(favs.length){
    html += favs.map(f=>
      `<div class="fe-nav-item" data-p="${esc(f.path)}" title="${esc(f.path)}">`+
      `<span class="fe-ico">⭐</span>${esc(f.name||f.path)}</div>`
    ).join("");
  }
  html += `<div class="fe-nav-item" data-p=".trash"><span class="fe-ico">🗑</span>${T("ゴミ箱")}</div>`;
  html += `<div class="fe-nav-item" data-act="emptytrash"><span class="fe-ico">🧹</span>${T("ゴミ箱を空にする")}</div>`;
  html += `<div class="fe-nav-sec">${T("この PC")}</div>`;
  html += item("💽",T("内部ストレージ"),"");
  try{
    const j = await (await api("/api/folders")).json();
    html += `<div class="fe-nav-sec">${T("共有フォルダー")}</div>`;
    html += (j.folders||[]).map(f=>
      `<div class="fe-nav-item" data-p="${esc(f.path)}" data-share="1" title="${esc(f.path)}">`+
      `<span class="fe-ico">${f.usb?"🔌":"📁"}</span>`+
      `<span>${esc((f.usb?"USB ":"")+(f.name||f.path))}`+
      (f.size?`<br><span class="meta" style="font-size:10px;padding-left:22px">${fmtSize(f.size)}</span>`:"")+
      `</span></div>`
    ).join("");
    html += `<div class="fe-nav-item" data-act="addshare"><span class="fe-ico">＋</span>${T("共有フォルダーを追加")}</div>`;
  }catch(e){}
  nav.innerHTML = html;
  nav.querySelectorAll(".fe-nav-item[data-p]").forEach(el=>{
    el.onclick = ()=>loadFiles(el.dataset.p);
  });
  nav.querySelectorAll(".fe-nav-item[data-share]").forEach(el=>{
    el.oncontextmenu = e=>{
      e.preventDefault();
      showCtx(e.clientX, e.clientY, [
        {label:"開く", fn:()=>loadFiles(el.dataset.p)},
        {label: favHas(el.dataset.p) ? "⭐ ピン留めを解除" : "⭐ よく使うに追加",
         fn:()=>favToggle(el.dataset.p, el.dataset.p.split("/").pop())},
        {label:"パスをコピー", fn:()=>{ copyText(el.dataset.p); }},
        "-",
        {label:"共有を解除", danger:true, fn:()=>removeShare(el.dataset.p)},
      ]);
    };
  });
  nav.querySelector('[data-act="addshare"]')?.addEventListener("click", addSharePrompt);
  nav.querySelector('[data-act="emptytrash"]')?.addEventListener("click", emptyTrash);
}
/* ===== explorer view toggle ===== */
const FE_VIEW_KEY = "tbl_fe_view";
let feView = "details";
try{ feView = localStorage.getItem(FE_VIEW_KEY) || "details"; }catch(e){}
const IMG_EXTS = ["jpg","jpeg","png","gif","webp","bmp","avif","svg"];
const VID_EXTS = ["mp4","webm","mkv","mov","avi","3gp"];
const AUD_EXTS = ["mp3","wav","ogg","m4a","aac","flac","opus"];
let previewPath = "", previewName2 = "";
function isImgExt(n){ const e=(n||"").split(".").pop().toLowerCase(); return IMG_EXTS.includes(e); }
function toggleFeView(){
  feView = feView === "details" ? "tiles" : "details";
  try{ localStorage.setItem(FE_VIEW_KEY, feView); }catch(e){}
  applyFeView();
}
function applyFeView(){
  const tiles = feView === "tiles";
  document.getElementById("feListWrap").style.display = tiles ? "none" : "";
  document.getElementById("tileView").style.display = tiles ? "grid" : "none";
  const b = document.getElementById("feViewBtn");
  if(b) b.innerHTML = `<span class="fe-ico">${tiles?"☰":"▦"}</span>${tiles?T("詳細表示"):T("タイル表示")}`;
  renderFileRows();
}
function renderTiles(){
  const box = document.getElementById("tileView");
  box.innerHTML = "";
  const entries = sortedEntries();
  entries.forEach((e,idx)=>{
    const ext = e.name.includes(".") ? e.name.split(".").pop().toLowerCase() : "";
    let thumb;
    if(!e.dir && isImgExt(e.name)){
      thumb = `<img loading="lazy" src="/api/thumb?path=${encodeURIComponent(e.path)}&size=256" alt="">`;
    }else{
      const ico = e.dir ? "📁" : (VID_EXTS.includes(ext) ? "🎬" : "📄");
      thumb = ico;
    }
    const t = document.createElement("div");
    t.className = "tile";
    t.innerHTML =
      `<span class="t-sel"><input type="checkbox" class="selc" data-idx="${idx}" value="${esc(e.apath)}"></span>`+
      `<div class="t-img">${thumb}</div>`+
      `<div class="t-name">${esc(e.name)}${e.dir?"/":""}</div>`+
      `<div class="t-size">${e.dir?"":fmtSize(e.size)}</div>`;
    t.onclick = ev=>{
      const cbx = ev.target.classList.contains("selc") ? ev.target : null;
      if(cbx){ if(ev.shiftKey) feShiftSel(+cbx.dataset.idx); else updSel(); return; }
      if(e.dir) loadFiles(e.path);
      else previewFile(e.path, e.name);
    };
    const _cb = t.querySelector(".selc");
    if(typeof feSelHas === "function" && feSelHas(e.apath)) _cb.checked = true;
    t.oncontextmenu = ev=>{ ev.preventDefault(); fileCtx(entries[idx], ev.clientX, ev.clientY); };
    bindLongPress(t,(x,y)=>fileCtx(entries[idx],x,y));
    box.appendChild(t);
  });
  if(!entries.length) box.innerHTML = `<div class="meta" style="padding:20px">${T("項目がありません")}</div>`;
}
/* ===== iOS Files-style list (smartphone) ===== */
function renderIosList(){
  const box = document.getElementById("iosList");
  box.innerHTML = "";
  const entries = sortedEntries();
  document.getElementById("feCount").textContent =
    fileEntries.filter(e=>e.dir).length + T("個のフォルダー、") +
    fileEntries.filter(e=>!e.dir).length + T("個のファイル");
  if(!entries.length){
    box.innerHTML = `<div class="meta" style="padding:30px;text-align:center">${T("項目がありません")}</div>`;
    return;
  }
  entries.forEach((e,idx)=>{
    const ext = e.name.includes(".") ? e.name.split(".").pop().toLowerCase() : "";
    let ico;
    if(e.dir) ico = `<span class="io-ico">📁</span>`;
    else if(isImgExt(e.name))
      ico = `<span class="io-ico"><img loading="lazy" src="/api/thumb?path=${encodeURIComponent(e.path)}&size=128" alt="" onerror="this.parentElement.textContent='📄'"></span>`;
    else ico = `<span class="io-ico">${VID_EXTS.includes(ext)?"🎬":AUD_EXTS.includes(ext)?"🎵":"📄"}</span>`;
    const row = document.createElement("div");
    row.className = "io-row";
    row.innerHTML =
      `<span class="io-ck"></span>`+ico+
      `<span class="io-txt"><div class="io-name">${esc(e.name)}${e.dir?"/":""}</div>`+
      `<div class="io-meta">${e.dir?T("フォルダー"):(fmtSize(e.size)+" · "+fmtTime(e.mtime))}</div></span>`+
      `<span class="io-chev">›</span>`+
      `<input type="checkbox" class="selc" data-idx="${idx}" style="display:none" value="${esc(e.apath)}">`;
    const cb = row.querySelector(".selc"), ck = row.querySelector(".io-ck");
    if(typeof feSelHas === "function" && feSelHas(e.apath)) cb.checked = true;
    function syncSel(){ row.classList.toggle("sel", cb.checked); ck.textContent = cb.checked?"✓":""; }
    cb.addEventListener("change", ()=>{ syncSel(); updSel(); });
    ck.onclick = ev=>{
      ev.stopPropagation();
      if(ev.shiftKey){ feShiftSel(idx); return; }
      cb.checked=!cb.checked;
      cb.dispatchEvent(new Event("change",{bubbles:true}));
    };
    row.onclick = ev=>{
      if(ev.target.closest(".io-ck")||ev.target.closest(".selc")) return;
      if(e.dir) loadFiles(e.path); else previewFile(e.path, e.name);
    };
    row.oncontextmenu = ev=>{ ev.preventDefault(); fileCtx(entries[idx], ev.clientX, ev.clientY); };
    bindLongPress(row,(x,y)=>fileCtx(entries[idx],x,y));
    box.appendChild(row);
  });
}
function renderFileRows(){
  if(document.body.classList.contains("compact")){ renderIosList(); updSel(); return; }
  const tb = document.getElementById("fileList");
  if(feView === "tiles"){ renderTiles(); updSel(); return; }
  tb.innerHTML = "";
  const entries = sortedEntries();
  document.getElementById("feCount").textContent =
    fileEntries.filter(e=>e.dir).length + T("個のフォルダー、") +
    fileEntries.filter(e=>!e.dir).length + T("個のファイル");
  entries.forEach((e,idx)=>{
    const tr = document.createElement("tr");
    const name = esc(e.name);
    const ext = e.name.includes(".") ? e.name.split(".").pop().toLowerCase() : "";
    const canEdit = TEXT_EXT.includes(ext);
    let actions;
    if(e.dir){
      actions = `<a href="/api/zip?path=${encodeURIComponent(e.path)}">ZIP</a>` +
        ` <a href="#" onclick="addShare('${esc(e.apath)}');return false">共有</a>` +
        ` <a href="#" style="color:#e53935" onclick="delFile('${esc(e.path)}','${name}');return false">削除</a>`;
    } else {
      actions = `<a href="#" onclick="previewFile('${esc(e.path)}','${name}');return false">表示</a>` +
        ` <a href="/api/file?path=${encodeURIComponent(e.path)}">DL</a>` +
        ` <a href="#" title="SHA-256" onclick="showHash('${esc(e.path)}','${name}');return false">🔐</a>`;
      if(canEdit) actions += ` <a href="#" onclick="openEditor('${esc(e.path)}');return false">編集</a>`;
      if(ext==="py") actions += ` <a href="#" style="color:#2e7d32;font-weight:bold" onclick="pyRunFile('${esc(e.path)}');return false">▶実行</a>`;
      actions += ` <a href="#" style="color:#e53935" onclick="delFile('${esc(e.path)}','${name}');return false">削除</a>`;
    }
    const cell = e.dir
      ? `<td class="dir" onclick="loadFiles('${esc(e.path)}')">${name}/</td>`
      : `<td class="file">${name}</td>`;
    tr.innerHTML = `<td><input type="checkbox" class="selc" data-idx="${idx}" value="${esc(e.apath)}"></td>`+
      `${cell}<td class="meta">${e.dir?"":fmtSize(e.size)}</td><td class="meta">${fmtTime(e.mtime)}</td><td>${actions}</td>`;
    tr.dataset.i = idx;
    tr.addEventListener("contextmenu", ev=>{
      ev.preventDefault();
      fileCtx(entries[idx], ev.clientX, ev.clientY);
    });
    bindLongPress(tr,(x,y)=>fileCtx(entries[idx],x,y));
    tb.appendChild(tr);
  });
}

/* ===== context menu ===== */
function showCtx(x,y,items){
  const m = document.getElementById("ctxMenu");
  m.innerHTML = items.map((it,i)=> it==="-" ? `<div class="sep2"></div>` :
    `<div class="ci${it.danger?" danger":""}" data-i="${i}">${esc(T(it.label))}</div>`).join("");
  m.style.display = "block";
  const r = m.getBoundingClientRect();
  m.style.left = Math.max(4, Math.min(x, innerWidth - r.width - 8)) + "px";
  m.style.top = Math.max(4, Math.min(y, innerHeight - r.height - 8)) + "px";
  m.querySelectorAll(".ci").forEach(el=>{
    el.onclick = ()=>{ hideCtx(); items[+el.dataset.i].fn(); };
  });
}
function hideCtx(){ document.getElementById("ctxMenu").style.display = "none"; }
document.addEventListener("click", e=>{
  if(!e.target.closest("#ctxMenu")) hideCtx();
});
addEventListener("scroll", hideCtx, true);
addEventListener("resize", hideCtx);
document.addEventListener("keydown", e=>{ if(e.key==="Escape") hideCtx(); });

function copyPath(){
  if(curDirAbs) copyText(curDirAbs);
}
/* 長押しでコンテキストメニュー（スマホ/タッチ対応） */
function bindLongPress(el, fn){
  let timer=null, sx=0, sy=0, fired=false;
  el.addEventListener("pointerdown", e=>{
    if(e.pointerType==="mouse" && e.button!==0) return;
    fired=false; sx=e.clientX; sy=e.clientY;
    timer=setTimeout(()=>{
      fired=true;
      // 直後のclickを1回だけ握りつぶす
      const block=ev=>{ ev.stopPropagation(); ev.preventDefault();
        document.removeEventListener("click",block,true); };
      document.addEventListener("click",block,true);
      setTimeout(()=>document.removeEventListener("click",block,true),400);
      fn(sx,sy);
    },550);
  });
  const cancel=()=>{ if(timer){clearTimeout(timer);timer=null;} };
  el.addEventListener("pointermove",e=>{
    if(timer && (Math.abs(e.clientX-sx)>12||Math.abs(e.clientY-sy)>12)) cancel();
  });
  ["pointerup","pointercancel","pointerleave"].forEach(ev=>el.addEventListener(ev,cancel));
}
async function renameFile(path, oldName){
  const n = prompt(T("新しい名前:"), oldName);
  if(!n || n === oldName) return;
  await api("/api/rename?path="+encodeURIComponent(path)+"&name="+encodeURIComponent(n),{method:"POST"});
  loadFiles(currentPath);
}
function fileCtx(e, x, y){
  const p = e.path, name = e.name;
  const inTrash = /(^|\/)\.trash(\/|$)/.test(p);
  if(inTrash){
    showCtx(x, y, [
      {label:"元に戻す", fn:()=>restoreTrash(p)},
      "-",
      {label:"パスをコピー", fn:()=>{ copyText(e.apath||p); }},
      "-",
      {label:"完全に削除", danger:true, fn:()=>delFile(p,name,true)},
    ]);
    return;
  }
  const ext = name.includes(".") ? name.split(".").pop().toLowerCase() : "";
  const canEdit = TEXT_EXT.includes(ext);
  const items = [];
  if(e.dir){
    items.push({label:"開く", fn:()=>loadFiles(p)});
    items.push({label: favHas(p) ? "⭐ ピン留めを解除" : "⭐ よく使うに追加",
      fn:()=>favToggle(p, name)});
    items.push({label:"ZIPダウンロード", fn:()=>{ location.href="/api/zip?path="+encodeURIComponent(p); }});
    items.push({label:"共有フォルダに追加", fn:()=>addShare(e.apath)});
  }else{
    items.push({label:"表示", fn:()=>previewFile(p,name)});
    if(canEdit) items.push({label:"編集", fn:()=>openEditor(p)});
    if(ext==="py") items.push({label:"▶ Python実行", fn:()=>pyRunFile(p)});
    if(ext==="zip") items.push({label:"📦 解凍", fn:()=>unzipFile(p,name)});
    items.push({label:"ダウンロード", fn:()=>{ location.href="/api/file?path="+encodeURIComponent(p); }});
  }
  items.push("-",
    {label:"コピー", fn:()=>fcCopyOne(p,false)},
    {label:"切り取り", fn:()=>fcCopyOne(p,true)},
    "-",
    {label:"名前の変更", fn:()=>renameFile(p,name)},
    {label:"パスをコピー", fn:()=>{ copyText(e.apath||p); }},
    "-",
    {label:"削除", danger:true, fn:()=>delFile(p,name)});
  showCtx(x,y,items);
}

/* drag & drop upload */
const filesBody = document.querySelector("#winFiles .win-body");
if(filesBody){
  filesBody.addEventListener("dragover", ev=>{ ev.preventDefault(); filesBody.classList.add("drag"); });
  filesBody.addEventListener("dragleave", ev=>{
    if(!filesBody.contains(ev.relatedTarget)) filesBody.classList.remove("drag");
  });
  filesBody.addEventListener("drop", ev=>{
    ev.preventDefault();
    filesBody.classList.remove("drag");
    if(ev.dataTransfer.files.length) uploadFiles({files:ev.dataTransfer.files});
  });
}

/* desktop icon / empty-area context menu */
const iconsEl = document.getElementById("icons");
iconsEl.addEventListener("contextmenu", e=>{
  const ic = e.target.closest(".dicon");
  if(!ic) return;
  e.preventDefault();
  const items = [{label:"開く", fn:()=>ic.click()}];
  if(ic.classList.contains("custicon")){
    items.push("-",
      {label:"削除", danger:true, fn:()=>delCustIcon(ic.dataset.ckey)});
  }
  if(ic.classList.contains("scicon")){
    const idx = +ic.dataset.sci;
    items.push("-",
      {label:"削除", danger:true, fn:()=>delShortcut(idx)},
      {label:"使い方: ドラッグで移動", fn:()=>alert("アイコンをドラッグすると自由に移動できます")});
  }
  showCtx(e.clientX, e.clientY, items);
});
document.getElementById("desktop").addEventListener("contextmenu", e=>{
  if(e.target.closest(".dicon") || e.target.closest(".win") ||
     e.target.closest("#startMenu") || e.target.closest("#taskbar")) return;
  e.preventDefault();
  showCtx(e.clientX, e.clientY, [
    {label:"新規フォルダ", fn:()=>{ openWin("winFiles"); newFolder(); }},
    {label:"デスクトップアイコンを追加", fn:()=>addCustIcon()},
    {label:"ファイルをアップロード", fn:()=>document.getElementById("upFile").click()},
    "-",
    {label:"壁紙を変更", fn:()=>{ openWin("winSettings"); loadSettings(); showSetPage("personal"); }}
  ]);
});

/* taskbar context menu */
document.getElementById("taskbar").addEventListener("contextmenu", e=>{
  const b = e.target.closest(".tb-btn");
  if(!b) return;
  e.preventDefault();
  if(b.dataset.ci !== undefined){
    const i = +b.dataset.ci;
    const l = tbLayout();
    const c = (l.custom||[])[i];
    showCtx(e.clientX, e.clientY, [
      {label:"開く", fn:()=>c && openBrowser(c.url)},
      "-",
      {label:"削除", danger:true, fn:()=>delTbCustom(i)},
    ]);
    return;
  }
  const id = b.id;
  if(!TB_IDS.includes(id)) return;
  const l = tbLayout();
  const pinned = (l.pinned || TB_IDS.slice()).includes(id);
  showCtx(e.clientX, e.clientY, [
    {label:"◀ 左へ移動", fn:()=>tbMove(id,-1)},
    {label:"右へ移動 ▶", fn:()=>tbMove(id,1)},
    "-",
    {label:"ピン留め/ピン解除", fn:()=>tbPin(id)},
    pinned ? {label:"非表示", fn:()=>tbToggle(id,false)} : null,
    {label: l.iconOnly ? "ラベルを表示" : "アイコンのみにする", fn:()=>tbIconOnly(!l.iconOnly)},
    "-",
    {label:"タスクバーカスタマイズ", fn:()=>{ openWin("winSettings"); loadSettings(); showSetPage("personal"); }},
  ].filter(Boolean));
});

/* app list context menu */
document.getElementById("appList").addEventListener("contextmenu", e=>{
  const row = e.target.closest("[data-pkg]");
  if(!row) return;
  e.preventDefault();
  const pkg = row.dataset.pkg;
  showCtx(e.clientX, e.clientY, [
    {label:"起動", fn:()=>launchApp(pkg)},
    {label:"パッケージ名をコピー", fn:()=>{ copyText(pkg); }},
  ]);
});

/* process list context menu */
document.getElementById("procList").addEventListener("contextmenu", e=>{
  const tr = e.target.closest("tr[data-pid]");
  if(!tr) return;
  e.preventDefault();
  const pid = tr.dataset.pid;
  showCtx(e.clientX, e.clientY, [
    {label:"プロセスを終了", danger:true, fn:()=>killProc(+pid)},
    {label:"PIDをコピー", fn:()=>{ copyText(pid); }},
  ]);
});

/* inbox item context menu */
document.getElementById("inboxList").addEventListener("contextmenu", e=>{
  const it = e.target.closest("[data-i]");
  if(!it) return;
  e.preventDefault();
  const m = inboxItems[+it.dataset.i];
  if(!m) return;
  showCtx(e.clientX, e.clientY, [
    {label:"テキストをコピー", fn:()=>{ copyText(m.text||""); }},
  ]);
});

/* notification list context menu */
document.getElementById("nfList").addEventListener("contextmenu", e=>{
  e.preventDefault();
  const item = e.target.closest("div[style*='border-bottom']");
  const items = [];
  if(item) items.push({label:"内容をコピー", fn:()=>{ copyText(item.innerText); }});
  items.push("-", {label:"すべてクリア", danger:true, fn:clearNotif});
  showCtx(e.clientX, e.clientY, items);
});

/* ===== multi select ===== */
function updSel(){
  const boxes = document.querySelectorAll("#winFiles .selc");
  const n = document.querySelectorAll("#winFiles .selc:checked").length;
  document.getElementById("selBar").style.display = n ? "flex" : "none";
  document.getElementById("selCount").textContent = n;
  const all = document.getElementById("selAll");
  all.checked = n > 0 && n === boxes.length;
  // iOSリスト行の選択表示を同期
  document.querySelectorAll("#iosList .io-row").forEach(r=>{
    const c = r.querySelector(".selc"), ck = r.querySelector(".io-ck");
    if(c){ r.classList.toggle("sel", c.checked); if(ck) ck.textContent = c.checked?"✓":""; }
  });
}
function toggleSelAll(v){
  document.querySelectorAll("#winFiles .selc").forEach(c=>c.checked=v);
  updSel();
}
function selAllToggle(){
  const boxes = document.querySelectorAll("#winFiles .selc");
  const all = [...boxes].every(c=>c.checked);
  toggleSelAll(!all);
}
function clearSel(){
  document.querySelectorAll("#winFiles .selc").forEach(c=>c.checked=false);
  updSel();
}
async function zipSelected(){
  const paths = [...document.querySelectorAll("#winFiles .selc:checked")].map(c=>c.value);
  if(!paths.length) return;
  const dest = prompt(T("ZIPの保存先フォルダ（空欄=ブラウザにダウンロード）:"), "");
  if(dest === null) return;
  const r = await api("/api/zipmulti", {method:"POST",
    headers:{"Content-Type":"application/json"},
    body:JSON.stringify({paths, saveDir: dest.trim()})});
  if(!r.ok){
    const j = await r.json().catch(()=>({}));
    alert(j.error || T("ZIP作成に失敗しました")); return;
  }
  if(dest.trim()){
    const j = await r.json().catch(()=>({}));
    alert(T("保存しました: ") + (j.path||""));
    loadFiles(currentPath);
    return;
  }
  const blob = await r.blob();
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = "selected_" + paths.length + ".zip";
  a.click();
  URL.revokeObjectURL(a.href);
}

let _convPaths = [];
function convertSelected(){
  _convPaths = [...document.querySelectorAll("#winFiles .selc:checked")].map(c=>c.value);
  if(!_convPaths.length) return;
  const onlyImg = _convPaths.every(p=>/\.(jpe?g|png|webp|bmp|gif)$/i.test(p));
  if(!onlyImg && !confirm(T("画像以外も含まれています。変換を続けますか？（失敗したものはスキップ）"))) return;
  document.getElementById("convCount").textContent =
    `${_convPaths.length}${T("件選択中")}`;
  document.getElementById("cvQ").value = 90;
  document.getElementById("cvQv").textContent = "90";
  document.getElementById("cvQ").oninput = e=>document.getElementById("cvQv").textContent = e.target.value;
  document.getElementById("convDlg").style.display = "flex";
}
async function doConvert(){
  const fmt = document.getElementById("cvFmt").value;
  const maxW = parseInt(document.getElementById("cvMaxW").value)||0;
  const rotate = parseInt(document.getElementById("cvRot").value)||0;
  const quality = parseInt(document.getElementById("cvQ").value)||90;
  document.getElementById("convDlg").style.display = "none";
  try{
    const r = await api("/api/image/convert", {method:"POST",
      headers:{"Content-Type":"application/json"},
      body:JSON.stringify({paths:_convPaths, format:fmt, maxW, rotate, quality})});
    const j = await r.json().catch(()=>({}));
    if(!r.ok){ alert(j.error||T("変換に失敗しました")); return; }
    alert(`${T("変換完了")}: ${j.done}${T("件")}${j.failed?`（${T("失敗")} ${j.failed}${T("件")}）`:""}`);
    loadFiles(currentPath);
  }catch(e){ alert(T("変換に失敗しました")+": "+e.message); }
}

/* ===== MC server ===== */
async function mcExec(cmd){
  try{
    const r = await api("/api/exec", {method:"POST", headers:{"Content-Type":"application/json"},
      body: JSON.stringify({linux:true, cmd:cmd})});
    const j = await r.json();
    return j.out || "";
  }catch(e){ return "(error)"; }
}
async function mcRefresh(){
  const st = (await mcExec("sh /root/mcctl.sh status")).trim();
  document.getElementById("mcStatus").textContent = T("状態: ") + (st || "?");
  const log = await mcExec("sh /root/mcctl.sh log 100");
  const el = document.getElementById("mcLog");
  el.textContent = log;
  el.scrollTop = el.scrollHeight;
}
async function mcDo(action){
  document.getElementById("mcStatus").textContent = T("状態: ") + action + T(" 中...");
  await mcExec("sh /root/mcctl.sh " + action);
  setTimeout(mcRefresh, action === "start" ? 3000 : 800);
}
async function mcSend(){
  const inp = document.getElementById("mcCmdIn");
  const t = inp.value.trim();
  if(!t) return;
  inp.value = "";
  const q = "'" + t.replace(/'/g, "'\\''") + "'";
  await mcExec("sh /root/mcctl.sh cmd " + q);
  setTimeout(mcRefresh, 800);
}
setInterval(()=>{
  const w = document.getElementById("winMc");
  if(w && w.classList.contains("open")) mcRefresh();
}, 5000);

/* ===== shared folders ===== */
async function loadFolders(){
  try{
    const j = await (await api("/api/folders")).json();
    const bar = document.getElementById("shareBar");
    const myChip = ME ?
      `<span class="ghost" data-path="/sdcard/users/${esc(ME)}" data-mine="1" style="padding:2px 8px;font-size:11px;display:inline-flex;gap:5px;align-items:center;cursor:pointer;background:#e3f2fd;border-color:#90caf9" `+
      `onclick="openMyFolder()" title="/sdcard/users/${esc(ME)}">👤 ${esc(ME)}</span>` : "";
    bar.innerHTML = myChip + (j.folders||[]).map(f=>
      `<span class="ghost" data-path="${esc(f.path)}" data-usb="${f.usb?1:0}" style="padding:2px 8px;font-size:11px;display:inline-flex;gap:5px;align-items:center;cursor:pointer" `+
      `onclick="loadFiles('${esc(f.path)}')" title="${esc(f.path)}">`+
      `${esc(f.name)}${f.primary?' ★':''}`+
      (f.usb?'':`<a href="#" style="color:#e53935" onclick="event.stopPropagation();removeShare('${esc(f.path)}');return false">×</a>`)+
      `</span>`
    ).join("") +
      `<span class="ghost" style="padding:2px 8px;font-size:11px;cursor:pointer" onclick="addSharePrompt()">＋ 共有追加</span>`;
    bar.oncontextmenu = e=>{
      const c = e.target.closest("[data-path]");
      if(!c) return;
      e.preventDefault();
      const p = c.dataset.path;
      const items = [
        {label:"開く", fn:()=>loadFiles(p)},
        {label:"パスをコピー", fn:()=>{ copyText(p); }},
      ];
      if(c.dataset.mine !== "1" && c.dataset.usb !== "1")
        items.push("-", {label:"共有を解除", danger:true, fn:()=>removeShare(p)});
      showCtx(e.clientX, e.clientY, items);
    };
  }catch(e){}
}
async function addShare(path){
  await api("/api/folders", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({add: path})});
  loadFolders();
}
async function removeShare(path){
  if(!confirm(T("共有を解除しますか？\n") + path)) return;
  await api("/api/folders", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({remove: path})});
  loadFolders();
}
async function addSharePrompt(){
  const p = prompt(T("共有するフォルダのパスを入力\n（例: /sdcard/Download, /sdcard/mcserver）"));
  if(!p) return;
  const r = await api("/api/folders", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({add: p.trim()})});
  if(!r.ok){ alert(T("フォルダが見つかりません: ") + p); return; }
  loadFolders();
}

async function unzipFile(path,name,pw){
  if(pw === undefined && !confirm(T("解凍しますか？")+"\n"+name+" → "+name.replace(/\.zip$/i,"")+"/")) return;
  let url = "/api/unzip?path="+encodeURIComponent(path);
  if(pw) url += "&password="+encodeURIComponent(pw);
  const r = await api(url,{method:"POST"});
  const j = await r.json().catch(()=>({}));
  if(j.error === "need_password"){
    const p = prompt(T("このZIPはパスワードが必要です。パスワードを入力してください:"));
    if(p !== null && p !== "") return unzipFile(path, name, p);
    return;
  }
  if(j.error === "bad_password"){
    alert(T("パスワードが違います"));
    const p = prompt(T("パスワードを再入力してください:"));
    if(p !== null && p !== "") return unzipFile(path, name, p);
    return;
  }
  if(j.ok){
    alert(j.files+T("個のファイルを解凍しました"));
    if(j.dir) loadFiles(j.dir); else loadFiles(currentPath);
  }else alert(T("解凍失敗")+": "+(j.error||r.status));
}
async function delFile(path,name,forever){
  const msg = forever ? T("完全に削除しますか？（元に戻せません）")
                      : name + " " + T("をゴミ箱に移動しますか？");
  if(!confirm(msg)) return;
  await api("/api/delete?path="+encodeURIComponent(path),{method:"POST"});
  loadFiles(currentPath);
}
async function restoreTrash(path){
  const r = await api("/api/trash/restore",{method:"POST",
    headers:{"Content-Type":"application/json"},
    body:JSON.stringify({path:path})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("復元に失敗しました")); return; }
  loadFiles(currentPath);
}
async function emptyTrash(){
  if(!confirm(T("ゴミ箱を空にしますか？全て完全に削除されます"))) return;
  await api("/api/trash/empty?path="+encodeURIComponent(".trash"),{method:"POST"});
  loadFiles(currentPath);
}
/* ===== file clipboard (copy/cut/paste) ===== */
let fcClip = {paths:[], cut:false};
function fcUpdBtn(){
  const b = document.getElementById("fcPasteBtn");
  if(b) b.disabled = !fcClip.paths.length;
}
function fcCopyPaths(paths, cut){
  if(!paths || !paths.length) return;
  fcClip = {paths: paths.slice(), cut: !!cut};
  fcUpdBtn();
  try{ toast(T("コピー"), (cut?T("切り取り")+": ":T("コピー")+": ")+paths.length+T("件")); }catch(e){}
}
function fcCopyBtn(cut){
  const paths = [...document.querySelectorAll("#winFiles .selc:checked")].map(c=>c.value);
  if(!paths.length){ alert(T("項目を選択してください")); return; }
  fcCopyPaths(paths, cut);
}
function fcCopyOne(path, cut){ fcCopyPaths([path], cut); }
async function fcPaste(){
  if(!fcClip.paths.length) return;
  const to = currentPath || "";
  if(!to){ alert(T("移動先フォルダを開いてください")); return; }
  // コピー元と同じフォルダへの貼り付けはスキップ警告
  const r = await api("/api/move",{method:"POST",
    headers:{"Content-Type":"application/json"},
    body:JSON.stringify({paths:fcClip.paths, to:to, copy:!fcClip.cut})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("貼り付けに失敗しました")); return; }
  if(fcClip.cut) fcClip = {paths:[], cut:false};
  fcUpdBtn();
  clearSel(); loadFiles(currentPath);
}
/* Ctrl+C/X/V キー操作（エクスプローラー表示中かつ入力中でない時） */
document.addEventListener("keydown", e=>{
  const w = document.getElementById("winFiles");
  if(!w || !w.classList.contains("open")) return;
  if(e.ctrlKey && !e.altKey && !e.shiftKey && ["c","x","v"].includes(e.key.toLowerCase())){
    const tag = (document.activeElement&&document.activeElement.tagName)||"";
    if(["INPUT","TEXTAREA","SELECT"].includes(tag)) return;
    if(e.key.toLowerCase()==="v"){ e.preventDefault(); fcPaste(); }
    else{
      const paths = [...document.querySelectorAll("#winFiles .selc:checked")].map(c=>c.value);
      if(paths.length){ e.preventDefault(); fcCopyPaths(paths, e.key.toLowerCase()==="x"); }
    }
  }
});

async function moveSelected(){
  const paths = [...document.querySelectorAll("#winFiles .selc:checked")].map(c=>c.value);
  if(!paths.length) return;
  const to = prompt(T("移動先フォルダ:"), currentPath || "");
  if(!to) return;
  const r = await api("/api/move",{method:"POST",
    headers:{"Content-Type":"application/json"},
    body:JSON.stringify({paths:paths, to:to})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("移動に失敗しました")); return; }
  clearSel(); loadFiles(currentPath);
}
async function renameSelected(){
  const paths = [...document.querySelectorAll("#winFiles .selc:checked")].map(c=>c.value);
  if(!paths.length) return;
  const mode = prompt(T("リネーム方法: seq=連番, pre=接頭辞, suf=接尾辞\n値:"), "seq");
  if(mode === null) return;
  const [m, vRaw] = mode.split("\n");
  const mm = (m||"").trim();
  const vv = (vRaw||"").trim();
  if(!["seq","pre","suf"].includes(mm)) return;
  if(mm !== "seq" && !vv){ alert(T("値を入力してください")); return; }
  const r = await api("/api/renameMulti",{method:"POST",
    headers:{"Content-Type":"application/json"},
    body:JSON.stringify({paths:paths, mode:mm, value:vv})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("リネームに失敗しました")); return; }
  clearSel(); loadFiles(currentPath);
}

async function newFolder(){
  const n = prompt(T("フォルダ名:"));
  if(!n) return;
  await api("/api/mkdir?path="+encodeURIComponent(currentPath)+"&name="+encodeURIComponent(n),{method:"POST"});
  loadFiles(currentPath);
  openWin("winFiles");
}

function uploadFiles(input){
  const files = Array.from(input.files);
  input.value = "";
  if(!files.length) return;
  openWin("winFiles");
  const fill = document.getElementById("upFill");
  const label = document.getElementById("upLabel");
  document.getElementById("upFillWrap").style.display = "block";
  let idx = 0, doneBytes = 0;
  const totalBytes = files.reduce((a,f)=>a+f.size,0);

  function sendNext(){
    if(idx >= files.length){
      document.getElementById("upFillWrap").style.display = "none";
      label.style.display = "none";
      loadFiles(currentPath);
      return;
    }
    const f = files[idx++];
    const fd = new FormData();
    fd.append("path", currentPath);
    fd.append("filename", f.name);
    fd.append("file", f, f.name);
    const xhr = new XMLHttpRequest();
    xhr.open("POST", "/api/upload?path=" + encodeURIComponent(currentPath));
    xhr.upload.onprogress = e => {
      if(e.lengthComputable){
        const pct = Math.round((doneBytes + e.loaded) / totalBytes * 100);
        fill.style.width = pct + "%";
        label.textContent = T("アップロード中: ") + f.name + " " + pct + "% (" +
          fmtSize(doneBytes + e.loaded) + " / " + fmtSize(totalBytes) + ")";
      }
    };
    xhr.onload = () => {
      if(xhr.status >= 200 && xhr.status < 300){
        doneBytes += f.size;
        fill.style.width = Math.round(doneBytes/totalBytes*100) + "%";
        label.textContent = f.name + T(" 完了 (") + (idx) + "/" + files.length + ")";
        sendNext();
      } else {
        label.textContent = f.name + T(" 失敗 (HTTP ") + xhr.status + ")";
        sendNext();
      }
    };
    xhr.onerror = () => { label.textContent = f.name + T(" 通信エラー"); sendNext(); };
    label.style.display = "block";
    xhr.send(fd);
  }
  sendNext();
}

async function openEditor(path){
  editingPath = path;
  const en = document.getElementById("editName");
  en.innerHTML = '<img class="tic" src="icons/file.svg" alt="">' + esc(path);
  openWin("winEdit");
  const r = await api("/api/file?path="+encodeURIComponent(path));
  document.getElementById("editText").value = await r.text();
}

async function saveFile(){
  const st = document.getElementById("editStatus");
  st.textContent = T("保存中...");
  const r = await api("/api/file?path="+encodeURIComponent(editingPath),{
    method:"POST", body: document.getElementById("editText").value
  });
  st.textContent = r.ok ? T("保存しました") : T("失敗");
  setTimeout(()=>st.textContent="",2000);
}

/* ===== clipboard ===== */
let clipDirty = false;
const clipEl = () => document.getElementById("clipText");
clipEl().addEventListener("input", ()=>{ clipDirty = true; });

async function loadClip(force){
  const r = await api("/api/clipboard");
  const d = await r.json();
  const el = clipEl();
  const text = d.text||"";
  if(force || (!clipDirty && document.activeElement !== el)){
    if(el.value !== text){
      el.value = text;
      flashClipSync();
    }
  }
  clipDirty = false;
}
function flashClipSync(){
  const el = clipEl();
  el.classList.add("synced");
  document.getElementById("clipStatus").textContent = T("同期: ") + new Date().toLocaleTimeString();
  setTimeout(()=>el.classList.remove("synced"), 1200);
}
async function saveClip(){
  await api("/api/clipboard",{method:"POST",body:clipEl().value});
  clipDirty = false;
  document.getElementById("clipStatus").textContent = T("保存しました ") + new Date().toLocaleTimeString();
  setTimeout(()=>loadClip(true), 500);
}
function copyClip(){
  const t = clipEl();
  t.select(); document.execCommand("copy");
  copyText(t.value);
}
setInterval(()=>loadClip(false), 4000);

/* ===== clipboard history ===== */
async function loadClipHist(){
  const list = document.getElementById("clipHistList");
  try{
    const d = await (await api("/api/clipboard")).json();
    const hist = d.history || [];
    document.getElementById("clipHistNote").textContent = hist.length + T("件");
    list.innerHTML = hist.map((h,i)=>{
      const t = h.t ? new Date(h.t).toLocaleString() : "";
      if(h.img){
        return `<div style="padding:6px 0;border-bottom:1px solid #eee">`+
          `<div style="display:flex;gap:8px;align-items:center">`+
          `<img src="/api/clipimg?f=${encodeURIComponent(h.img)}" style="max-width:120px;max-height:80px;border-radius:4px;cursor:pointer" `+
          `onclick="window.open('/api/clipimg?f=${encodeURIComponent(h.img)}')" title="${T("クリックで拡大")}">`+
          `<div style="flex:1"><span class="meta">🖼 ${T("画像")} ${h.w||""}×${h.h||""}</span></div>`+
          `<button class="mini" onclick="clipHistDl('${esc(h.img)}')">DL</button></div>`+
          `<div class="meta" style="font-size:10px">${esc(t)}</div></div>`;
      }
      const txt = (h.text||"").slice(0,200);
      return `<div style="padding:6px 0;border-bottom:1px solid #eee">`+
        `<div style="display:flex;gap:6px;align-items:flex-start">`+
        `<div style="flex:1;white-space:pre-wrap;word-break:break-all">${esc(txt)}</div>`+
        `<button class="mini" onclick="clipHistCopy(${JSON.stringify(JSON.stringify(h.text||""))})">コピー</button></div>`+
        `<div class="meta" style="font-size:10px">${esc(t)}</div></div>`;
    }).join("") || `<div class="meta">履歴はまだありません（テキスト/画像のコピーで記録されます）</div>`;
  }catch(e){ list.innerHTML = `<div class="meta">取得失敗</div>`; }
}
async function clipHistCopy(jsonStr){
  const text = JSON.parse(jsonStr);
  await api("/api/clipboard",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({text:text})});
  copyText(text);
  loadClip(true);
}
function clipHistDl(img){
  const a = document.createElement("a");
  a.href = "/api/clipimg?f="+encodeURIComponent(img);
  a.download = img;
  document.body.appendChild(a); a.click(); a.remove();
}
async function clipHistClear(){
  if(!confirm(T("履歴を全て削除しますか？"))) return;
  await api("/api/clipboard/clear",{method:"POST"});
  loadClipHist();
}

/* ===== preview / QR ===== */
/* ===== image viewer ===== */
let ivList = [], ivIdx = -1;
function previewFile(path,name){
  if(isImgExt(name)){ openImgView(path, name); return; }
  previewPath = path; previewName2 = name;
  const ext = (name.includes(".")?name.split(".").pop():"").toLowerCase();
  const url = "/api/file?path=" + encodeURIComponent(path) + "&inline=1";
  const fr = document.getElementById("previewFrame");
  const vd = document.getElementById("previewVideo");
  const ad = document.getElementById("previewAudio");
  fr.style.display = "none"; vd.style.display = "none"; ad.style.display = "none";
  if(VID_EXTS.includes(ext)){
    vd.src = url; vd.style.display = "";
  }else if(AUD_EXTS.includes(ext)){
    ad.src = url; ad.style.display = "";
  }else{
    fr.src = url; fr.style.display = "";
  }
  document.getElementById("previewName").textContent = name;
  document.getElementById("previewOverlay").classList.add("open");
}
function previewDownload(){
  if(!previewPath) return;
  const a = document.createElement("a");
  a.href = "/api/file?path=" + encodeURIComponent(previewPath);
  a.download = previewName2 || "file"; a.click();
}
function openImgView(path, name){
  ivList = fileEntries.filter(e=>!e.dir && isImgExt(e.name));
  ivIdx = ivList.findIndex(e=>e.path===path);
  if(ivIdx < 0) ivList = [{path:path,name:name}], ivIdx = 0;
  showIv();
}
function showIv(){
  const e = ivList[ivIdx];
  document.getElementById("ivName").textContent =
    e.name + (ivList.length>1 ? ` (${ivIdx+1}/${ivList.length})` : "");
  document.getElementById("ivImg").src =
    "/api/file?path=" + encodeURIComponent(e.path) + "&inline=1";
  document.getElementById("imgView").classList.add("open");
}
function ivNav(d){
  ivIdx = (ivIdx + d + ivList.length) % ivList.length;
  showIv();
}
function ivDownload(){
  const e = ivList[ivIdx];
  const a = document.createElement("a");
  a.href = "/api/file?path=" + encodeURIComponent(e.path);
  a.download = e.name; a.click();
}
function closeImgView(){
  ivEditEnd(false, true);
  document.getElementById("imgView").classList.remove("open");
  document.getElementById("ivImg").src = "";
}
document.getElementById("imgView").addEventListener("click", e=>{
  if(ivEditing) return;
  if(e.target.id === "imgView" || e.target.classList.contains("iv-body")) ivNav(1);
});
document.addEventListener("keydown", e=>{
  if(!document.getElementById("imgView").classList.contains("open")) return;
  if(e.key==="Escape") { if(ivEditing) ivEditEnd(false); else closeImgView(); }
  if(ivEditing) return;
  if(e.key==="ArrowRight") ivNav(1);
  if(e.key==="ArrowLeft") ivNav(-1);
});

/* ===== image viewer edit (rotate / annotate) ===== */
let ivEditing = false, ivCanvas = null, ivCtx = null, ivBase = null;
let ivColor_ = "#e53935", ivDrawing = false, ivUndoStack = [];
let ivTool = "pen", ivStart = null;
function ivEditStart(){
  const img = document.getElementById("ivImg");
  if(!img.complete || !img.naturalWidth){ alert(T("画像を読み込み中です")); return; }
  const scale = Math.min(1, 1600 / Math.max(img.naturalWidth, img.naturalHeight));
  const w = Math.round(img.naturalWidth * scale), h = Math.round(img.naturalHeight * scale);
  const body = document.querySelector("#imgView .iv-body");
  img.style.display = "none";
  ivCanvas = document.createElement("canvas");
  ivCanvas.width = w; ivCanvas.height = h;
  ivCanvas.style.cssText = "max-width:96%;max-height:100%;touch-action:none;cursor:crosshair";
  body.appendChild(ivCanvas);
  ivCtx = ivCanvas.getContext("2d");
  ivBase = document.createElement("canvas");
  ivBase.width = w; ivBase.height = h;
  ivBase.getContext("2d").drawImage(img, 0, 0, w, h);
  ivCtx.drawImage(ivBase, 0, 0);
  ivUndoStack = [];
  ivEditing = true;
  document.getElementById("ivEditBar").style.display = "flex";
  ivBindDraw();
}
function ivToolSel(v){ ivTool = v; }
function ivStrokeStyle(){
  ivCtx.strokeStyle = ivColor_;
  ivCtx.lineCap = "round"; ivCtx.lineJoin = "round";
  if(ivTool === "marker"){
    ivCtx.globalAlpha = 0.4;
    ivCtx.lineWidth = Math.max(10, ivCanvas.width/100);
  }else{
    ivCtx.globalAlpha = 1;
    ivCtx.lineWidth = Math.max(3, ivCanvas.width/400);
  }
}
function ivBindDraw(){
  const pos = e=>{
    const r = ivCanvas.getBoundingClientRect();
    const t = e.touches ? e.touches[0] : e;
    return [ (t.clientX - r.left) * ivCanvas.width / r.width,
             (t.clientY - r.top) * ivCanvas.height / r.height ];
  };
  ivCanvas.onpointerdown = e=>{
    ivUndoPush();
    ivDrawing = true;
    ivStrokeStyle();
    const [x,y] = pos(e);
    ivStart = [x,y];
    if(ivTool === "pen" || ivTool === "marker"){
      ivCtx.beginPath(); ivCtx.moveTo(x,y);
    }
    ivCanvas.setPointerCapture(e.pointerId);
  };
  ivCanvas.onpointermove = e=>{
    if(!ivDrawing) return;
    const [x,y] = pos(e);
    if(ivTool === "pen" || ivTool === "marker"){
      ivCtx.lineTo(x,y); ivCtx.stroke();
    }
  };
  ivCanvas.onpointerup = e=>{
    if(!ivDrawing) return;
    ivDrawing = false;
    const [x,y] = pos(e);
    const [sx,sy] = ivStart || [x,y];
    ivStrokeStyle();
    if(ivTool === "text"){
      const txt = prompt(T("テキストを入力:"));
      if(txt){
        ivCtx.font = `bold ${Math.max(16, ivCanvas.width/28)}px sans-serif`;
        ivCtx.fillStyle = ivColor_;
        ivCtx.fillText(txt, sx, sy);
      }
    }else if(ivTool === "rect"){
      ivCtx.strokeRect(Math.min(sx,x), Math.min(sy,y), Math.abs(x-sx), Math.abs(y-sy));
    }else if(ivTool === "arrow"){
      const dx = x-sx, dy = y-sy;
      const len = Math.hypot(dx,dy) || 1;
      const ux = dx/len, uy = dy/len;
      const head = Math.min(24, len*0.3);
      ivCtx.beginPath();
      ivCtx.moveTo(sx,sy); ivCtx.lineTo(x,y); ivCtx.stroke();
      ivCtx.beginPath();
      ivCtx.moveTo(x,y);
      ivCtx.lineTo(x-ux*head-uy*head*0.5, y-uy*head+ux*head*0.5);
      ivCtx.moveTo(x,y);
      ivCtx.lineTo(x-ux*head+uy*head*0.5, y-uy*head-ux*head*0.5);
      ivCtx.stroke();
    }
    ivCtx.globalAlpha = 1;
    ivStart = null;
  };
  ivCanvas.onpointercancel = ()=>{ ivDrawing = false; ivStart = null; };
}
function ivUndoPush(){
  try{ ivUndoStack.push(ivCtx.getImageData(0,0,ivCanvas.width,ivCanvas.height));
    if(ivUndoStack.length>10) ivUndoStack.shift(); }catch(e){}
}
function ivUndo(){
  const s = ivUndoStack.pop();
  if(s) ivCtx.putImageData(s,0,0);
}
function ivColor(c){ ivColor_ = c; }
function ivRotate(){
  const tmp = document.createElement("canvas");
  tmp.width = ivCanvas.height; tmp.height = ivCanvas.width;
  const tc = tmp.getContext("2d");
  tc.translate(tmp.width/2, tmp.height/2);
  tc.rotate(Math.PI/2);
  tc.drawImage(ivCanvas, -ivCanvas.width/2, -ivCanvas.height/2);
  // ivBase も同じ回転を適用
  const tb = document.createElement("canvas");
  tb.width = tmp.width; tb.height = tmp.height;
  const tbc = tb.getContext("2d");
  tbc.translate(tmp.width/2, tmp.height/2);
  tbc.rotate(Math.PI/2);
  tbc.drawImage(ivBase, -ivBase.width/2, -ivBase.height/2);
  ivCanvas.width = tmp.width; ivCanvas.height = tmp.height;
  ivBase.width = tmp.width; ivBase.height = tmp.height;
  ivCtx.drawImage(tmp, 0, 0);
  ivBase.getContext("2d").drawImage(tb, 0, 0);
  ivUndoStack = [];
}
function ivEditClear(){
  ivCtx.drawImage(ivBase, 0, 0);
  ivUndoStack = [];
}
async function ivEditEnd(save, silent){
  if(!ivEditing) return;
  const canvas = ivCanvas, img = document.getElementById("ivImg");
  ivEditing = false;
  document.getElementById("ivEditBar").style.display = "none";
  if(save){
    try{
      const sc = parseFloat(document.getElementById("ivScale")?.value || "1");
      let src = canvas;
      if(sc < 1){
        src = document.createElement("canvas");
        src.width = Math.max(1, Math.round(canvas.width*sc));
        src.height = Math.max(1, Math.round(canvas.height*sc));
        src.getContext("2d").drawImage(canvas, 0, 0, src.width, src.height);
      }
      const dataUrl = src.toDataURL("image/jpeg", 0.92);
      const e = ivList[ivIdx];
      const r = await api("/api/image/edit", {method:"POST",
        headers:{"Content-Type":"application/json"},
        body: JSON.stringify({path:e.path, dataUrl:dataUrl})});
      const j = await r.json().catch(()=>({}));
      if(!r.ok){ alert(j.error||T("保存に失敗しました")); }
      else{
        alert(T("保存しました: ") + (j.path||""));
        loadFiles(currentPath);
      }
    }catch(err){ alert(T("保存に失敗しました") + ": " + err.message); }
  }
  canvas.remove();
  img.style.display = "";
  ivCanvas = null; ivCtx = null; ivBase = null; ivUndoStack = [];
  ivTool = "pen"; ivStart = null;
  if(!silent) showIv();
}
function closePreview(){
  document.getElementById("previewOverlay").classList.remove("open");
  document.getElementById("previewFrame").src = "about:blank";
  const vd = document.getElementById("previewVideo");
  const ad = document.getElementById("previewAudio");
  vd.pause(); vd.removeAttribute("src"); vd.load();
  ad.pause(); ad.removeAttribute("src"); ad.load();
  previewPath = "";
}
function showQr(mode, data){
  const send = mode === "send";
  document.getElementById("qrTitle").textContent =
    send ? "スマホからテキスト送信" : "スマホからアクセス";
  document.getElementById("qrImg").src =
    "/api/qrcode.png" + (send ? "?what=send" : "") +
    ((mode==="shareurl"||mode==="sharetext") ?
      "?what="+mode+"&data="+encodeURIComponent(data||"") : "");
  document.getElementById("qrUrl").textContent = send ?
    "読み取り → テキスト入力 → 送信（受信はINBOX）" : location.origin + "/";
  document.getElementById("qrOverlay").classList.add("open");
}
function shareQr(kind){
  let v = document.getElementById("shareText").value.trim();
  if(!v){ alert(T("URLまたはテキストを入力")); return; }
  if(kind==="shareurl" && !/^https?:\/\//i.test(v)) v = "https://" + v;
  showQr(kind, v);
}
function closeQr(){
  document.getElementById("qrOverlay").classList.remove("open");
}

/* ===== terminal ===== */
function openLinux(){
  openWin("winTerm");
  document.getElementById("linuxChk").checked = true;
  document.getElementById("rootChk").checked = false;
  document.getElementById("termOut").textContent += "[Alpine Linux モード]\n";
  document.getElementById("termIn").focus();
}
async function runTerm(){
  const inp = document.getElementById("termIn");
  const cmd = inp.value.trim();
  if(!cmd) return;
  const out = document.getElementById("termOut");
  out.textContent += "$ " + cmd + "\n";
  inp.value = "";
  try{
    const r = await api("/api/exec",{
      method:"POST",
      headers:{"Content-Type":"application/json"},
      body: JSON.stringify({cmd:cmd,
        root:document.getElementById("rootChk").checked?"1":"0",
        linux:document.getElementById("linuxChk").checked?"1":"0"})
    });
    const d = await r.json();
    out.textContent += (d.out!==undefined?d.out:(d.error||"error")) + "\n";
  }catch(e){
    out.textContent += "[通信エラー] " + e + "\n";
  }
  out.scrollTop = out.scrollHeight;
}
document.getElementById("termIn").addEventListener("keydown", e=>{
  if(e.key==="Enter") runTerm();
});

/* ===== linux console ===== */
let conInit = false;
function openConsole(){
  openWin("winConsole");
  if(!conInit){
    conInit = true;
    conPrint("Alpine Linux (proot) — root@alpine");
    conPrint("Linux 4.4.22 aarch64 — Alpineのコマンドがそのまま使えます");
    conPrint("");
  }
  document.getElementById("conIn").focus();
}
function conPrint(s){
  const o = document.getElementById("conOut");
  o.textContent += s + "\n";
  o.scrollTop = o.scrollHeight;
}
async function runCon(){
  const inp = document.getElementById("conIn");
  const cmd = inp.value.trim();
  if(!cmd) return;
  conPrint("$ " + cmd);
  inp.value = "";
  try{
    const r = await api("/api/exec", {method:"POST",
      headers:{"Content-Type":"application/json"},
      body: JSON.stringify({cmd:cmd, linux:true})});
    const d = await r.json();
    conPrint(d.out !== undefined ? d.out : (d.error || "error"));
  }catch(e){
    conPrint("[通信エラー] " + e);
  }
  document.getElementById("conIn").focus();
}
document.getElementById("conIn").addEventListener("keydown", e=>{
  if(e.key==="Enter") runCon();
});

/* ===== apps ===== */
let appList = [];
async function loadApps(){
  const r = await api("/api/apps");
  const d = await r.json();
  appList = d.apps || [];
  renderApps();
}
function renderApps(){
  const q = (document.getElementById("appFilter").value || "").toLowerCase();
  const el = document.getElementById("appList");
  el.innerHTML = "";
  appList.filter(a => !q || a.label.toLowerCase().includes(q) || a.pkg.toLowerCase().includes(q))
    .forEach(a=>{
      const row = document.createElement("div");
      row.style.cssText = "display:flex;align-items:center;gap:8px;padding:6px 4px;border-bottom:1px solid #eceff1";
      const iconHtml = a.icon ?
        `<img src="${a.icon}" style="width:28px;height:28px;border-radius:6px;flex:none" alt="">` :
        `<span style="width:28px;height:28px;border-radius:6px;flex:none;display:inline-flex;align-items:center;justify-content:center;background:#90a4ae;color:#fff;font-size:13px;font-weight:600">${esc((a.label||"?").charAt(0).toUpperCase())}</span>`;
      row.innerHTML = iconHtml +
        `<span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${esc(a.label)}</span>` +
        `<button class="act" onclick="launchApp('${esc(a.pkg)}')">起動</button>`;
      row.dataset.pkg = a.pkg;
      el.appendChild(row);
    });
  if(!el.children.length) el.innerHTML = '<div class="meta" style="padding:10px">アプリがありません</div>';
}
async function launchApp(pkg){
  await api("/api/launch?pkg="+encodeURIComponent(pkg),{method:"POST"});
}

/* ===== screen share ===== */
let screenTimer = null;
let ws = null, wsMode = false, lastBlobUrl = null;
const screenImg = () => document.getElementById("screenImg");

function startScreen(){
  if(ws || screenTimer) return;
  connectWs();
  screenTimer = setInterval(()=>{
    if(!document.getElementById("winScreen").classList.contains("open")){
      stopScreen();
    } else if(!wsMode){
      refreshScreen(); // WS未接続時はポーリング
    }
  }, wsMode ? 3000 : 1500);
}
function stopScreen(){
  clearInterval(screenTimer); screenTimer = null;
  if(ws){ try{ws.close();}catch(e){} ws = null; }
  wsMode = false;
}
function connectWs(){
  try{
    const port = (parseInt(location.port) || 80) + 1;
    ws = new WebSocket("ws://" + location.hostname + ":" + port + "/screen");
    ws.binaryType = "blob";
    ws.onopen = ()=>{ wsMode = true; };
    ws.onmessage = e=>{
      if(e.data instanceof Blob){
        if(lastBlobUrl) URL.revokeObjectURL(lastBlobUrl);
        lastBlobUrl = URL.createObjectURL(e.data);
        screenImg().src = lastBlobUrl;
      }
    };
    ws.onclose = ()=>{ wsMode = false; ws = null; };
    ws.onerror = ()=>{ wsMode = false; };
  }catch(e){ ws = null; }
}
function sendInput(obj){
  if(wsMode && ws && ws.readyState === 1){
    ws.send(JSON.stringify(obj));
    return true;
  }
  return false;
}
function refreshScreen(){
  const img = screenImg();
  img.style.opacity = .3;
  img.src = "/api/screen?t=" + Date.now();
  img.onload = ()=>{ img.style.opacity = 1; };
}
function screenTap(e){
  const img = screenImg();
  const r = img.getBoundingClientRect();
  const x = Math.round((e.clientX - r.left) / r.width * img.naturalWidth);
  const y = Math.round((e.clientY - r.top) / r.height * img.naturalHeight);
  if(x < 0 || y < 0 || x >= img.naturalWidth || y >= img.naturalHeight) return;
  const obj = {action:"tap",x:x,y:y};
  if(!sendInput(obj)){
    api("/api/input",{method:"POST",headers:{"Content-Type":"application/json"},
      body: JSON.stringify(obj)});
    setTimeout(refreshScreen, 400);
  } else {
    setTimeout(refreshScreen, 400);
  }
}
function sendKey(key){
  const obj = {action:"key",key:key};
  if(!sendInput(obj)){
    api("/api/input",{method:"POST",headers:{"Content-Type":"application/json"},
      body: JSON.stringify(obj)});
  }
  setTimeout(refreshScreen, 400);
}
function sendText(){
  const t = document.getElementById("keyText").value;
  if(!t) return;
  const obj = {action:"text",text:t};
  if(!sendInput(obj)){
    api("/api/input",{method:"POST",headers:{"Content-Type":"application/json"},
      body: JSON.stringify(obj)});
  }
  document.getElementById("keyText").value = "";
  setTimeout(refreshScreen, 400);
}
function saveScreenshot(){
  const a = document.createElement("a");
  a.href = "/api/screen?t=" + Date.now();
  a.download = "screenshot-" + new Date().toISOString().replace(/[:.]/g,"-") + ".png";
  document.body.appendChild(a); a.click(); a.remove();
}

/* ===== task manager ===== */
const IMP = {100:"前面",200:"可視",300:"サービス",400:"背景",500:"キャッシュ"};
let procTimer = null;
async function loadProcs(){
  const tb = document.getElementById("procList");
  try{
    const r = await api("/api/procs");
    const j = await r.json();
    tb.innerHTML = (j.procs || []).map(p=>{
      const mb = (p.memKB/1024).toFixed(0);
      const imp = p.imp >= 0 ? (IMP[p.imp] || p.imp) : "-";
      const cpu = p.cpuPct >= 0 ? p.cpuPct.toFixed(1)+"%" : "-";
      return `<tr data-pid="${p.pid}"><td class="nm">${esc(p.name)}</td><td>${p.pid}</td><td>${cpu}</td><td>${mb} MB</td><td>${imp}</td>`+
        `<td><button class="mini" onclick="procDetail(${p.pid})">詳細</button> `+
        `<button class="mini danger" onclick="killProc(${p.pid})">終了</button></td></tr>`;
    }).join("") || `<tr><td colspan="6">プロセスなし</td></tr>`;
  }catch(e){
    tb.innerHTML = `<tr><td colspan="6">取得失敗: ${esc(e.message)}</td></tr>`;
  }
}
async function showHash(path, name){
  const ov = document.getElementById("procDetail");
  document.getElementById("pdTitle").textContent = "SHA-256: " + name;
  document.getElementById("pdBody").textContent = T("計算中...");
  ov.style.display = "flex";
  try{
    const j = await (await api("/api/filehash?path="+encodeURIComponent(path))).json();
    document.getElementById("pdBody").textContent =
      (j.sha256||"-") + "\n\n" + T("サイズ") + ": " +
      ((j.size||0)/1048576).toFixed(2) + " MB";
  }catch(e){
    document.getElementById("pdBody").textContent = T("取得失敗: ") + e.message;
  }
}
async function procDetail(pid){
  const ov = document.getElementById("procDetail");
  document.getElementById("pdTitle").textContent = "PID " + pid;
  document.getElementById("pdBody").textContent = T("読み込み中...");
  ov.style.display = "flex";
  try{
    const j = await (await api("/api/proc?pid="+pid)).json();
    document.getElementById("pdTitle").textContent =
      (j.name||"?") + " (PID " + pid + ")";
    document.getElementById("pdBody").textContent =
      `${T("状態:")} ${j.state||"-"}\n${T("スレッド:")} ${j.threads??"-"}\n`+
      `VmSize: ${j.vmSize||"-"}\nVmRSS: ${j.vmRss||"-"}\n`+
      `PPID: ${j.ppid??"-"}\ncmdline: ${j.cmdline||"-"}`;
  }catch(e){
    document.getElementById("pdBody").textContent = T("取得失敗: ") + e.message;
  }
}
async function killProc(pid){
  if(!confirm("PID "+pid+T(" を終了しますか？"))) return;
  try{
    await api("/api/kill?pid="+pid, {method:"POST"});
    setTimeout(loadProcs, 800);
  }catch(e){ alert(T("kill失敗: ")+e.message); }
}
const _origOpenWin = openWin;
openWin = function(id){
  _origOpenWin(id);
  if(id === "winTask"){
    loadProcs();
    if(!procTimer) procTimer = setInterval(()=>{
      if(document.getElementById("winTask").style.display !== "none" &&
         document.getElementById("tmProc").style.display !== "none") loadProcs();
    }, 5000);
    if(!statTimer) statTimer = setInterval(()=>{
      if(document.getElementById("winTask").style.display !== "none") loadStats();
    }, 2000);
    loadStats();
  }
};

/* ===== task manager: performance tab ===== */
const statHist = {cpu:[], mem:[], temp:[], net:[], bat:[]};
let lastBatt = null;
let statTimer = null;
let tmMetric = "cpu";
let lastStats = null;

function tmTab(which){
  document.getElementById("tmPerf").style.display = which==="perf" ? "flex" : "none";
  document.getElementById("tmProc").style.display = which==="proc" ? "flex" : "none";
  document.getElementById("tmTabPerf").classList.toggle("on", which==="perf");
  document.getElementById("tmTabProc").classList.toggle("on", which==="proc");
  if(which==="proc") loadProcs();
}
function tmSel(k){
  tmMetric = k;
  document.querySelectorAll(".tm-item").forEach(el=>el.classList.toggle("on", el.dataset.k===k));
  renderTm();
}
function pushHist(k,v){
  statHist[k].push(v);
  if(statHist[k].length>60) statHist[k].shift();
}
function fmtMB(mb){ return mb>=1024 ? (mb/1024).toFixed(1)+" GB" : mb+" MB"; }

async function loadStats(){
  try{
    const j = await (await api("/api/stats")).json();
    lastStats = j;
    pushHist("cpu", j.cpu?.pct ?? 0);
    pushHist("mem", j.mem?.pct ?? 0);
    pushHist("temp", j.tempC ?? 0);
    pushHist("net", (j.net?.rxKBs||0)+(j.net?.txKBs||0));
    try{
      const b = await (await api("/api/battery")).json();
      lastBatt = b;
      if(b.level >= 0) pushHist("bat", b.level);
    }catch(e){}
    renderTm();
  }catch(e){}
}
function renderTm(){
  const j = lastStats; if(!j) return;
  let big = "-", unit = "%", rows = [];
  if(tmMetric==="cpu"){
    big = j.cpu?.pct ?? "-";
    rows = [[T("プロセッサ"), j.cpu?.model || "-"],[T("コア数"), j.cpu?.cores || "-"],[T("使用率"), (j.cpu?.pct??"-")+"%"]];
  }else if(tmMetric==="mem"){
    big = j.mem?.pct ?? "-";
    rows = [[T("インストール済み"), fmtMB(j.mem?.totalMB||0)],
            [T("使用可能"), fmtMB(j.mem?.availMB||0)],
            [T("使用中"), fmtMB(j.mem?.usedMB||0)],
            [T("使用率"), (j.mem?.pct??"-")+"%"]];
  }else if(tmMetric==="temp"){
    big = j.tempC ?? "-";
    unit = "°C";
    const t = statHist.temp;
    rows = [[T("現在の温度"), (j.tempC??"-")+"°C"],
            [T("最高"), t.length?Math.max(...t).toFixed(1)+"°C":"-"],
            [T("最低"), t.length?Math.min(...t).toFixed(1)+"°C":"-"]];
  }else if(tmMetric==="bat"){
    const b = lastBatt;
    big = b && b.level >= 0 ? b.level : "-";
    unit = "%";
    rows = [[T("残量"), b && b.level>=0 ? b.level+"%":"-"],
            [T("状態"), b ? (b.charging ? "⚡ "+T("充電中") : "🔋 "+T("放電中")) : "-"],
            [T("電圧"), b && b.voltage>0 ? (b.voltage/1000).toFixed(1)+"V" : "-"],
            [T("温度"), b && b.temp>=0 ? b.temp+"°C" : "-"]];
  }else{
    unit = "KB/s";
    big = (j.net?.rxKBs!=null || j.net?.txKBs!=null)
      ? ((j.net?.rxKBs||0)+(j.net?.txKBs||0)) : "-";
    rows = [[T("受信速度"),(j.net?.rxKBs??"-")+" KB/s"],
            [T("送信速度"),(j.net?.txKBs??"-")+" KB/s"],
            [T("合計"),big+" KB/s"]];
  }
  document.getElementById("tmBigVal").textContent = big;
  document.getElementById("tmBigUnit").textContent = unit;
  document.getElementById("tmInfo").innerHTML =
    rows.map(r=>`<tr><td>${r[0]}</td><td>${r[1]}</td></tr>`).join("");
  drawStats();
}
function drawStats(){
  const cv = document.getElementById("statCanvas");
  if(!cv) return;
  const w = cv.width = cv.clientWidth * devicePixelRatio;
  const h = cv.height = cv.clientHeight * devicePixelRatio;
  const ctx = cv.getContext("2d");
  ctx.clearRect(0,0,w,h);
  const d = statHist[tmMetric] || [];
  const color = {cpu:"#e53935",mem:"#1e88e5",temp:"#fb8c00",net:"#43a047",bat:"#8e24aa"}[tmMetric];
  const max = tmMetric==="temp" ? Math.max(50,...d,1)
          : tmMetric==="bat" ? 100
          : tmMetric==="net" ? Math.max(50,...d,1) : 100;
  if(d.length<2) return;
  ctx.strokeStyle = color; ctx.lineWidth = 1.5*devicePixelRatio;
  ctx.beginPath();
  d.forEach((v,i)=>{
    const x = i/59 * (w-8*devicePixelRatio) + 4*devicePixelRatio;
    const y = h - 4*devicePixelRatio - Math.min(v/max,1)*(h-8*devicePixelRatio);
    i===0 ? ctx.moveTo(x,y) : ctx.lineTo(x,y);
  });
  ctx.stroke();
}

/* ===== desktop widgets ===== */
function wGet(k,d){ try{ return localStorage.getItem(k) ?? d; }catch(e){ return d; } }
function wSet(k,v){ try{ localStorage.setItem(k,v); }catch(e){} }
const WIDGET_KEY = "tbl_widget";
function widgetOn(){ return wGet(WIDGET_KEY,"0")==="1"; }
function setWidget(on){ wSet(WIDGET_KEY, on?"1":"0"); renderWidgets(); }
function wToggle(key,on){
  const name = key.replace("tbl_w_","");
  if(name !== "seismo" && W_NAMES.includes(name)){
    // 個数管理タイプ: ON→最低1個、OFF→0個
    wSetCnt(name, on ? Math.max(1, wCount(name)) : 0);
    return;
  }
  wSet(key, on?"1":"0");
  renderWidgets();
}
/* ウィジェット個数（0-4）。flag=tbl_w_<name>, 個数=tbl_wcnt_<name> */
const W_NAMES = ["weather","cal","photo","memo","seismo","timer","board"];
const W_FLAG = {weather:"tbl_w_weather",cal:"tbl_w_cal",photo:"tbl_w_photo",
  memo:"tbl_w_memo",seismo:"tbl_w_seismo",timer:"tbl_w_timer",board:"tbl_w_board"};
function wCount(name){
  const c = parseInt(wGet("tbl_wcnt_"+name,"-1"));
  if(c >= 0) return Math.min(4, Math.max(0, c));
  return wGet(W_FLAG[name],"0")==="1" ? 1 : 0;
}
function wSetCnt(name, n){
  n = Math.min(4, Math.max(0, parseInt(n)||0));
  wSet("tbl_wcnt_"+name, String(n));
  wSet(W_FLAG[name], n>0?"1":"0");
  const chk = document.querySelector("#w"+name.charAt(0).toUpperCase()+name.slice(1)+"Chk");
  if(chk) chk.checked = n>0;
  if(name==="weather") document.getElementById("wWeatherOpt").style.display = n>0?"block":"none";
  if(name==="photo") document.getElementById("wPhotoOpt").style.display = n>0?"block":"none";
  if(name==="memo") document.getElementById("wMemoOpt").style.display = n>0?"block":"none";
  if(name==="board") document.getElementById("wBoardOpt").style.display = n>0?"block":"none";
  renderWidgets();
}
function wSyncCnt(name, n){
  const sel = document.querySelector(".wcnt[data-t='"+name+"']");
  if(sel) sel.value = String(Math.min(4,Math.max(0,n)));
}
function anyWidget(){ return widgetOn() || W_NAMES.some(n=>wCount(n)>0); }
const W_TYPES = [
  ["weather","buildWeatherWidget"],
  ["cal","buildCalWidget"],
  ["photo","buildPhotoWidget"],
  ["memo","buildMemoWidget"],
  ["seismo","buildSeismoWidget"],
  ["timer","buildTimerWidget"],
  ["board","buildBoardWidget"]];
let wHist = [];
let photoIdx = 0, photoList = [], photoTimer = null;

async function renderWidgets(){
  const el = document.getElementById("deskWidgets");
  if(!el) return;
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
}
/* ウィジェット位置（ドラッグ移動・永続化） */
const W_POS_KEY = "tbl_w_pos";
function wPos(){ try{ return JSON.parse(localStorage.getItem(W_POS_KEY)||"{}"); }catch(e){ return {}; } }
function saveWPos(k,x,y){ const p=wPos(); p[k]={x,y}; wSet(W_POS_KEY,JSON.stringify(p)); }
const W_DEFAULT_POS = {stats:{x:14,b:12}, weather:{x:14,b:190}, weather2:{x:200,b:190},
  cal:{x:230,b:12}, cal2:{x:14,b:12}, photo:{x:230,b:210}, photo2:{x:14,b:430},
  memo:{x:14,b:330}, memo2:{x:250,b:330},
  timer:{x:14,b:520}, timer2:{x:220,b:520}, board:{x:330,b:330}, board2:{x:460,b:330}};
function mkWidget(key,title,html){
  const w = document.createElement("div");
  w.className = "widget"; w.dataset.w = key;
  w.innerHTML = `<div class="w-title">${title}</div>` + html;
  const scale = parseFloat(wGet("tbl_w_scale","1")) || 1;
  const op = (parseInt(wGet("tbl_w_opacity","82")) || 82) / 100;
  if(scale !== 1) w.style.zoom = scale;
  if(op < 1) w.style.opacity = op;
  const saved = wPos()[key], d = W_DEFAULT_POS[key] || {x:14,b:12};
  if(saved){ w.style.left = saved.x+"px"; w.style.top = saved.y+"px"; }
  else { w.style.left = d.x+"px"; w.style.bottom = d.b+"px"; }
  w.addEventListener("pointerdown", ev=>{
    if(ev.target.closest(".w-title")) dragWidget(ev,w,key);
  });
  return w;
}
function dragWidget(ev,w,key){
  ev.preventDefault();
  const cont = document.getElementById("deskWidgets").getBoundingClientRect();
  const r = w.getBoundingClientRect();
  const dx = ev.clientX - r.left, dy = ev.clientY - r.top;
  w.classList.add("dragging");
  w.style.bottom = "auto";
  function mv(e){
    let x = e.clientX - cont.left - dx, y = e.clientY - cont.top - dy;
    x = Math.max(0, Math.min(cont.width - r.width, x));
    y = Math.max(0, Math.min(cont.height - r.height, y));
    w.style.left = x+"px"; w.style.top = y+"px";
  }
  function up(){
    document.removeEventListener("pointermove", mv);
    document.removeEventListener("pointerup", up);
    w.classList.remove("dragging");
    saveWPos(key, parseFloat(w.style.left), parseFloat(w.style.top));
  }
  document.addEventListener("pointermove", mv);
  document.addEventListener("pointerup", up);
}
async function buildStatsWidget(){
  const w = mkWidget("stats","🖥 "+T("システム"), `<div class="w-big">…</div>`);
  try{
    const [st, bt] = await Promise.all([
      (await api("/api/stats")).json().catch(()=>({})),
      (await api("/api/battery")).json().catch(()=>({}))]);
    const lvl = bt.level>=0 ? bt.level+"%" : "-";
    const cpu = st.cpu?.pct ?? "-", mem = st.mem?.pct ?? "-",
          tmp = st.tempC!=null ? st.tempC+"°C" : "-";
    w.innerHTML =
      `<div class="w-title">🖥 ${T("システム")}</div>`+
      `<div class="w-big">🔋 ${lvl} <span style="font-size:12px;color:#78909c">CPU ${cpu}% / MEM ${mem}%</span></div>`+
      `<div class="w-row"><span>${T("温度")}</span><span>${tmp}</span></div>`+
      `<div class="w-row"><span>${T("受信")}/${T("送信")}</span><span>${(st.net?.rxKBs??0)+(st.net?.txKBs??0)} KB/s</span></div>`+
      `<canvas id="wCanvas"></canvas>`;
    wHist.push({cpu:st.cpu?.pct||0, mem:st.mem?.pct||0});
    if(wHist.length>60) wHist.shift();
    const cv = document.getElementById("wCanvas");
    if(cv && wHist.length>1){
      const c2 = cv.getContext("2d");
      const W = cv.width = cv.clientWidth*2, H = cv.height = 72;
      c2.clearRect(0,0,W,H);
      [["#e53935",h=>h.cpu],["#1e88e5",h=>h.mem]].forEach(([col,f])=>{
        c2.strokeStyle=col; c2.lineWidth=2; c2.beginPath();
        wHist.forEach((v,i)=>{
          const x=i/(wHist.length-1)*(W-8)+4;
          const y=H-4-Math.min(f(v)/100,1)*(H-8);
          i===0?c2.moveTo(x,y):c2.lineTo(x,y);
        });
        c2.stroke();
      });
    }
  }catch(e){}
  return w;
}
/* 天気（Open-Meteo、キー不要） */
const WMO = {0:["☀️","晴れ"],1:["🌤","晴れ時々曇"],2:["⛅","曇り時々晴れ"],3:["☁️","曇り"],
  45:["🌫","霧"],48:["🌫","霧"],51:["🌦","霧雨"],53:["🌦","霧雨"],55:["🌧","霧雨"],
  61:["🌧","小雨"],63:["🌧","雨"],65:["🌧","大雨"],71:["🌨","小雪"],73:["🌨","雪"],
  75:["❄️","大雪"],80:["🌦","にわか雨"],81:["🌧","にわか雨"],82:["⛈","豪雨"],
  95:["⛈","雷雨"],96:["⛈","雷雨"],99:["⛈","雷雨"]};
async function buildWeatherWidget(key="weather"){
  const city = wGet("tbl_w_city","Tokyo");
  const w = mkWidget(key,"🌤 "+city, `<div class="w-big">読込中…</div>`);
  try{
    const g = await (await fetch(
      "https://geocoding-api.open-meteo.com/v1/search?name="+
      encodeURIComponent(city)+"&count=1&language=ja")).json();
    const loc = g.results && g.results[0];
    if(!loc){ w.querySelector(".w-big").textContent = T("都市が見つかりません"); return w; }
    const f = await (await fetch(
      `https://api.open-meteo.com/v1/forecast?latitude=${loc.latitude}&longitude=${loc.longitude}`+
      `&current=temperature_2m,weather_code,relative_humidity_2m,wind_speed_10m`+
      `&hourly=temperature_2m,weather_code`+
      `&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1`)).json();
    const cur = f.current||{}, day = (f.daily&&f.daily.time&&f.daily)||{};
    try{ weatherAlertCheck(cur, loc.name||city); }catch(e){}
    const ic = (WMO[cur.weather_code]||["🌡",""])[0];
    const tmax = day.temperature_2m_max?.[0], tmin = day.temperature_2m_min?.[0];
    w.innerHTML =
      `<div class="w-title">${ic} ${esc(loc.name)}${loc.admin1?" "+esc(loc.admin1):""}</div>`+
      `<div class="w-big">${Math.round(cur.temperature_2m??0)}°C `+
      `<span style="font-size:12px;color:#78909c">${(WMO[cur.weather_code]||["",""])[1]}</span></div>`+
      `<div class="w-row"><span>${T("最高/最低")}</span><span>${tmax!=null?Math.round(tmax):"-"}° / ${tmin!=null?Math.round(tmin):"-"}°</span></div>`+
      `<div class="w-row"><span>${T("湿度/風速")}</span><span>${cur.relative_humidity_2m??"-"}% / ${cur.wind_speed_10m??"-"}km/h</span></div>`;
    // 1時間毎予報（直近6時間）
    const ht = f.hourly?.time||[], hc = f.hourly?.temperature_2m||[], hw = f.hourly?.weather_code||[];
    if(ht.length){
      const nowH = new Date().getHours();
      let start = ht.findIndex(t=>{ const d=new Date(t); return d.getHours()===nowH && d.getDate()===new Date().getDate(); });
      if(start<0) start = 0;
      let rows = "";
      for(let i=start;i<Math.min(start+6,ht.length);i++){
        const d = new Date(ht[i]);
        const ic2 = (WMO[hw[i]]||["🌡",""])[0];
        rows += `<div class="w-row"><span>${String(d.getHours()).padStart(2,"0")}${T("時")}</span>`+
          `<span>${ic2} ${Math.round(hc[i]??0)}°</span></div>`;
      }
      w.innerHTML += `<div style="margin-top:4px;border-top:1px solid #e0e0e0;padding-top:3px">${rows}</div>`;
    }
  }catch(e){ w.querySelector(".w-big").textContent = T("取得失敗"); }
  return w;
}
/* カレンダー */
function buildCalWidget(key="cal"){
  const now = new Date();
  const y = now.getFullYear(), m = now.getMonth();
  const first = new Date(y,m,1).getDay();
  const days = new Date(y,m+1,0).getDate();
  const today = now.getDate();
  const names = [T("日"),T("月"),T("火"),T("水"),T("木"),T("金"),T("土")];
  let cells = names.map(n=>`<span style="color:#9e9e9e;font-size:9px">${n}</span>`).join("");
  for(let i=0;i<first;i++) cells += "<span></span>";
  for(let d=1;d<=days;d++){
    cells += `<span style="font-size:10px;padding:1px 0;${d===today?
      "background:var(--acc);color:#fff;border-radius:50%;font-weight:600":""}">${d}</span>`;
  }
  return mkWidget(key,`📅 ${y}${T("年")}${m+1}${T("月")}`,
    `<div style="display:grid;grid-template-columns:repeat(7,1fr);gap:1px;text-align:center">${cells}</div>`);
}
/* フォトフレーム */
async function buildPhotoWidget(key="photo"){
  const dir = wGet("tbl_w_photo_path","/sdcard/DCIM/Camera");
  const w = mkWidget(key,"🖼 フォトフレーム", `<div class="w-big" style="font-size:13px">${T("読込中…")}</div>`);
  try{
    const j = await (await api("/api/files?path="+encodeURIComponent(dir))).json();
    photoList = (j.entries||[]).filter(e=>!e.dir && isImgExt(e.name));
    if(!photoList.length){
      w.innerHTML = `${T("🖼 フォトフレーム")}<div class="w-big" style="font-size:12px">${T("画像なし: ")}${esc(dir)}</div>`;
      return w;
    }
    const show = ()=>{
      const img = w.querySelector(".pf-img");
      if(img) img.src = "/api/file?path="+encodeURIComponent(photoList[photoIdx%photoList.length].path)+"&inline=1";
    };
    w.innerHTML = `<div class="w-title">🖼 フォトフレーム</div>`+
      `<div style="height:110px;border-radius:6px;overflow:hidden;background:#eceff1">`+
      `<img class="pf-img" style="width:100%;height:100%;object-fit:cover" alt=""></div>`+
      `<div class="w-row" style="margin-top:4px"><span class="meta">${photoIdx%photoList.length+1}/${photoList.length}</span><span class="meta">${esc(dir)}</span></div>`;
    show();
    photoIdx = (photoIdx+1) % photoList.length;
    clearInterval(photoTimer);
    photoTimer = setInterval(()=>{ photoIdx=(photoIdx+1)%photoList.length; show(); }, 10000);
  }catch(e){ w.querySelector(".w-big").textContent = T("フォルダを開けません"); }
  return w;
}
/* メモウィジェット */
function buildMemoWidget(key="memo"){
  const w = mkWidget(key,"📝 メモ",
    `<textarea class="w-memo" rows="5" placeholder="${T("メモを入力...")}" `+
    `style="width:100%;border:none;background:transparent;resize:vertical;font-size:12px;outline:none">${esc(wGet("tbl_w_memo_text",""))}</textarea>`);
  const ta = w.querySelector(".w-memo");
  ta.addEventListener("input", ()=>wSet("tbl_w_memo_text", ta.value));
  return w;
}
/* 地震計ウィジェット（加速度波形） */
let seismoTimer = null, seismoData = [];
function buildSeismoWidget(key="seismo"){
  const w = mkWidget(key,"📈 "+T("地震計"),
    `<div class="w-big" style="font-size:14px">0.0 <span style="font-size:10px">Gal</span></div>`+
    `<canvas class="seismo-cv" style="width:100%;height:48px;display:block;margin-top:4px"></canvas>`);
  const draw = ()=>{
    const cv = w.querySelector(".seismo-cv");
    if(!cv) return;
    const c2 = cv.getContext("2d");
    const W = cv.width = cv.clientWidth*2, H = cv.height = 96;
    c2.clearRect(0,0,W,H);
    c2.strokeStyle = "#78909c"; c2.lineWidth = 1;
    c2.beginPath(); c2.moveTo(0,H/2); c2.lineTo(W,H/2); c2.stroke();
    c2.strokeStyle = "#e53935"; c2.lineWidth = 2; c2.beginPath();
    const max = Math.max(20, ...seismoData.map(v=>Math.abs(v)), 1);
    seismoData.forEach((v,i)=>{
      const x = i/(seismoData.length-1||1)*(W-4)+2;
      const y = H/2 - (v/max)*(H/2-6);
      i===0?c2.moveTo(x,y):c2.lineTo(x,y);
    });
    c2.stroke();
  };
  const poll = async ()=>{
    try{
      const j = await (await api("/api/seismo")).json();
      seismoData = j.samples || [];
      const gal = (j.now||0)*100; // m/s² → Gal
      const big = w.querySelector(".w-big");
      if(big) big.innerHTML = `${gal.toFixed(1)} <span style="font-size:10px">Gal</span>`+
        (gal>50?` <span style="color:#e53935">${T("揺れ検知!")}</span>`:"");
      draw();
    }catch(e){}
  };
  poll();
  clearInterval(seismoTimer);
  seismoTimer = setInterval(poll, 500);
  return w;
}
/* 定期更新 */
setInterval(async ()=>{
  if(!anyWidget()) return;
  const el = document.getElementById("deskWidgets");
  const kids = el.children;
  if(widgetOn() && kids[0]){
    const nw = await buildStatsWidget();
    el.replaceChild(nw, kids[0]);
  }
}, 5000);
renderWidgets();

/* ===== browser bookmarks & settings ===== */
const BM_KEY = "tbl_bm", START_KEY = "tbl_bm_start";
function getBms(){ try{ return JSON.parse(localStorage.getItem(BM_KEY)||"[]"); }catch(e){ return []; } }
function setBms(a){ localStorage.setItem(BM_KEY, JSON.stringify(a)); renderBms(); }
function renderBms(){
  const bar = document.getElementById("bmBar");
  const bms = getBms();
  bar.innerHTML = bms.map((b,i)=>
    `<span class="bm"><a onclick="navBrowser('${String(b.url).replace(/'/g,"\\'")}')">${esc(b.name)}</a>`+
    `<i class="x" onclick="delBm(${i})">×</i></span>`).join("") +
    `<button class="bm-add" onclick="addBm()" title="現在のページをブックマーク">＋</button>`;
}
function addBm(){
  const url = document.getElementById("browserUrl").value.trim();
  if(!url || url==="about:blank"){ alert(T("先にページを開いてください")); return; }
  const name = prompt(T("ブックマーク名"), url);
  if(!name) return;
  const a = getBms();
  if(a.some(b=>b.url===url)){ alert(T("すでに登録されています")); return; }
  a.push({name:name, url:url});
  setBms(a);
}
function delBm(i){ const a=getBms(); a.splice(i,1); setBms(a); }
function openSettings(){ openWin("winSettings"); loadSettings(); }
function loadSettings(){
  document.getElementById("setStartUrl").value = localStorage.getItem(START_KEY)||"";
  document.getElementById("themeSel").value = themePref();
  document.getElementById("uiModeSel").value = localStorage.getItem("uiMode")||"auto";
  initRegionUI();
  showSetPage(localStorage.getItem("setPage")||"general");
  loadScList();
  refreshPowerBtn();
  refreshBatt();
  refreshQuake();
  loadSchedule();
  loadBackup();
  loadCollector();
  loadWallpaper();
  renderTbEdit();
  loadUsers();
  loadLinux();
  loadDevices();
  loadTotp();
  sgLoadForm();
}

/* ===== multi-device ===== */
async function loadDevices(withStatus){
  const el = document.getElementById("devList");
  if(!el) return;
  try{
    const j = await (await api("/api/devices")).json();
    const devs = j.devices || [];
    if(devs.length === 0){ el.innerHTML = `<div class="meta">登録されたデバイスはありません</div>`; return; }
    el.innerHTML = `<table style="width:100%;border-collapse:collapse;font-size:12px">`+
      `<tbody>`+devs.map((d,i)=>{
        const st = d._status;
        const stTxt = st===undefined ? `<span class="meta">未確認</span>` :
          st.ok ? `<span style="color:#2e7d32">● ${esc(st.device||d.name)} ${st.battery?"🔋"+st.battery.level+"%":""}</span>` :
          `<span style="color:#c62828">● ${esc(st.error||"offline")}</span>`;
        const stg = st&&st.ok ? fmtSize(st.freeStorage||0)+" / "+fmtSize(st.totalStorage||0) : "";
        return `<tr><td style="padding:3px 4px">${esc(d.name)}<br><span class="meta" style="font-size:10px">${esc(d.url)}</span></td>`+
          `<td style="padding:3px 4px">${stTxt}<br><span class="meta" style="font-size:10px">${stg}</span></td>`+
          `<td style="width:30px"><a href="#" style="color:#e53935" onclick="delDevice(${i});return false">×</a></td></tr>`;
      }).join("") + `</tbody></table>`;
    if(withStatus){
      document.getElementById("devMsg").textContent = T("状態を確認中...");
      const sj = await (await api("/api/devices",{method:"POST",
        headers:{"Content-Type":"application/json"},body:JSON.stringify({action:"status"})})).json();
      (sj.devices||[]).forEach(st=>{
        const idx = devs.findIndex(d=>d.url===st.url);
        if(idx>=0) devs[idx]._status = st;
      });
      document.getElementById("devMsg").textContent = "";
      loadDevices(false);
    }
  }catch(e){ el.innerHTML = `<div class="meta">取得失敗</div>`; }
}
async function addDevice(){
  const name = document.getElementById("devName").value.trim();
  const url = document.getElementById("devUrl").value.trim();
  const user = document.getElementById("devUser").value.trim();
  const pass = document.getElementById("devPass").value;
  if(!name || !url){ alert(T("名前とURLを入力してください")); return; }
  await api("/api/devices",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({action:"add",name:name,url:url,user:user,pass:pass})});
  document.getElementById("devName").value=""; document.getElementById("devUrl").value="";
  document.getElementById("devUser").value=""; document.getElementById("devPass").value="";
  loadDevices(true);
}
async function delDevice(i){
  await api("/api/devices",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({action:"del",index:i})});
  loadDevices();
}

/* ===== Alpine Linux ===== */
let linuxTimer = null;
async function loadLinux(){
  try{
    const j = await (await api("/api/linux")).json();
    const st = document.getElementById("linuxState");
    const prog = document.getElementById("linuxProg");
    const ib = document.getElementById("linuxInstallBtn");
    const ub = document.getElementById("linuxUninstallBtn");
    if(j.installed){
      st.textContent = T("インストール済み") + (j.version?" — "+j.version:"");
      ib.style.display = "none"; ub.style.display = "";
      prog.textContent = "";
      if(linuxTimer){ clearInterval(linuxTimer); linuxTimer=null; }
    }else if(j.state==="running"){
      st.textContent = T("インストール中...");
      prog.textContent = j.progress || "";
      ib.disabled = true; ub.style.display = "none";
      if(!linuxTimer) linuxTimer = setInterval(loadLinux, 2000);
    }else{
      st.textContent = j.state==="error" ? T("インストールに失敗しました") : T("未インストール") + " (" + (j.arch||"") + ")";
      prog.textContent = j.progress || "";
      ib.disabled = false; ib.style.display = ""; ub.style.display = "none";
      if(linuxTimer){ clearInterval(linuxTimer); linuxTimer=null; }
    }
  }catch(e){ document.getElementById("linuxState").textContent = T("取得に失敗しました"); }
}
async function installLinux(){
  if(!confirm(T("Alpine Linuxをインストールしますか？（約10MBダウンロード）"))) return;
  await api("/api/linux/install",{method:"POST"});
  loadLinux();
}
async function uninstallLinux(){
  if(!confirm(T("Alpine Linuxをアンインストールしますか？rootfsとprootが削除されます"))) return;
  await api("/api/linux/uninstall",{method:"POST"});
  loadLinux();
}

/* ===== user management ===== */
let ME = null;
async function loadMe(){
  try{
    const a = await (await api("/api/auth")).json();
    ME = a.user || null;
  }catch(e){}
}
function myFolderPath(){ return ME ? "/sdcard/users/" + ME : ""; }
async function openMyFolder(){
  const p = myFolderPath();
  if(!p) return;
  // 共有範囲外でも開けるよう自動で共有登録（既にあれば無害）
  try{ await api("/api/folders", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({add: p})}); }catch(e){}
  loadFiles(p);
  loadFolders();
}
async function loadUsers(){
  try{
    const a = await (await api("/api/auth")).json();
    ME = a.user || null;
    document.getElementById("userMe").textContent =
      T("ログイン: ") + (ME ? ME + (a.role === "admin" ? T("（管理者）") : T("（ユーザー）")) : T("なし（認証OFFまたは未ログイン）"));
    const r = await api("/api/users");
    const tb = document.getElementById("userList");
    if(r.status === 403){
      tb.innerHTML = `<tr><td class="meta">ユーザー管理は管理者のみ</td></tr>`;
      return;
    }
    const d = await r.json();
    G_ENABLED = !!a.google;
    tb.innerHTML = (d.users||[]).map(u=>
      `<tr><td>${esc(u.name)}${u.name===ME?"（自分）":""}</td>`+
      `<td style="width:70px">${u.role==="admin"?T("管理者"):T("ユーザー")}</td>`+
      `<td style="font-size:11px">${u.google
        ? `<span title="${esc(u.google)}">🔗 ${esc(u.google)}</span> `+
          `<a href="#" style="color:#e53935" onclick="ungoogleUser('${esc(u.name)}');return false">${T("連携解除")}</a>`
        : (G_ENABLED ? `<a href="#" style="color:var(--acc)" onclick="googleLinkUser('${esc(u.name)}');return false">${T("Google連携")}</a>` : "")}`+
      `</td>`+
      `<td style="width:30px">${u.name===ME?"":`<a href="#" style="color:#e53935" onclick="delUser('${esc(u.name)}');return false">×</a>`}</td></tr>`
    ).join("") || `<tr><td class="meta">ユーザーがいません</td></tr>`;
  }catch(e){}
}
async function addUser(){
  const name = document.getElementById("uName").value.trim();
  const pass = document.getElementById("uPass").value;
  const role = document.getElementById("uRole").value;
  if(!name || !pass){ alert(T("ユーザー名とパスワードを入力してください")); return; }
  const r = await api("/api/users", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({action:"add", name:name, pass:pass, role:role})});
  if(!r.ok){ const j=await r.json().catch(()=>({})); alert(j.error||T("追加に失敗しました")); return; }
  document.getElementById("uName").value = ""; document.getElementById("uPass").value = "";
  loadUsers();
}
async function delUser(name){
  if(!confirm(name + T(" を削除しますか？"))) return;
  const r = await api("/api/users", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({action:"remove", name:name})});
  if(!r.ok){ const j=await r.json().catch(()=>({})); alert(j.error||T("削除に失敗しました")); }
  loadUsers();
}
async function changeMyPass(){
  const pass = document.getElementById("uNewPass").value;
  if(!ME){ alert(T("ログインしていません")); return; }
  if(!pass){ alert(T("新しいパスワードを入力してください")); return; }
  const r = await api("/api/users", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({action:"pass", name:ME, pass:pass})});
  if(r.ok){ document.getElementById("uNewPass").value = ""; alert(T("パスワードを変更しました")); }
  else { const j=await r.json().catch(()=>({})); alert(j.error||T("変更に失敗しました")); }
}
let G_ENABLED = false;
let G_FLOW = null, G_TIMER = null, G_TARGET = null;
async function googleLinkUser(name){
  G_TARGET = name;
  const r = await fetch("/api/auth/google/start", {method:"POST",
    headers:{"Content-Type":"application/json"},
    body: JSON.stringify({purpose:"link:"+name})});
  const j = await r.json().catch(()=>({}));
  if(!r.ok){ alert(j.error||T("Googleログインを開始できません")); return; }
  G_FLOW = j.flow;
  document.getElementById("gCode").textContent = j.userCode||"";
  const a = document.getElementById("gUrl");
  a.href = j.verificationUrl||"https://www.google.com/device";
  a.textContent = j.verificationUrl||"google.com/device";
  document.getElementById("gStatus").textContent = T("認証を待っています…");
  document.getElementById("gOverlay").classList.remove("hidden");
  pollGLink(j.interval||5);
}
async function pollGLink(iv){
  if(!G_FLOW) return;
  let j = {};
  try{ j = await (await fetch("/api/auth/google/poll?flow="+encodeURIComponent(G_FLOW))).json(); }
  catch(e){ G_TIMER = setTimeout(()=>pollGLink(iv), 6000); return; }
  if(j.status==="pending"){ G_TIMER = setTimeout(()=>pollGLink((j.interval||iv)+(j.slowDown?5:0)), ((j.interval||iv)+(j.slowDown?5:0))*1000); return; }
  document.getElementById("gOverlay").classList.add("hidden");
  G_FLOW = null; if(G_TIMER){clearTimeout(G_TIMER);G_TIMER=null;}
  if(j.status==="ok"){ loadUsers(); }
  else { alert(T("Google連携に失敗しました") + " (" + (j.status||"error") + ")"); }
}
function googleLinkCancel(){
  document.getElementById("gOverlay").classList.add("hidden");
  G_FLOW = null; if(G_TIMER){clearTimeout(G_TIMER);G_TIMER=null;}
}
async function ungoogleUser(name){
  if(!confirm(T("Google連携を解除しますか？") + "\n" + name)) return;
  const r = await api("/api/users", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({action:"ungoogle", name:name})});
  if(!r.ok){ const j=await r.json().catch(()=>({})); alert(j.error||T("解除に失敗しました")); }
  loadUsers();
}
async function logoutUser(){
  await api("/api/logout", {method:"POST"});
  location.href = "/login";
}

async function openAbout(){
  openWin("winAbout");
  try{
    const j = await (await api("/api/about")).json();
    document.getElementById("aboutVer").textContent =
      "Version " + j.version + " (Build " + j.build + ")";
    const ram = j.ramMB >= 1024 ? (j.ramMB/1024).toFixed(1)+" GB" : j.ramMB+" MB";
    document.getElementById("aboutInfo").innerHTML = [
      [T("デバイス名"), j.device],
      [T("モデル"), j.model],
      ["Android", j.android + " (SDK " + j.sdk + ")"],
      [T("メモリ"), ram],
    ].map(r=>`<tr><td>${r[0]}</td><td style="text-align:left">${esc(r[1]||"-")}</td></tr>`).join("");
  }catch(e){}
}

async function factoryReset(){
  if(!confirm(T("本当に初期化しますか？\n\nユーザー・設定・壁紙・ショートカット等が全て消え、初期設定画面に戻ります。\n/sdcard以下の個人ファイルは削除されません。"))) return;
  if(!confirm(T("最終確認: この操作は取り消せません。続行しますか？"))) return;
  try{
    const r = await api("/api/reset", {method:"POST"});
    if(!r.ok){ alert(T("初期化に失敗しました（管理者権限が必要です）")); return; }
  }catch(e){ alert(T("初期化に失敗しました: ")+e.message); return; }
  try{ localStorage.clear(); }catch(e){}
  location.href = "/login?setup=1";
}

/* ===== wallpaper ===== */
let wallImgUrl = "";
async function applyWallImage(){
  const d = document.getElementById("desktop");
  if(wallImgUrl){
    d.style.backgroundImage = "url(" + wallImgUrl + ")";
  }else{
    d.style.backgroundImage = "";
  }
}
async function loadWallpaper(){
  try{
    const j = await (await api("/api/wallpaper")).json();
    document.getElementById("wallState").textContent =
      j.hasImage ? T("壁紙: 画像あり（Web＋タブレット共通）") : T("壁紙: なし");
    if(j.hasImage){
      const r = await api("/api/wallpaper?img=1");
      const b = await r.blob();
      if(wallImgUrl) URL.revokeObjectURL(wallImgUrl);
      wallImgUrl = URL.createObjectURL(b);
      applyWallImage();
    }
  }catch(e){}
}
async function uploadWallpaper(input){
  const f = input.files && input.files[0];
  if(!f) return;
  input.value = "";
  try{
    const r = await api("/api/wallpaper", {method:"POST",
      headers:{"Content-Type": f.type || "image/jpeg"}, body: f});
    if(!r.ok){ alert(T("壁紙の設定に失敗しました")); return; }
    await loadWallpaper();
    alert(T("壁紙を設定しました（Web＋タブレット）"));
  }catch(e){ alert(T("壁紙の設定に失敗しました")); }
}
async function clearWallpaper(){
  await api("/api/wallpaper", {method:"POST",
    headers:{"Content-Type":"application/json"}, body:'{"clear":true}'});
  wallImgUrl = "";
  applyWallImage();
  loadWallpaper();
}

/* ===== taskbar customize ===== */
const TB_IDS = ["tbFiles","tbMemo","tbTerm","tbLinux","tbConsole","tbApps",
  "tbScreen","tbTask","tbBrowser","tbSettings","tbPy","tbMc","tbNotif",
  "tbVnc","tbQr","tbQrSend","themeBtn","tbInbox"];
const TB_KEY = "tbLayout";
const TB_ICON = {tbFiles:"file",tbMemo:"memo",tbTerm:"term",tbLinux:"linux",
  tbConsole:"console",tbApps:"apps",tbScreen:"screen",tbTask:"task",
  tbBrowser:"browser",tbSettings:"settings",tbPy:"python",tbMc:"mc",
  tbNotif:"notif",tbVnc:"vnc",tbQr:"qr",tbQrSend:"qr",themeBtn:"moon",
  tbInbox:"inbox",tbUpload:"file",tbFolder:"file"};
function prepTbButtons(){
  document.querySelectorAll("#tbBtns .tb-btn").forEach(b=>{
    if(b.dataset.prep) return;
    b.dataset.prep = "1";
    const icon = TB_ICON[b.id];
    if(icon){
      const img = document.createElement("img");
      img.className = "tbi"; img.src = "icons/" + icon + ".svg"; img.alt = "";
      b.prepend(img);
    }
    [...b.childNodes].forEach(n=>{
      if(n.nodeType === 3 && n.textContent.trim()){
        const s = document.createElement("span");
        s.className = "tb-lbl"; s.textContent = n.textContent;
        n.replaceWith(s);
      }
    });
  });
}
function tbLayout(){
  try{ return JSON.parse(localStorage.getItem(TB_KEY)) || {}; }catch(e){ return {}; }
}
function saveTbLayout(l){ localStorage.setItem(TB_KEY, JSON.stringify(l)); }
function applyTbLayout(){
  const l = tbLayout();
  const bar = document.getElementById("taskbar");
  const sep = bar.querySelector(".sep");
  const custom = document.getElementById("tbCustom");
  const hidden = l.hidden || [];
  const order = (l.order && l.order.length ? l.order.slice() : TB_IDS.slice());
  TB_IDS.forEach(id=>{ if(!order.includes(id)) order.push(id); });
  const pinned = l.pinned || TB_IDS.slice();
  const show = new Set(order.filter(id=>pinned.includes(id) && !hidden.includes(id)));
  const frag = document.createDocumentFragment();
  order.forEach(id=>{
    const el = document.getElementById(id);
    if(!el) return;
    el.style.display = show.has(id) ? "" : "none";
    frag.appendChild(el);
  });
  custom.innerHTML = (l.custom||[]).map((c,i)=>
    `<button class="tb-btn" data-ci="${i}" data-url="${esc(c.url)}" onclick="openBrowser('${String(c.url).replace(/'/g,"\\'")}')"><img class="tbi" src="icons/apps.svg" alt=""><span class="tb-lbl">${esc(T(c.label))}</span></button>`+
    `<button class="tb-btn" data-ci="${i}" style="padding:0 8px;font-size:14px" title="削除" onclick="delTbCustom(${i})">×</button>`
  ).join("");
  frag.appendChild(custom);
  sep.parentNode.insertBefore(frag, sep);
  bar.classList.toggle("icononly", !!l.iconOnly);
}
function renderTbEdit(){
  const l = tbLayout();
  const pinned = l.pinned || TB_IDS.slice();
  const order = (l.order && l.order.length ? l.order.slice() : TB_IDS.slice());
  const hidden = l.hidden || [];
  const sortedPinned = order.filter(id=>pinned.includes(id) && document.getElementById(id));
  const unpinned = TB_IDS.filter(id=>!pinned.includes(id) && document.getElementById(id));
  const row = (id,i,total)=>{
    const label = (document.getElementById(id).textContent||"").trim() || id;
    const isPinned = pinned.includes(id);
    let h = "<tr" + (isPinned ? "" : " style='opacity:.55'") + "><td>" +
      (isPinned ? "\u{1F4CC}" : "\u2606") + " " + esc(label) + "</td>" +
      "<td style='width:80px;text-align:center'>" +
      "<button class='mini' onclick='tbPin(\"" + id + "\")'>" +
      (isPinned ? "外す" : "ピン") + "</button>";
    if(isPinned){
      h += "<button class='mini'" + (i===0?" disabled":"") +
        " onclick='tbMove(\"" + id + "\",-1)'>↑</button>";
      h += "<button class='mini'" + (i===total-1?" disabled":"") +
        " onclick='tbMove(\"" + id + "\",1)'>↓</button>";
    }
    return h + "</td></tr>";
  };
  document.getElementById("tbEditList").innerHTML =
    sortedPinned.map((id,i)=>row(id,i,sortedPinned.length)).join("") +
    unpinned.map(id=>row(id,-1,0)).join("");
  document.getElementById("tbIconOnly").checked = !!l.iconOnly;
  document.getElementById("wStatsChk").checked = widgetOn();
  document.getElementById("wSeismoChk").checked = wGet("tbl_w_seismo","0")==="1";
  document.querySelectorAll(".wcnt").forEach(sel=>{
    const n = wCount(sel.dataset.t);
    sel.innerHTML = "";
    for(let i=0;i<=4;i++) sel.innerHTML += `<option value="${i}"${i===n?" selected":""}>${i}</option>`;
  });
  document.getElementById("wWeatherChk").checked = wCount("weather")>0;
  document.getElementById("wCalChk").checked = wCount("cal")>0;
  document.getElementById("wPhotoChk").checked = wCount("photo")>0;
  document.getElementById("wMemoChk").checked = wCount("memo")>0;
  document.getElementById("wTimerChk").checked = wCount("timer")>0;
  document.getElementById("wBoardChk").checked = wCount("board")>0;
  document.getElementById("wBoardPath").value = wGet("tbl_w_board_path","");
  document.getElementById("wBoardOpt").style.display = wCount("board")>0?"block":"none";
  document.getElementById("wAlertChk").checked = wGet("tbl_w_alert","0")==="1";
  const ac = localStorage.getItem("tbl_accent");
  if(ac){ const ai=document.getElementById("accentColor"); if(ai) ai.value=ac; }
  document.getElementById("wMemoText").value = wGet("tbl_w_memo_text","");
  document.getElementById("wMemoOpt").style.display = wGet("tbl_w_memo","0")==="1"?"block":"none";
  document.getElementById("idleSel").value = wGet("tbl_idle_min","0");
  document.getElementById("wCity").value = wGet("tbl_w_city","Tokyo");
  document.getElementById("wPhotoPath").value = wGet("tbl_w_photo_path","/sdcard/DCIM/Camera");
  document.getElementById("wWeatherOpt").style.display = wGet("tbl_w_weather","0")==="1"?"block":"none";
  document.getElementById("wPhotoOpt").style.display = wGet("tbl_w_photo","0")==="1"?"block":"none";
  document.getElementById("wScale").value = wGet("tbl_w_scale","1");
  document.getElementById("wOpacity").value = wGet("tbl_w_opacity","82");
  document.getElementById("tbCustomList").innerHTML = (l.custom||[]).map((c,i)=>
    `<tr><td>${esc(c.label)}</td><td class="meta" style="font-size:11px">${esc(c.url)}</td>`+
    `<td style="width:30px"><a href="#" style="color:#e53935" onclick="delTbCustom(${i});return false">×</a></td></tr>`
  ).join("") || `<tr><td class="meta">カスタムボタンはありません</td></tr>`;
}
function tbPin(id){
  const l = tbLayout();
  l.pinned = l.pinned || TB_IDS.slice();
  const i = l.pinned.indexOf(id);
  if(i >= 0) l.pinned.splice(i,1); else l.pinned.push(id);
  saveTbLayout(l); applyTbLayout(); renderTbEdit();
}
function tbIconOnly(v){
  const l = tbLayout();
  l.iconOnly = v;
  saveTbLayout(l); applyTbLayout();
}
function tbToggle(id, vis){
  const l = tbLayout();
  l.hidden = l.hidden || [];
  if(vis) l.hidden = l.hidden.filter(x=>x!==id);
  else if(!l.hidden.includes(id)) l.hidden.push(id);
  saveTbLayout(l); applyTbLayout(); renderTbEdit();
}
function tbMove(id, dir){
  const l = tbLayout();
  const o = (l.order && l.order.length ? l.order.slice() : TB_IDS.slice());
  const i = o.indexOf(id), j = i + dir;
  if(i < 0 || j < 0 || j >= o.length) return;
  [o[i], o[j]] = [o[j], o[i]];
  l.order = o; saveTbLayout(l); applyTbLayout(); renderTbEdit();
}
function addTbCustom(){
  const label = document.getElementById("tbCLabel").value.trim();
  let url = document.getElementById("tbCUrl").value.trim();
  if(!label || !url) return;
  if(!/^https?:\/\//.test(url)) url = "https://" + url;
  const l = tbLayout();
  l.custom = l.custom || [];
  l.custom.push({label: label.slice(0,20), url: url.slice(0,300)});
  saveTbLayout(l);
  document.getElementById("tbCLabel").value = "";
  document.getElementById("tbCUrl").value = "";
  applyTbLayout(); renderTbEdit();
}
function delTbCustom(i){
  const l = tbLayout();
  (l.custom||[]).splice(i,1);
  saveTbLayout(l); applyTbLayout(); renderTbEdit();
}

/* ===== start menu ===== */
const SM_ITEMS = [
  ["file","ファイル","openWin('winFiles')"],
  ["memo","共有メモ","openWin('winClip')"],
  ["clipboard","クリップボード","openWin('winClipHist');loadClipHist()"],
  ["term","ターミナル","openWin('winTerm')"],
  ["linux","Linux","openLinux()"],
  ["console","コンソール","openConsole()"],
  ["apps","アプリ","openWin('winApps');loadApps()"],
  ["screen","画面","openWin('winScreen');startScreen()"],
  ["task","タスク","openWin('winTask');loadProcs()"],
  ["browser","ブラウザ","openBrowser('')"],
  ["settings","設定","openWin('winSettings');loadSettings()"],
  ["python","Python","openPy()"],
  ["mc","MCサーバー","openWin('winMc');mcRefresh()"],
  ["notif","通知","openNotif()"],
  ["inbox","受信ボックス","openWin('winInbox');loadInbox()"],
  ["vnc","VNC","openVnc()"],
  ["qr","QRコード","showQr()"],
  ["qr","QR送信","showQr('send')"],
  ["music","音楽","openWin('winMusic');muLoad()"],
  ["qr","QRツール","openWin('winQr');qrMake()"],
  ["memo","ToDo","openWin('winTodo');todoLoad()"],
  ["file","ダウンロード","openWin('winDl');dlLoad()"],
  ["settings","ダッシュボード","toggleDashboard()"],
  ["quake","地震監視","openQuake()"],
  ["about","SevTabOSについて","openAbout()"],
];
/* ===== recent apps ===== */
const RECENT_KEY = "smRecent";
function getRecent(){
  try{ return JSON.parse(localStorage.getItem(RECENT_KEY))||[]; }catch(e){ return []; }
}
function noteRecent(label, act, icon){
  if(!label || !act) return;
  const list = getRecent().filter(r=>r.label!==label);
  list.unshift({label:label, act:act, icon:icon||"apps"});
  localStorage.setItem(RECENT_KEY, JSON.stringify(list.slice(0,6)));
}
function renderRecents(){
  const wrap = document.getElementById("smRecentWrap");
  const box = document.getElementById("smRecent");
  const list = getRecent();
  box.innerHTML = list.map((r,i)=>
    `<button class="sm-recent" data-i="${i}">`+
    `<img src="icons/${esc(r.icon)}.svg" alt="">`+
    `<span>${esc(T(r.label))}</span></button>`
  ).join("");
  box.querySelectorAll(".sm-recent").forEach(b=>{
    b.onclick = ()=>{
      const r = getRecent()[+b.dataset.i];
      if(r){ closeStart(); try{ new Function(r.act)(); }catch(e){} }
    };
  });
  wrap.style.display = list.length ? "" : "none";
}
function fillSmUser(){
  const n = ME || T("ゲスト");
  document.getElementById("smAvatar").textContent = n.charAt(0).toUpperCase();
  document.getElementById("smUserName").textContent = n;
}
async function smLogout(){
  if(!confirm(T("ログアウトしますか？"))) return;
  try{ await api("/api/logout", {method:"POST"}); }catch(e){}
  location.href = "/login";
}
function runAct(act){
  closeStart();
  try{ new Function(act)(); }catch(e){ console.log(e); }
}
function smRunItem(it){ noteRecent(it[1], it[2], it[0]); runAct(it[2]); }
let smBuilt = false;
function buildSmGrid(){
  const grid = document.getElementById("smGrid");
  const customs = (tbLayout().custom||[]);
  grid.innerHTML = SM_ITEMS.map((it,i)=>
    `<button class="sm-tile" data-name="${esc(T(it[1]))}">`+
    `<img src="icons/${it[0]}.svg" alt="">`+
    `<span>${esc(T(it[1]))}</span></button>`
  ).join("") + customs.map((c,i)=>
    `<button class="sm-tile" data-name="${esc(c.label)}">`+
    `<img src="icons/browser.svg" alt="">`+
    `<span>${esc(T(c.label))}</span></button>`
  ).join("");
  grid.querySelectorAll(".sm-tile").forEach((t,i)=>{
    t.onclick = ()=>{
      if(i < SM_ITEMS.length) smRunItem(SM_ITEMS[i]);
      else {
        const c = customs[i-SM_ITEMS.length];
        if(c){ noteRecent(c.label, "openBrowser('" + String(c.url).replace(/'/g,"\\'") + "')", "browser"); runAct("openBrowser('" + String(c.url).replace(/'/g,"\\'") + "')"); }
      }
    };
  });
}
function refreshSmDynamic(){
  renderRecents();
  loadMe().then(fillSmUser);
}
function renderStart(){
  if(!smBuilt){ buildSmGrid(); smBuilt = true; }
  refreshSmDynamic();
  document.getElementById("smQ").value = "";
  smFilter();
}
let smSearchTimer = null;
function smFilter(){
  const q = (document.getElementById("smQ").value||"").toLowerCase();
  let visible = 0;
  document.querySelectorAll("#smGrid .sm-tile").forEach(t=>{
    const hit = !q || (t.dataset.name||"").toLowerCase().includes(q);
    t.style.display = hit ? "" : "none";
    if(hit) visible++;
  });
  document.getElementById("smEmpty").style.display = visible ? "none" : "block";
  // ファイル検索（2文字以上、300msデバウンス）
  clearTimeout(smSearchTimer);
  smSearchTimer = setTimeout(()=>smFileSearch(q), 300);
}
let smSearchSeq = 0;
async function smFileSearch(q){
  const sec = document.getElementById("smFileSec");
  const box = document.getElementById("smFiles");
  if(q.length < 2){
    sec.style.display = "none"; box.innerHTML = ""; return;
  }
  const seq = ++smSearchSeq;
  const contentMode = document.getElementById("smContent")?.checked ? "&content=1" : "";
  try{
    const j = await (await api("/api/search?q="+encodeURIComponent(q)+contentMode)).json();
    if(seq !== smSearchSeq) return;
    const contentHits = j.content || [];
    const list = (j.results || []).concat(contentHits);
    sec.style.display = list.length ? "" : "none";
    if(list.length) document.getElementById("smEmpty").style.display = "none";
    box.innerHTML = list.map((f,i)=>
      `<div class="sm-file" data-i="${i}" style="display:flex;align-items:center;gap:8px;padding:6px 8px;border-radius:6px;cursor:pointer;font-size:12px">`+
      `<span style="font-size:16px">${f.dir?"📁":"📄"}</span>`+
      `<span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${f.snippet?`<span class="meta" style="color:#888">…${esc(f.snippet)}… </span>`:""}${esc(f.name)}</span>`+
      `<span class="meta" style="font-size:10px">${esc((f.apath||f.path||"").split("/").slice(0,-1).join("/"))}</span></div>`
    ).join("");
    box.querySelectorAll(".sm-file").forEach(el=>{
      el.onclick = ()=>{
        const f = list[+el.dataset.i];
        closeStart();
        if(f.dir){ openWin("winFiles"); loadFiles(f.path); }
        else previewFile(f.path, f.name);
      };
    });
    box.querySelectorAll(".sm-file").forEach(el=>{
      el.onmouseenter = ()=>el.style.background="#e5f1fb";
      el.onmouseleave = ()=>el.style.background="";
    });
  }catch(e){ sec.style.display="none"; box.innerHTML=""; }
}
function toggleStart(){
  const m = document.getElementById("startMenu");
  const open = !m.classList.contains("open");
  if(open) renderStart();
  m.classList.toggle("open", open);
}
function closeStart(){ document.getElementById("startMenu").classList.remove("open"); }
document.addEventListener("click", e=>{
  const m = document.getElementById("startMenu");
  if(m.classList.contains("open") && !m.contains(e.target) && !e.target.closest("#tbStart")) closeStart();
});
document.addEventListener("keydown", e=>{ if(e.key==="Escape") closeStart(); });

/* ===== dark theme ===== */
function themePref(){ return localStorage.getItem("theme") || "auto"; }
function applyTheme(){
  const t = themePref();
  const dark = t === "dark" ||
    (t === "auto" && matchMedia("(prefers-color-scheme: dark)").matches);
  document.body.classList.toggle("dark", dark);
}
function setTheme(v){
  localStorage.setItem("theme", v);
  applyTheme();
}
function toggleTheme(){
  const dark = !document.body.classList.contains("dark");
  localStorage.setItem("theme", dark ? "dark" : "light");
  applyTheme();
}
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", applyTheme);
applyTheme();

/* ===== schedule power ===== */
let SCHED_JOBS = [];
const JOB_NAMES = {collectorUpload:T("収集データを送信"), collectorSample:T("メトリクスを記録"),
  notifClear:T("通知履歴をクリア"), emptyTrash:T("ゴミ箱を空にする"),
  reboot:T("再起動"), shutdown:T("シャットダウン")};
const EVERY_NAMES = {day:T("毎日"), hour:T("毎時"), week:T("毎週")};
const DOW_NAMES = [T("日"),T("月"),T("火"),T("水"),T("木"),T("金"),T("土")];
function renderSchedJobs(){
  const el = document.getElementById("schedJobs");
  if(!el) return;
  el.innerHTML = SCHED_JOBS.map((j,i)=>{
    const ev = j.every||"day";
    const label = ev==="hour" ? `${T("毎時")} ${(j.time||"").split(":")[1]||"00"}${T("分")}`
      : ev==="week" ? `${T("毎週")}${DOW_NAMES[j.dow??0]||""}${T("曜")} ${j.time||""}`
      : `${j.time||""}`;
    const cond = j.cond||{};
    const condTxt = [cond.batBelow?`⚡${cond.batBelow}%↓`:"", cond.cpuAbove?`🖥${cond.cpuAbove}%↑`:""].filter(Boolean).join(" ");
    return `<div style="display:flex;gap:6px;align-items:center;padding:3px 0">`+
    `<b style="width:110px">${esc(label)}</b>`+
    `<span style="flex:1">${esc(JOB_NAMES[j.action]||j.action)}${condTxt?` <span class="meta">[${condTxt}]</span>`:""}</span>`+
    `<label class="meta"><input type="checkbox" ${j.enabled!==false?"checked":""} onchange="SCHED_JOBS[${i}].enabled=this.checked;saveSchedJobs()"> ${T("有効")}</label>`+
    `<button class="mini danger" onclick="SCHED_JOBS.splice(${i},1);renderSchedJobs();saveSchedJobs()">×</button></div>`;
  }).join("") || `<div class="meta">定期タスクはありません</div>`;
}
function renderSchedLog(log){
  const el = document.getElementById("schedLog");
  if(!el) return;
  const lines = (log||[]).slice(0,15).map(l=>{
    const t = l.at ? new Date(l.at).toLocaleString() : "";
    const nm = JOB_NAMES[l.action]||l.action||"?";
    return `<div>${esc(t)} ${esc(nm)} ${l.ok?'<span style="color:#2e7d32">✓</span>':'<span style="color:#e53935">✗</span>'}</div>`;
  }).join("");
  el.innerHTML = lines ? `<div class="meta" style="margin-bottom:2px">実行ログ（最新${Math.min(15,(log||[]).length)}件）</div>`+lines : "";
}
async function saveSchedJobs(){
  await api("/api/schedule", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({jobs: SCHED_JOBS})});
}
function addSchedJob(){
  const t = document.getElementById("jobTime").value;
  const a = document.getElementById("jobAction").value;
  const every = document.getElementById("jobEvery").value;
  const dow = parseInt(document.getElementById("jobDow").value);
  if(!t && every!=="hour") return;
  const cond = {};
  const bat = parseInt(document.getElementById("jobBatBelow").value);
  const cpu = parseInt(document.getElementById("jobCpuAbove").value);
  if(!isNaN(bat) && bat>0) cond.batBelow = bat;
  if(!isNaN(cpu) && cpu>0) cond.cpuAbove = cpu;
  const job = {id: Date.now().toString(36), time:t||"00:00",
    every:every, dow:dow, action:a, enabled:true};
  if(Object.keys(cond).length) job.cond = cond;
  SCHED_JOBS.push(job);
  document.getElementById("jobBatBelow").value = "";
  document.getElementById("jobCpuAbove").value = "";
  renderSchedJobs(); saveSchedJobs();
}
async function loadSchedule(){
  try{
    const j = await (await api("/api/schedule")).json();
    document.getElementById("schedReboot").value = j.reboot || "";
    const p = (j.dim || "").split("-");
    document.getElementById("schedDimS").value = (p[0]||"").trim();
    document.getElementById("schedDimE").value = (p[1]||"").trim();
    try{ SCHED_JOBS = JSON.parse(j.jobs||"[]"); }catch(e){ SCHED_JOBS = []; }
    renderSchedJobs();
    renderSchedLog(j.log);
  }catch(e){}
}
async function saveSchedule(){
  const rb = document.getElementById("schedReboot").value;
  const s = document.getElementById("schedDimS").value;
  const e = document.getElementById("schedDimE").value;
  const dim = (s && e) ? (s + "-" + e) : "";
  await api("/api/schedule", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({reboot: rb, dim: dim})});
  alert(T("保存しました"));
}
async function clearReboot(){
  document.getElementById("schedReboot").value = "";
  await api("/api/schedule", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({reboot: ""})});
}

/* ===== backup ===== */
async function loadBackup(){
  try{
    const j = await (await api("/api/backup")).json();
    const b = document.getElementById("backupBtn");
    b.textContent = j.enabled ? T("バックアップ: ON（タップでOFF）") : T("バックアップ: OFF（タップでON）");
    b.style.color = j.enabled ? "#2e7d32" : "";
    document.getElementById("backupInt").value = j.intervalMin;
    if (document.activeElement.id !== "backupSrc")
      document.getElementById("backupSrc").value = (j.sources||[]).join("\n");
    const last = j.lastMsg ? (T(" / 最終: ") + j.lastMsg) : "";
    document.getElementById("backupInfo").textContent =
      T("USB: ") + (j.usb || T("未接続")) + last;
  }catch(e){}
}
async function toggleBackup(){
  let cur = false;
  try{ cur = (await (await api("/api/backup")).json()).enabled; }catch(e){}
  await api("/api/backup", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({enabled: !cur})});
  loadBackup();
}
async function saveBackup(){
  const intervalMin = parseInt(document.getElementById("backupInt").value)||360;
  const sources = document.getElementById("backupSrc").value;
  await api("/api/backup", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({intervalMin: intervalMin, sources: sources})});
  alert(T("保存しました"));
  loadBackup();
}
async function runBackup(){
  const r = await api("/api/backup", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({run: true})});
  const j = await r.json();
  alert(T("結果: ") + (j.result || ""));
  loadBackup();
}
/* ===== data collector ===== */
async function loadCollector(){
  try{
    const j = await (await api("/api/collector")).json();
    const b = document.getElementById("collectBtn");
    if (b) {
      b.textContent = j.enabled ? T("収集: ON（タップでOFF）") : T("収集: OFF（タップでON）");
      b.style.color = j.enabled ? "#2e7d32" : "";
    }
    const sec = document.getElementById("collectSec");
    if (sec && document.activeElement !== sec) sec.value = j.sec;
    const url = document.getElementById("collectUrl");
    if (url && document.activeElement !== url) url.value = j.url || "";
    const td = document.getElementById("trashDays");
    if (td && document.activeElement !== td) td.value = j.trashDays ?? 0;
    const files = j.files || [];
    const mb = (j.bytes/1048576).toFixed(2);
    const lu = j.lastUpload ? new Date(j.lastUpload).toLocaleString() : "-";
    document.getElementById("collectInfo").textContent =
      T("ファイル: ") + files.length + " / " + mb + " MB" +
      (j.uploading ? " / " + T("送信中...") : "") +
      " / " + T("最終送信: ") + lu;
    document.getElementById("collectErr").textContent = j.lastError ? ("Error: " + j.lastError) : "";
    document.getElementById("collectFiles").innerHTML = files.map(f=>
      `<div style="padding:2px 0"><a href="/api/collector/file?name=${encodeURIComponent(f.name)}">${esc(f.name)}</a>`+
      ` <span class="meta">${(f.size/1024).toFixed(1)}KB / ${f.lines>=0?f.lines+"行":"-"} / 送信済 ${(f.uploaded/1024).toFixed(1)}KB</span></div>`
    ).join("");
    const ad = document.getElementById("collectAutoDl");
    if (ad) { ad.checked = localStorage.getItem("collectAutoDl") === "1"; if(ad.checked) setAutoDl(true); }
  }catch(e){}
}
function dlCollectorZip(){
  // ZIPをブラウザのダウンロードフォルダへ（URL入力・スクリプト不要）
  const a = document.createElement("a");
  a.href = "/api/collector/zip";
  a.download = "collector-data.zip";
  document.body.appendChild(a);
  a.click();
  a.remove();
}
function setCollectorToThisPC(){
  // 今この設定画面を開いているPCのIPを送信先に自動入力（レシーバー起動が前提）
  api("/api/collector").then(r=>r.json()).then(j=>{
    const ip = j.clientIp || "";
    if(!ip || ip.startsWith("127.")){
      alert(T("このPCのアドレスを取得できませんでした"));
      return;
    }
    document.getElementById("collectUrl").value = "http://" + ip + ":8790";
    alert(T("送信先URLを入力しました。保存ボタンを押してください") + "\nhttp://" + ip + ":8790");
  }).catch(()=>alert(T("取得に失敗しました")));
}
let COLLECT_TIMER = null;
function setAutoDl(on){
  localStorage.setItem("collectAutoDl", on ? "1" : "0");
  if(COLLECT_TIMER){ clearInterval(COLLECT_TIMER); COLLECT_TIMER = null; }
  if(on){
    COLLECT_TIMER = setInterval(()=>{
      api("/api/collector").then(r=>r.json()).then(j=>{
        if((j.files||[]).length > 0) dlCollectorZip();
      }).catch(()=>{});
    }, 10*60*1000);
  }
}
async function toggleCollector(){
  let cur = false;
  try{ cur = (await (await api("/api/collector")).json()).enabled; }catch(e){}
  await api("/api/collector", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({enabled: !cur})});
  loadCollector();
}
async function saveCollector(){
  const sec = parseInt(document.getElementById("collectSec").value)||60;
  const url = document.getElementById("collectUrl").value;
  await api("/api/collector", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({sec: sec, url: url})});
  alert(T("保存しました"));
  loadCollector();
}
async function collectorUpload(){
  await api("/api/collector", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({action:"upload"})});
  setTimeout(loadCollector, 1500);
}
async function collectorSample(){
  await api("/api/collector", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({action:"sample"})});
  loadCollector();
}
async function collectorClear(){
  if(!confirm(T("収集データを全て削除しますか？"))) return;
  await api("/api/collector/clear", {method:"POST"});
  loadCollector();
}
async function saveTrashDays(){
  const v = parseInt(document.getElementById("trashDays").value);
  if(isNaN(v) || v < 0){ document.getElementById("trashDaysMsg").textContent = T("0以上の数値を入力"); return; }
  await api("/api/collector", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({trashDays: v})});
  document.getElementById("trashDaysMsg").textContent = T("保存しました");
  setTimeout(()=>document.getElementById("trashDaysMsg").textContent="", 2000);
}
async function refreshQuake(){
  try{
    const j = await (await api("/api/quake")).json();
    const b = document.getElementById("quakeBtn");
    b.textContent = j.enabled ? T("地震通知: ON（タップでOFF）") : T("地震通知: OFF（タップでON）");
    b.style.color = j.enabled ? "#c62828" : "";
    // 居住地域（日本以外ならEEW無効）
    const isJP = (j.region || "JP") === "JP";
    const rs = document.getElementById("regionSel");
    if (rs && document.activeElement !== rs) rs.value = isJP ? "JP" : "OTHER";
    const rn = document.getElementById("regionNote");
    if (rn) rn.textContent = isJP
      ? T("EEW（緊急地震速報）は日本国内のみ有効です。日本以外を選ぶと自動的に無効になります")
      : T("EEWは無効です（居住地域が日本以外に設定されています）");
    const eb = document.getElementById("eewBtn");
    if (eb) {
      eb.disabled = !isJP;
      eb.style.opacity = isJP ? "" : "0.45";
      eb.textContent = !isJP ? T("EEW警報音: 無効（海外）")
        : (j.eewSound ? T("EEW警報音: ON（タップでOFF）") : T("EEW警報音: OFF（タップでON）"));
      eb.style.color = isJP && j.eewSound ? "#c62828" : "";
      const er = document.getElementById("eewRegions");
      if (er) { er.disabled = !isJP; if (document.activeElement !== er) er.value = j.eewRegions || ""; }
    }
    const l = j.last;
    let ws = j.ws ? T("WebSocket接続中") : T("WebSocket未接続（ポーリング監視中）");
    if (j.wsStale) ws += " " + T("（データ無通信）");
    if (j.pollAt) ws += " / " + T("気象庁") + " " + new Date(j.pollAt).toLocaleTimeString();
    else if (j.pollErr) ws += " / " + T("気象庁") + " ERR: " + j.pollErr;
    document.getElementById("quakeWs").textContent = ws;
    window.__quakeAlertLvl = j.alertLvl||0;
    const al = document.getElementById("quakeAlertLvl");
    if (al && document.activeElement !== al) al.value = String(j.alertLvl||0);
    const ab = document.getElementById("quakeAutoBackup");
    if (ab) ab.checked = !!j.autoBackup;
    if (l && l.anm !== undefined) {
      const maxi = l.maxi ? (T("震度") + l.maxi) : "";
      document.getElementById("quakeLast").textContent =
        T("最終検知: ") + (l.ttl || "") + " " + maxi + " " + (l.anm || "") +
        (l.mag ? " M" + l.mag : "") + (l.at ? " (" + fmtQakeTime(l.at) + ")" : "");
    }
  }catch(e){}
}
async function toggleQuake(){
  let cur = true;
  try{ cur = (await (await api("/api/quake")).json()).enabled; }catch(e){}
  await api("/api/quake", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({enabled: !cur})});
  refreshQuake();
  loadQuake();
}
async function testQuake(){
  await api("/api/quake/test", {method:"POST"});
}
async function toggleEew(){
  let cur = true;
  try{ cur = (await (await api("/api/quake")).json()).eewSound !== false; }catch(e){}
  await api("/api/quake", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({eewSound: !cur})});
  refreshQuake();
}
async function saveEewRegions(){
  const v = document.getElementById("eewRegions").value;
  await api("/api/quake", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({eewRegions: v})});
  refreshQuake();
}
async function testEew(){
  await api("/api/quake/eewtest", {method:"POST"});
}
async function saveRegion(v){
  await api("/api/quake", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({region: v})});
  refreshQuake();
}
function openQuake(){ openWin("winQuake"); loadQuake(); }
function openNotif(){ openWin("winNotif"); loadNotif(); }
async function loadNotif(){
  try{
    const j = await (await api("/api/notif")).json();
    const en = j.enabled;
    document.getElementById("nfStatus").textContent =
      en ? "通知アクセス: 許可済み" : "通知アクセス: 未許可（下のボタンから設定してください）";
    document.getElementById("nfGrant").style.display = en ? "none" : "block";
    const list = (j.list || []).slice().reverse();
    NF_ALL = list;
    document.getElementById("nfCount").textContent = list.length + T("件");
    renderNotif();
  }catch(e){}
}
const NF_READ_KEY = "notifReadAt";
function notifReadAt(){ try{ return parseInt(localStorage.getItem(NF_READ_KEY))||0; }catch(e){ return 0; } }
function notifMarkRead(){
  try{ localStorage.setItem(NF_READ_KEY, String(Date.now())); }catch(e){}
  renderNotif();
}
let NF_ALL = [];
function renderNotif(){
  const q = (document.getElementById("nfFilter")?.value||"").toLowerCase();
  const readAt = notifReadAt();
  const unreadOnly = document.getElementById("nfUnreadOnly")?.checked;
  const ongoingOnly = document.getElementById("nfOngoing")?.checked;
  const hidePkgs = new Set((()=>{try{return (localStorage.getItem("nfHidePkg")||"").split(",").map(s=>s.trim()).filter(Boolean)}catch(e){return[]}})());
  const nfHideEl = document.getElementById("nfHidePkg");
  if(nfHideEl && !nfHideEl.value){ try{ nfHideEl.value = localStorage.getItem("nfHidePkg")||""; }catch(e){} }
  const list = NF_ALL.filter(n=>{
    if(unreadOnly && (n.time||0) <= readAt) return false;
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
      const unread = (n.time||0) > readAt;
      return `<div style="padding:6px 0;border-bottom:1px solid #eee;${unread?"border-left:3px solid #1e88e5;padding-left:6px;background:#f5f9ff":""}">`+
        `<div><b>${esc(n.title||T("(タイトルなし)"))}</b> `+
        `<span class="meta">${esc(n.pkg||"")}${n.ongoing?" "+T("常駐"):""}</span></div>`+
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
    }).join("") || `<div class="meta">通知はまだありません</div>`;
}
let NF_REPORT_OPEN = false;
async function toggleNotifReport(){
  const el = document.getElementById("nfReport");
  NF_REPORT_OPEN = !NF_REPORT_OPEN;
  if(!NF_REPORT_OPEN){ el.style.display = "none"; return; }
  el.style.display = "block";
  el.innerHTML = '<div class="meta">読み込み中...</div>';
  try{
    const j = await (await api("/api/notif/report?hours=24")).json();
    const pkgs = (j.perPkg||[]).slice(0,10).map(p=>
      `<div style="display:flex;justify-content:space-between;padding:2px 0">`+
      `<span>${esc(p.pkg)}</span><b>${p.count}</b></div>`).join("");
    const hrs = (j.perHour||[]).map(h=>
      `<div style="display:flex;justify-content:space-between;padding:2px 0">`+
      `<span class="meta">${esc(h.hour)}</span><span>${h.count}</span></div>`).join("");
    el.innerHTML =
      `<div style="font-weight:600;margin-bottom:4px">${T("過去24時間の通知レポート")}</div>`+
      `<div style="display:flex;gap:16px;flex-wrap:wrap">`+
      `<div style="flex:1;min-width:200px"><div class="meta" style="margin-bottom:4px">アプリ別</div>${pkgs||'<span class="meta">なし</span>'}</div>`+
      `<div style="flex:1;min-width:200px"><div class="meta" style="margin-bottom:4px">時間帯別（${T("常駐")}: ${j.ongoing}件）</div>${hrs||'<span class="meta">なし</span>'}</div>`+
      `</div><div class="meta" style="margin-top:4px">合計: ${j.total}件</div>`;
  }catch(e){ el.innerHTML = '<div class="meta">取得失敗</div>'; }
}
async function clearNotif(){
  await api("/api/notif/clear", {method:"POST"});
  loadNotif();
}
async function openNotifAccess(){
  await api("/api/notif/open", {method:"POST"});
}
const NF_TPL_KEY = "notifTemplates";
function nfTemplates(){
  try{
    const v = JSON.parse(localStorage.getItem(NF_TPL_KEY)||"null");
    if(Array.isArray(v) && v.length) return v;
  }catch(e){}
  return [T("了解です"),T("ありがとうございます"),T("確認します"),T("後で返信します")];
}
function editNotifTemplates(){
  const cur = nfTemplates().join("\n");
  const v = prompt(T("定型返信（1行に1つ）:"), cur);
  if(v === null) return;
  const arr = v.split("\n").map(s=>s.trim()).filter(Boolean).slice(0,20);
  try{ localStorage.setItem(NF_TPL_KEY, JSON.stringify(arr)); }catch(e){}
  loadNotif();
}
async function notifReply(key, idx, text){
  try{
    await api("/api/notif/action", {method:"POST",
      headers:{"Content-Type":"application/json"},
      body: JSON.stringify({key:key, idx:idx, text:text})});
  }catch(e){}
  setTimeout(loadNotif, 600);
}
async function notifAction(key, idx){
  try{
    await api("/api/notif/action", {method:"POST",
      headers:{"Content-Type":"application/json"},
      body: JSON.stringify({key:key, idx:idx})});
  }catch(e){}
  setTimeout(loadNotif, 600);
}

/* ===== app update ===== */
let updUrl = "";
async function checkUpdate(){
  const st = document.getElementById("updState");
  st.textContent = T("確認中...");
  try{
    const j = await (await api("/api/update/check")).json();
    updUrl = j.url || "";
    document.getElementById("updDl").style.display = j.update ? "" : "none";
    document.getElementById("updInst").style.display =
      (j.state==="downloaded" || j.state==="error") ? "" : "none";
    if(j.update){
      st.textContent = T("新しいバージョンがあります: ") + `${j.latest}（${T("現在")} ${j.current}）`;
      document.getElementById("updInfo").textContent =
        (j.notes||"").slice(0,300) + (j.size?`\n${T("サイズ: ")} ${(j.size/1048576).toFixed(1)} MB`:"");
      if(j.state==="downloaded") st.textContent += T("（ダウンロード済み）");
      if(j.state==="error") st.textContent += T("（DL失敗: ")+(j.error||"")+")";
    }else{
      st.textContent = `${T("最新です")}（${j.current}）` +
        (j.state==="downloading"?` ${T("ダウンロード中")} ${j.progress}%`:"") +
        (j.state==="downloaded"?T("ダウンロード済み"):"") +
        (j.state==="error"?T("エラー: ")+(j.error||""):"");
    }
    if(j.state==="downloading"){
      document.getElementById("updProg").textContent = j.progress+"%";
      setTimeout(checkUpdate, 2000);
    }else document.getElementById("updProg").textContent = "";
  }catch(e){ st.textContent = T("確認失敗: ")+e.message; }
}
async function downloadUpdate(){
  document.getElementById("updState").textContent = T("ダウンロード開始...");
  await api("/api/update",{method:"POST",headers:{"Content-Type":"application/json"},
    body: JSON.stringify({action:"download",url:updUrl})});
  setTimeout(checkUpdate, 1500);
}
async function installUpdate(){
  const j = await (await api("/api/update",{method:"POST",
    headers:{"Content-Type":"application/json"},
    body: JSON.stringify({action:"install"})})).json();
  document.getElementById("updState").textContent =
    j.ok ? T("インストーラーを起動しました") : (j.error||T("失敗"));
}

/* ===== settings export/import ===== */
async function importSettings(input){
  const f = input.files && input.files[0];
  if(!f) return;
  const st = document.getElementById("impState");
  st.textContent = T("インポート中...");
  try{
    const body = await f.text();
    const r = await api("/api/settings/import",{method:"POST",
      headers:{"Content-Type":"application/json"}, body:body});
    const j = await r.json();
    st.textContent = j.ok ? T("インポート完了。再読み込みします") : T("失敗: ")+(j.error||"");
    if(j.ok) setTimeout(()=>location.reload(), 1200);
  }catch(e){ st.textContent = T("失敗: ")+e.message; }
  input.value = "";
}
function fmtQakeTime(s){
  if(!s) return "";
  return String(s).replace("T"," ").replace(/Z$/,"").replace(/[+-]\d{2}:?\d{2}$/,"");
}
let qkAsc = false;
function toggleQkSort(){ qkAsc = !qkAsc; loadQuake(); }

async function loadQuake(){
  try{
    const j = await (await api("/api/quake")).json();
    let wsTxt = j.ws
      ? T("WebSocket: 接続中（リアルタイム監視）") : T("WebSocket: 未接続（30秒ポーリング監視中）");
    if (j.wsStale) wsTxt += " " + T("（データ無通信）");
    if (j.pollAt) wsTxt += " / " + T("気象庁") + " " + new Date(j.pollAt).toLocaleTimeString() +
      (j.pollCount >= 0 ? " (" + j.pollCount + ")" : "");
    else if (j.pollErr) wsTxt += " / " + T("気象庁") + " ERR: " + j.pollErr;
    document.getElementById("qkWs").textContent = wsTxt;
    const b = document.getElementById("qkBtn");
    b.textContent = j.enabled ? T("地震通知: ON（タップでOFF）") : T("地震通知: OFF（タップでON）");
    b.style.color = j.enabled ? "#c62828" : "";
    const l = j.last;
    document.getElementById("qkLast").textContent =
      (l && l.anm !== undefined)
        ? T("最終検知: ") + (l.ttl||"") + " " + (l.maxi?T("震度")+l.maxi:"") + " " + (l.anm||"") +
          (l.mag ? " M"+l.mag : "") + (l.at ? " ("+fmtQakeTime(l.at)+")" : "")
        : T("最終検知: -");
    let rec = (j.recent || []).slice();
    try{
      const hj = await (await api("/api/quake/history")).json();
      if (hj.history && hj.history.length) rec = hj.history;
    }catch(e){}
    rec.sort((a,b)=>fmtQakeTime(a.at).localeCompare(fmtQakeTime(b.at)));
    if(!qkAsc) rec.reverse();
    document.getElementById("qkSortBtn").textContent = qkAsc ? T("古い順") : T("新しい順");
    document.getElementById("qkRecent").innerHTML = rec.map(r=>{
      const sh = r.maxi ? T("震度")+esc(String(r.maxi)) : "";
      const mg = (r.mag !== "" && r.mag != null) ? " M"+esc(String(r.mag)) : "";
      return `<div style="padding:4px 0;border-bottom:1px solid #eee">`+
        `<b>${esc(r.ttl||"")}</b> ${sh} ${esc(r.anm||"")}${mg}`+
        `<div class="meta">${esc(fmtQakeTime(r.at))}</div></div>`;
    }).join("") || `<div class="meta">まだ検知なし</div>`;
  }catch(e){}
}

/* ===== quake epicenter map ===== */
let qkMapObj = null, qkMarkers = null, qkMapOn = false;
async function toggleQuakeMap(){
  const box = document.getElementById("qkMap");
  qkMapOn = !qkMapOn;
  box.style.display = qkMapOn ? "block" : "none";
  if(!qkMapOn) return;
  if(!window.L){ document.getElementById("qkMap").innerHTML =
    '<div class="meta" style="padding:8px">Leaflet読み込み中...（要インターネット）</div>'; return; }
  if(!qkMapObj){
    qkMapObj = L.map("qkMap").setView([36.5,138.0], 4);
    L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png",{
      maxZoom:12, attribution:"© OpenStreetMap"}).addTo(qkMapObj);
    qkMarkers = L.layerGroup().addTo(qkMapObj);
    setTimeout(()=>qkMapObj.invalidateSize(), 100);
  }
  setTimeout(()=>qkMapObj.invalidateSize(), 50);
  await drawQuakeMap();
}
async function drawQuakeMap(){
  if(!qkMapObj || !window.L) return;
  try{
    const hj = await (await api("/api/quake/history")).json();
    const pts = (hj.history||[]).filter(r=>
      typeof r.lat==="number" && typeof r.lon==="number" &&
      isFinite(r.lat) && isFinite(r.lon));
    qkMarkers.clearLayers();
    let bounds = [];
    pts.forEach(r=>{
      const m = Math.abs(r.mag||5);
      const c = document.createElement("div");
      c.style.cssText = "border-radius:50%;background:#e53935;border:2px solid #fff;"+
        "width:"+(10+Math.min(m,9)*3)+"px;height:"+(10+Math.min(m,9)*3)+"px;opacity:.85";
      const mk = L.marker([r.lat,r.lon],{icon:L.divIcon({html:c,iconSize:[30,30],iconAnchor:[15,15],className:""})})
        .addTo(qkMarkers)
        .bindPopup(`<b>${esc(r.ttl||"")}</b><br>${r.maxi?T("震度")+esc(String(r.maxi))+" ":""}M${esc(String(r.mag??"-"))}<br>${esc(fmtQakeTime(r.at))}`);
      bounds.push([r.lat,r.lon]);
    });
    if(bounds.length) qkMapObj.fitBounds(bounds,{padding:[20,20],maxZoom:8});
    else qkMapObj.setView([36.5,138.0],4);
  }catch(e){}
}
async function refreshBatt(){
  try{
    const j = await (await api("/api/battery")).json();
    document.getElementById("battThr").value = j.alertLevel || 0;
    const v = j.voltage >= 0 ? j.voltage.toFixed(2)+"V" : "-";
    const t = j.temp >= 0 ? j.temp.toFixed(1)+"°C" : "-";
    document.getElementById("battInfo").textContent =
      T("バッテリー: ") + (j.level >= 0 ? j.level + "%" : "-") +
      " / " + (j.status || "-") + " / " + v + " / " + t + " / " + (j.health || "-");
  }catch(e){}
}
async function saveBattThr(){
  const v = parseInt(document.getElementById("battThr").value || "0", 10);
  await api("/api/battery", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({level: isNaN(v) ? 0 : v})});
  refreshBatt();
}
async function refreshPowerBtn(){
  try{
    const j = await (await api("/api/power")).json();
    const b = document.getElementById("powerBtn");
    b.textContent = j.saver ? T("省電力: ON（タップで解除）") : T("省電力: OFF（タップで有効化）");
    b.style.color = j.saver ? "#e65100" : "";
  }catch(e){}
}
async function togglePower(){
  let cur = false;
  try{ cur = (await (await api("/api/power")).json()).saver; }catch(e){}
  await api("/api/power", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({mode: cur ? "normal" : "saver"})});
  refreshPowerBtn();
}
function saveSettings(){
  localStorage.setItem(START_KEY, document.getElementById("setStartUrl").value.trim());
  alert(T("保存しました"));
}

/* ===== browser ===== */
function openBrowser(url){
  openWin("winBrowser");
  renderBms();
  if(url){ document.getElementById("browserUrl").value = url; navBrowser(url); }
  else {
    const start = localStorage.getItem(START_KEY)||"";
    const f = document.getElementById("browserFrame");
    if(start){ document.getElementById("browserUrl").value = start; f.src = start; }
    else { document.getElementById("browserUrl").value=""; f.src = "about:blank"; }
  }
}
function navBrowser(u){
  const inp = document.getElementById("browserUrl");
  let url = (u || inp.value || "").trim();
  if(!url) return;
  if(!/^https?:\/\//i.test(url)){
    if(/^[\w-]+(\.[\w-]+)+(\/.*)?$/.test(url)) url = "https://" + url;
    else url = "https://www.google.com/search?q=" + encodeURIComponent(url);
  }
  inp.value = url;
  document.getElementById("browserFrame").src = url;
}
function openOnTablet(){
  const url = document.getElementById("browserUrl").value.trim();
  if(!url) return;
  api("/api/browser?url=" + encodeURIComponent(url));
}

/* ===== VNC (noVNC) ===== */
function novncUrl(path){
  const wsPort = (parseInt(location.port) || 80) + 1;
  return "/novnc/vnc.html?host=" + encodeURIComponent(location.hostname) +
    "&port=" + wsPort + "&path=" + path +
    "&autoconnect=true&resize=scale&reconnect=true";
}
function openVnc(){
  openWin("winVnc");
  const f = document.getElementById("vncFrame");
  if(!f.src) f.src = novncUrl("vnc");
}
function openX11(){
  openWin("winX11");
  const f = document.getElementById("x11Frame");
  if(!f.src) f.src = novncUrl("x11");
}

/* ===== python ===== */
const PY_SAMPLE = `from flask import Flask
app = Flask(__name__)

@app.route("/")
def index():
    return "<h1>Hello from Tablet Python!</h1>"

app.run(host="0.0.0.0", port=5000)
`;
let pyTimer = null;
function openPy(){
  openWin("winPy");
  if(!document.getElementById("pyCode").value) document.getElementById("pyCode").value = PY_SAMPLE;
  pyCheck(); loadPyList();
  if(!pyTimer) pyTimer = setInterval(()=>{
    if(document.getElementById("winPy").style.display !== "none") loadPyList();
  }, 5000);
}
function pyOut(msg, isErr){
  const p = document.getElementById("pyOut");
  p.style.display = "block";
  p.textContent = msg;
  p.style.color = isErr ? "#c62828" : "#1b5e20";
}
async function pyCheck(){
  const el = document.getElementById("pyStatus");
  try{
    const j = await (await api("/api/py/check")).json();
    el.textContent = j.installed
      ? (j.ok ? "Python: " + j.version + " (" + j.linux + ")" : T("Python未導入 — 「Python3+pip導入」を押してください"))
      : T("Alpine Linux が未インストールです（設定→Linux環境でインストール）");
  }catch(e){ el.textContent = T("確認失敗: ") + e.message; }
}
async function pySetup(pkg, mode, btn){
  btn.disabled = true;
  pyOut((mode==="pip"?"pip ":"apk ") + T("実行中... ") + pkg + "（数分かかることがあります）");
  try{
    const r = await api("/api/py/setup", {method:"POST",
      headers:{"Content-Type":"application/json"},
      body: JSON.stringify({pkg:pkg, mode:mode})});
    const j = await r.json();
    pyOut((j.ok?T("成功\n"):T("失敗(code=")+j.code+T(")\n")) + (j.out||""), !j.ok);
    pyCheck();
  }catch(e){ pyOut(T("エラー: ")+e.message, true); }
  btn.disabled = false;
}
async function pyRun(){
  let name = document.getElementById("pyName").value.trim();
  if(!name.endsWith(".py")) name += ".py";
  if(name.includes("..") || name.includes("/")){ alert(T("ファイル名のみ指定してください")); return; }
  const code = document.getElementById("pyCode").value;
  const dir = "python";
  // ディレクトリ作成（既存ならOK）
  await api("/api/mkdir?path=&name="+encodeURIComponent(dir), {method:"POST"}).catch(()=>{});
  // 保存
  const sr = await api("/api/file?path="+encodeURIComponent(dir+"/"+name),
    {method:"POST", body:code});
  if(!sr.ok){ alert(T("保存失敗")); return; }
  // 実行
  try{
    const r = await api("/api/py/run", {method:"POST",
      headers:{"Content-Type":"application/json"},
      body: JSON.stringify({file: dir+"/"+name})});
    const j = await r.json();
    if(j.ok){ pyOut(name+T(" を起動しました。ログ: ")+j.log+T("\nブラウザで http://")+location.hostname+T(":ポート/ を開いてください")); loadPyList(); }
    else if(j.running){ alert(name+T(" はすでに実行中です")); }
    else { pyOut(T("起動失敗: ")+JSON.stringify(j), true); }
  }catch(e){ pyOut(T("起動エラー: ")+e.message, true); }
}
async function loadPyList(){
  const tb = document.getElementById("pyList");
  try{
    const j = await (await api("/api/py/list")).json();
    const ps = j.procs || [];
    tb.innerHTML = ps.map(p=>
      `<tr><td style="font-family:monospace">${esc(p.name)}</td>`+
      `<td>${p.alive?"稼働中":"終了"}</td>`+
      `<td><a href="#" onclick="openEditor('${p.log}');return false">ログ</a></td>`+
      `<td><button class="mini danger" onclick="pyStop('${p.name}')">停止</button></td></tr>`
    ).join("") || `<tr><td class="meta">実行中のPythonはありません</td></tr>`;
  }catch(e){ tb.innerHTML = `<tr><td>取得失敗</td></tr>`; }
}
async function pyRunFile(path){
  const r = await api("/api/py/run", {method:"POST",
    headers:{"Content-Type":"application/json"}, body: JSON.stringify({file:path})});
  const j = await r.json();
  if(j.error) alert(j.error);
}
async function pyStop(name){
  if(!confirm(name+T(" を停止しますか？"))) return;
  await api("/api/py/stop", {method:"POST",
    headers:{"Content-Type":"application/json"}, body: JSON.stringify({name:name})});
  setTimeout(loadPyList, 800);
}
function pyOpenBrowser(){
  const port = prompt(T("アプリが待ち受けているポート番号"), "5000");
  if(!port) return;
  openBrowser("http://" + location.hostname + ":" + port + "/");
}

/* ===== desktop shortcuts ===== */
let SC = [];
function renderScIcons(sc){
  const html = sc.map((s,i)=>
    `<div class="dicon scicon" data-sc="1" data-sci="${i}" onclick="runShortcut(${i})">`+
    `<img class="icon" src="icons/${s.type==="py"?"python":s.type==="quake"?"quake":"console"}.svg" alt="">`+
    `<div class="lbl">${esc(s.label)}</div></div>`
  ).join("");
  document.querySelectorAll("#icons .scicon").forEach(e=>e.remove());
  document.getElementById("scIcons").insertAdjacentHTML("beforebegin", html);
  applyIconPos();
}
async function loadShortcuts(){
  try{
    const j = await (await api("/api/shortcut")).json();
    SC = j.shortcuts || [];
    renderScIcons(SC);
  }catch(e){}
}
async function runShortcut(i){
  const s = SC[i]; if(!s) return;
  if(s.type==="quake"){ openQuake(); return; }
  if(s.type==="py"){
    await api("/api/py/run", {method:"POST", headers:{"Content-Type":"application/json"},
      body: JSON.stringify({file:s.target})});
  }else{
    await api("/api/exec", {method:"POST", headers:{"Content-Type":"application/json"},
      body: JSON.stringify({cmd:s.target, linux:true})});
  }
}
async function loadScList(){
  const tb = document.getElementById("scList");
  try{
    const j = await (await api("/api/shortcut")).json();
    const sc = j.shortcuts || [];
    SC = sc;
    tb.innerHTML = sc.map((s,i)=>
      `<tr><td>${esc(s.label)}</td>`+
      `<td style="width:60px">${s.type==="py"?"Python":s.type==="quake"?T("地震監視"):T("コマンド")}</td>`+
      `<td class="meta" style="font-family:monospace;font-size:11px">${esc(s.target)}</td>`+
      `<td style="width:30px"><a href="#" style="color:#e53935" onclick="delShortcut(${i});return false">×</a></td></tr>`
    ).join("") || `<tr><td class="meta">ショートカットはありません</td></tr>`;
    renderScIcons(sc);
  }catch(e){ tb.innerHTML = `<tr><td>取得失敗</td></tr>`; }
}
async function addShortcut(){
  const label = document.getElementById("scLabel").value.trim();
  const type = document.getElementById("scType").value;
  const target = document.getElementById("scTarget").value.trim();
  if(!label || (!target && type!=="quake")){ alert(T("名前と対象を入力してください")); return; }
  const r = await api("/api/shortcut", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({label:label, type:type, target:target})});
  const j = await r.json();
  if(j.ok){ document.getElementById("scLabel").value=""; document.getElementById("scTarget").value=""; }
  else alert(j.error || T("追加失敗"));
  loadScList();
}
async function delShortcut(i){
  await api("/api/shortcut/delete", {method:"POST", headers:{"Content-Type":"application/json"},
    body: JSON.stringify({idx:i})});
  loadScList();
}

/* ===== tablet window mirror ===== */
let seenTabs = new Set();
async function pollWindows(){
  try{
    const r = await api("/api/windows");
    const j = await r.json();
    const tabs = j.tabs || [];
    const map = j.map || {};
    const cur = new Set(tabs);
    [...seenTabs].forEach(t=>{ if(!cur.has(t)) seenTabs.delete(t); });
    tabs.forEach(t=>{
      if(seenTabs.has(t)) return;
      seenTabs.add(t);
      const wid = map[t];
      if(!wid) return;
      if(wid==="winFiles"){ openWin("winFiles"); loadFiles(currentPath||""); }
      else if(wid==="winBrowser"){ openBrowser(""); }
      else if(wid==="winTerm"){ openWin("winTerm"); }
      else if(wid==="winSettings"){ openWin("winSettings"); loadSettings(); }
      else openWin(wid);
    });
  }catch(e){}
}
setInterval(pollWindows, 4000);

/* ===== clock ===== */
function updateClock(){
  const d = new Date();
  document.getElementById("clock").textContent = fmtDT(d, true);
  const dt = document.getElementById("dcTime");
  if(dt){
    dt.textContent = d.toLocaleTimeString(I18N_LOCALE[curLang()]||"ja-JP",
      {hour:"2-digit",minute:"2-digit",hour12:false,timeZone:curTz()||undefined});
    document.getElementById("dcDate").textContent =
      d.toLocaleDateString(I18N_LOCALE[curLang()]||"ja-JP",
        {month:"long",day:"numeric",weekday:"short",timeZone:curTz()||undefined});
  }
}
function tick(){ updateClock(); updateTbInfo(); }
tick(); setInterval(tick, 1000);
// sysInfo removed from taskbar

/* ===== taskbar mini info (battery) ===== */
async function updateTbInfo(){
  const el = document.getElementById("tbInfo");
  if(!el) return;
  try{
    const j = await (await api("/api/system")).json();
    const b = j.battery;
    if(b && b.level != null && b.level >= 0){
      el.textContent = "🔋" + b.level + "%" + (b.temp>0?` ${Math.round(b.temp)}°C`:"");
      el.title = T("バッテリー ") + b.level + "%";
    }
  }catch(e){}
}
setInterval(updateTbInfo, 60000); updateTbInfo();

/* ===== auto lock ===== */
let idleTimer = null, idleLast = Date.now();
function setIdle(v){
  wSet("tbl_idle_min", v);
  resetIdle();
}
function resetIdle(){
  idleLast = Date.now();
  const lo = document.getElementById("lockOverlay");
  if(lo && lo.style.display !== "none") return; // ロック中は解除操作のみ
  const mins = parseInt(wGet("tbl_idle_min","0")) || 0;
  if(idleTimer){ clearTimeout(idleTimer); idleTimer = null; }
  if(mins > 0){
    idleTimer = setTimeout(()=>{
      document.getElementById("lockOverlay").style.display = "flex";
    }, mins * 60 * 1000);
  }
}
["pointerdown","keydown","touchstart"].forEach(ev=>
  document.addEventListener(ev, resetIdle, {passive:true}));
document.getElementById("lockOverlay").addEventListener("click", ()=>{
  document.getElementById("lockOverlay").style.display = "none";
  resetIdle();
});
resetIdle();

/* ===== PWA install banner ===== */
let pwaPromptEvt = null;
window.addEventListener("beforeinstallprompt", e=>{
  e.preventDefault();
  pwaPromptEvt = e;
  document.getElementById("pwaBanner").style.display = "flex";
});
window.addEventListener("appinstalled", ()=>{
  document.getElementById("pwaBanner").style.display = "none";
});
async function pwaInstall(){
  if(!pwaPromptEvt) return;
  pwaPromptEvt.prompt();
  await pwaPromptEvt.userChoice.catch(()=>{});
  document.getElementById("pwaBanner").style.display = "none";
  pwaPromptEvt = null;
}

/* ===== inbox (QR text receive) ===== */
let inboxLast = 0;
let inboxPrimed = false;
let inboxItems = [];
async function loadInbox(){
  try{
    const j = await (await api("/api/inbox?since=0")).json();
    const list = (j.list||[]).slice().reverse();
    inboxItems = list;
    document.getElementById("inboxList").innerHTML = list.map((m,i)=>
      `<div data-i="${i}" style="border:1px solid #eceff1;border-radius:6px;padding:8px;margin-bottom:6px">`+
      `<div class="meta">${new Date(m.at).toLocaleString()}</div>`+
      `<div style="white-space:pre-wrap;font-size:14px;margin-top:4px">${esc(m.text)}</div></div>`
    ).join("") || `<div class="meta">まだ何も届いていません</div>`;
    list.forEach(m=>{ inboxLast = Math.max(inboxLast, m.id||0); });
    inboxPrimed = true;
  }catch(e){}
}
async function pollInbox(){
  try{
    const j = await (await api("/api/inbox?since="+inboxLast)).json();
    const list = j.list||[];
    if(!inboxPrimed){
      list.forEach(m=>{ inboxLast = Math.max(inboxLast, m.id||0); });
      inboxPrimed = true;
      return;
    }
    list.forEach(m=>{
      inboxLast = Math.max(inboxLast, m.id||0);
      toast(T("テキスト受信"), (m.text||"").slice(0,80));
      if(document.getElementById("winInbox").style.display !== "none") loadInbox();
    });
  }catch(e){}
}

/* ===== web push toasts (poll notifications & quake) ===== */
const pushSeen = {notif:0, quake:""};
function toast(title, body){
  const box = document.getElementById("toasts");
  if(!box) return;
  const t = document.createElement("div");
  t.className = "toast";
  t.innerHTML = "<b>" + esc(title) + "</b><div>" + esc(body) + "</div>";
  box.appendChild(t);
  setTimeout(()=>{ t.classList.add("out"); setTimeout(()=>t.remove(), 450); }, 6000);
}
async function pollPush(){
  try{
    const n = await (await api("/api/notif")).json();
    const l = (n.list||[])[0];
    if(l){
      const t = l.time || 0;
      if(pushSeen.notif === 0){ pushSeen.notif = t; }
      else if(t > pushSeen.notif){
        pushSeen.notif = t;
        toast(T("通知"), (l.title||"") + " — " + (l.text||l.sub||"").slice(0,80));
      }
    }
  }catch(e){}
  try{
    const q = await (await api("/api/quake/history")).json();
    const h = (q.history||[])[0];
    if(h && h.at){
      if(!pushSeen.quake){ pushSeen.quake = h.at; }
      else if(h.at !== pushSeen.quake){
        pushSeen.quake = h.at;
        toast(T("地震情報"),
          (h.ttl||"") + " " + (h.anm||"") +
          (h.maxi ? " "+T("震度")+h.maxi : "") + (h.mag ? " M"+h.mag : ""));
      }
    }
  }catch(e){}
}
setInterval(pollPush, 15000);
pollPush();
setInterval(pollInbox, 5000);
pollInbox();

/* ===== custom desktop icons ===== */
const CUST_ICON_KEY = "deskCustIcons";
function custIcons(){
  try{ return JSON.parse(localStorage.getItem(CUST_ICON_KEY)||"[]"); }catch(e){ return []; }
}
function saveCustIcons(a){ localStorage.setItem(CUST_ICON_KEY, JSON.stringify(a)); }
function custIconKey(c){ return c.label+"|"+c.target; }
function renderCustIcons(){
  document.querySelectorAll("#icons .custicon").forEach(e=>e.remove());
  const icons = document.getElementById("icons");
  custIcons().forEach(c=>{
    const d = document.createElement("div");
    d.className = "dicon custicon";
    d.dataset.ckey = custIconKey(c);
    const ico = c.type === "folder" ? "file" : "browser";
    d.innerHTML = `<img class="icon" src="icons/${ico}.svg" alt="">`+
      `<div class="lbl">${esc(c.label)}</div>`;
    d.onclick = ()=>{
      if(c.type === "folder"){ openWin("winFiles"); loadFiles(c.target); }
      else openBrowser(c.target);
    };
    icons.appendChild(d);
  });
  applyIconPos();
}
function addCustIcon(){
  const label = prompt(T("アイコンの名前:"));
  if(!label) return;
  const kind = prompt(T("種類を入力: url（ウェブサイト） または folder（フォルダ）"), "url");
  if(!kind) return;
  const type = kind.trim().toLowerCase().startsWith("f") ? "folder" : "url";
  const target = prompt(type === "folder" ? T("フォルダのパス（例: /sdcard/Download）") : T("URL（例: https://example.com）"));
  if(!target) return;
  let t = target.trim();
  if(type === "url" && !/^https?:\/\//i.test(t)) t = "https://" + t;
  const a = custIcons();
  a.push({label: label.slice(0,20), type: type, target: t.slice(0,300)});
  saveCustIcons(a);
  renderCustIcons();
}
function delCustIcon(key){
  const a = custIcons().filter(c=>custIconKey(c) !== key);
  saveCustIcons(a);
  renderCustIcons();
}

/* ===== desktop icon free positioning ===== */
const ICON_POS_KEY = "deskIconPos";
let suppressIconClick = false;
function iconKey(el){
  if(el.classList.contains("scicon")) return "sc:"+(el.dataset.sci||"");
  if(el.classList.contains("custicon")) return "c:"+(el.dataset.ckey||"");
  const lbl = (el.querySelector(".lbl")||{}).textContent || "";
  return "b:"+lbl;
}
function iconPos(){
  try{ return JSON.parse(localStorage.getItem(ICON_POS_KEY)||"{}"); }catch(e){ return {}; }
}
function saveIconPos(){
  const p = iconPos();
  document.querySelectorAll("#icons .dicon").forEach(el=>{
    const k = iconKey(el);
    if(el.style.left && el.style.top)
      p[k] = {x:parseFloat(el.style.left), y:parseFloat(el.style.top)};
  });
  localStorage.setItem(ICON_POS_KEY, JSON.stringify(p));
}
/* 未配置アイコンは従来通りのグリッド（列優先）で自動配置 */
function applyIconPos(){
  const icons = document.getElementById("icons");
  if(!icons) return;
  const desk = document.getElementById("desktop").getBoundingClientRect();
  const saved = iconPos();
  const items = [...icons.querySelectorAll(".dicon")];
  const availW = desk.width - 28, availH = desk.height - 72;
  const iw = 104, ih = 98;
  const cols = Math.max(1, Math.floor(availW / iw));
  const rows = Math.max(1, Math.floor(availH / ih));
  let di = 0;
  items.forEach(el=>{
    el.style.position = "absolute";
    const p = saved[iconKey(el)];
    if(p){
      el.style.left = p.x+"px"; el.style.top = p.y+"px";
    }else{
      const col = Math.floor(di / rows), row = di % rows; di++;
      el.style.left = (14 + col*iw) + "px";
      el.style.top = (14 + row*ih) + "px";
    }
  });
}
(function initIconDrag(){
  const icons = document.getElementById("icons");
  if(!icons) return;
  icons.addEventListener("click", e=>{
    if(suppressIconClick){ e.stopPropagation(); e.preventDefault(); suppressIconClick=false; }
  }, true);
  icons.addEventListener("pointerdown", e=>{
    const ic = e.target.closest(".dicon");
    if(!ic) return;
    const sx = e.clientX, sy = e.clientY;
    let dragging = false;
    const move = ev=>{
      if(!dragging){
        if(Math.hypot(ev.clientX-sx, ev.clientY-sy) < 8) return;
        dragging = true;
        ic.classList.add("drag");
        ic.style.zIndex = "999";
        document.body.style.userSelect = "none";
      }
      const cont = icons.getBoundingClientRect();
      const w = ic.offsetWidth, h = ic.offsetHeight;
      let x = ev.clientX - cont.left - w/2;
      let y = ev.clientY - cont.top - h/2;
      x = Math.max(0, Math.min(cont.width - w, x));
      y = Math.max(0, Math.min(cont.height - h, y));
      ic.style.left = x+"px"; ic.style.top = y+"px";
    };
    const up = ()=>{
      window.removeEventListener("pointermove", move);
      window.removeEventListener("pointerup", up);
      window.removeEventListener("pointercancel", up);
      if(dragging){
        ic.classList.remove("drag");
        ic.style.zIndex = "";
        document.body.style.userSelect = "";
        saveIconPos();
        suppressIconClick = true;
        setTimeout(()=>{ suppressIconClick = false; }, 80);
      }
    };
    window.addEventListener("pointermove", move);
    window.addEventListener("pointerup", up, {once:true});
    window.addEventListener("pointercancel", up, {once:true});
  }, true);
})();

/* smartphone compact mode */
function applyCompact(){
  const m = localStorage.getItem("uiMode") || "auto";
  const small = innerWidth < 720 || innerHeight < 500;
  const c = m === "mobile" || (m === "auto" && small);
  document.body.classList.toggle("compact", c);
  // スマホ表示で未設定ならエクスプローラーはタイル表示を既定に
  if(c && !localStorage.getItem(FE_VIEW_KEY) && typeof feView !== "undefined" && feView === "details"){
    feView = "tiles"; applyFeView();
  }
}
function setUiMode(v){
  localStorage.setItem("uiMode", v);
  applyCompact();
}
addEventListener("resize", applyCompact);
applyCompact();

/* ===== settings pages ===== */
function showSetPage(p){
  document.querySelectorAll("#winSettings .set-page").forEach(el=>
    el.classList.toggle("active", el.dataset.page === p));
  document.querySelectorAll("#winSettings .set-nav-btn").forEach(b=>
    b.classList.toggle("active", b.dataset.sp === p));
  localStorage.setItem("setPage", p);
}
document.querySelectorAll("#winSettings .set-nav-btn").forEach(b=>{
  b.onclick = ()=>showSetPage(b.dataset.sp);
});

/* init: ファイルウィンドウを最初に開く */
openWin("winFiles");
applyFeView();
loadFiles("");
document.getElementById("addrBar")?.addEventListener("click", e=>{
  if(!e.target.closest(".fe-crumb,.fe-addr-copy")) copyPath();
});
loadClip();
loadWallpaper();
prepTbButtons();
applyTbLayout();
renderCustIcons();
applyIconPos();
renderStart();
loadMe();
loadShortcuts();

/* deep link: ?open=winId で指定ウィンドウを開く（スクリーンショット等用） */
const _openParam = new URLSearchParams(location.search).get("open");
if(_openParam){
  setTimeout(()=>{
    const el = document.getElementById(_openParam);
    if(el && el.classList.contains("win")){
      openWin(_openParam);
      if(_openParam==="winFiles") loadFiles("");
      if(_openParam==="winSettings") loadSettings();
    }
  }, 1200);
}
