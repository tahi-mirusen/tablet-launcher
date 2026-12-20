
/* ===== accent color ===== */
function applyAccent(c){
  if(!c) return;
  try{ localStorage.setItem("tbl_accent", c); }catch(e){}
  document.documentElement.style.setProperty("--acc", c);
  document.documentElement.style.setProperty("--accSoft",
    "color-mix(in srgb,"+c+" 20%,#fff)");
}
(function(){
  try{
    const c = localStorage.getItem("tbl_accent");
    if(c) applyAccent(c);
    const el = document.getElementById("accentColor");
    if(el && c) el.value = c;
  }catch(e){}
})();

/* ===== timer / stopwatch / pomodoro widget ===== */
function buildTimerWidget(key="timer"){
  const w = mkWidget(key,"⏱ "+T("タイマー"),
    `<div style="display:flex;gap:3px;margin-bottom:4px">`+
    `<button class="ghost tm-tab" data-m="timer" style="flex:1;padding:2px;font-size:10px">タイマー</button>`+
    `<button class="ghost tm-tab" data-m="stop" style="flex:1;padding:2px;font-size:10px">SW</button>`+
    `<button class="ghost tm-tab" data-m="pomo" style="flex:1;padding:2px;font-size:10px">🍅</button></div>`+
    `<div class="tm-disp" style="font-size:20px;text-align:center;font-variant-numeric:tabular-nums">00:00</div>`+
    `<div class="tm-sub meta" style="text-align:center;font-size:10px"></div>`+
    `<div style="display:flex;gap:4px;margin-top:4px;justify-content:center">`+
    `<input class="tm-min" type="number" min="1" value="5" style="width:44px;padding:2px;font-size:11px">分`+
    `<button class="ghost tm-go" style="padding:2px 10px;font-size:11px">▶</button>`+
    `<button class="ghost tm-rst" style="padding:2px 10px;font-size:11px">↺</button></div>`);
  let mode="timer", remain=0, elapsed=0, running=false, iv=null;
  const disp=w.querySelector(".tm-disp"), sub=w.querySelector(".tm-sub"),
        minIn=w.querySelector(".tm-min"), go=w.querySelector(".tm-go");
  function fmt(s){ s=Math.max(0,Math.floor(s)); return String(Math.floor(s/60)).padStart(2,"0")+":"+String(s%60).padStart(2,"0"); }
  function paint(){
    if(mode==="timer") disp.textContent=fmt(remain);
    else if(mode==="stop") disp.textContent=fmt(elapsed);
    else disp.textContent=fmt(remain);
    if(mode==="pomo"){
      const total = remain>0? (25*60 - (25*60-remain)) : 25*60;
      const done = 25*60 - remain;
      sub.textContent = "🍅 "+Math.floor(done/60)+":"+String(Math.floor(done%60)).padStart(2,"0")+" / 25:00";
    } else sub.textContent = running?"実行中":"";
    minIn.style.display = (mode==="timer"&&!running)?"":"none";
  }
  function tick(){
    if(mode==="timer"||mode==="pomo"){
      remain--;
      if(remain<=0){ remain=0; stop(); try{toast("⏱ "+T("タイマー"),mode==="pomo"?"ポモドーロ終了！5分休憩です":"時間です!");}catch(e){} }
    } else elapsed++;
    paint();
  }
  function start(){ if(running)return; running=true; iv=setInterval(tick,1000); paint(); }
  function stop(){ running=false; clearInterval(iv); paint(); }
  function reset(){ stop(); remain = mode==="timer"? parseInt(minIn.value||5)*60 : (mode==="pomo"?25*60:0); elapsed=0; paint(); }
  go.onclick=()=> running?stop():start();
  w.querySelector(".tm-rst").onclick=reset;
  w.querySelectorAll(".tm-tab").forEach(b=>{
    b.onclick=()=>{
      mode=b.dataset.m; stop();
      remain = mode==="timer"? parseInt(minIn.value||5)*60 : (mode==="pomo"?25*60:0);
      elapsed=0; paint();
      w.querySelectorAll(".tm-tab").forEach(x=>x.style.fontWeight=x===b?"700":"400");
    };
  });
  reset();
  return w;
}

/* ===== whiteboard / hand-drawing widget ===== */
function buildBoardWidget(key="board"){
  const w = mkWidget(key,"✏ "+T("手書きメモ"),
    `<canvas class="bd-cv" width="360" height="180" style="width:100%;height:110px;background:#fff;border-radius:6px;touch-action:none;cursor:crosshair"></canvas>`+
    `<div style="display:flex;gap:4px;margin-top:4px;justify-content:center">`+
    `<input class="bd-color" type="color" value="#111111" style="width:30px;height:22px;padding:0;border:none">`+
    `<button class="ghost bd-clr" style="padding:1px 8px;font-size:10px">${T("消去")}</button>`+
    `<button class="ghost bd-save" style="padding:1px 8px;font-size:10px">${T("💾 保存")}</button></div>`);
  const cv=w.querySelector(".bd-cv"), ctx=cv.getContext("2d");
  ctx.fillStyle="#fff"; ctx.fillRect(0,0,cv.width,cv.height);
  ctx.lineCap="round"; ctx.lineJoin="round"; ctx.lineWidth=3;
  let drawing=false;
  function pos(e){ const r=cv.getBoundingClientRect();
    return [ (e.clientX-r.left)*cv.width/r.width, (e.clientY-r.top)*cv.height/r.height ]; }
  cv.addEventListener("pointerdown",e=>{ drawing=true; const [x,y]=pos(e); ctx.beginPath(); ctx.moveTo(x,y); cv.setPointerCapture(e.pointerId); });
  cv.addEventListener("pointermove",e=>{ if(!drawing)return; const [x,y]=pos(e);
    ctx.strokeStyle=w.querySelector(".bd-color").value; ctx.lineTo(x,y); ctx.stroke(); });
  ["pointerup","pointercancel"].forEach(ev=>cv.addEventListener(ev,()=>drawing=false));
  w.querySelector(".bd-clr").onclick=()=>{ ctx.fillStyle="#fff"; ctx.fillRect(0,0,cv.width,cv.height); };
  w.querySelector(".bd-save").onclick=async ()=>{
    try{
      const dir = wGet("tbl_w_board_path","") || (await (await api("/api/files?path=")).json()).path || "";
      const name = "board_"+new Date().toISOString().replace(/[:.]/g,"-")+".png";
      const blob = await new Promise(r=>cv.toBlob(r,"image/png"));
      const fd = new FormData(); fd.append("file",blob,name);
      const res = await api("/api/upload?path="+encodeURIComponent(dir)+"&filename="+encodeURIComponent(name),{method:"POST",body:fd});
      const j = await res.json();
      toast(T("保存"), j.ok? name+" → "+dir : "保存失敗");
    }catch(e){ toast(T("エラー"), "保存できませんでした"); }
  };
  return w;
}

/* ===== weather alert ===== */
const ALERT_DONE_KEY = "tbl_w_alert_done";
function weatherAlertCheck(cur, city){
  if(wGet("tbl_w_alert","0")!=="1") return;
  const today = new Date().toDateString();
  if(wGet(ALERT_DONE_KEY,"")===today) return;
  const code = cur.weather_code||0, t = cur.temperature_2m||0;
  let msg = "";
  if([51,53,55,61,63,65,66,67,80,81,82,95,96,99].includes(code)) msg = T("雨・雷の予報です。傘をご用意ください");
  else if(t>=35) msg = T("猛暑注意（")+Math.round(t)+"°C）";
  else if(t<=0) msg = T("氷点下の寒さ（")+Math.round(t)+"°C）";
  if(msg){ wSet(ALERT_DONE_KEY,today); try{ toast("🌤 "+T("天気アラート"), city+": "+msg); }catch(e){} }
}

/* ===== music player ===== */
const MU_EXTS = ["mp3","wav","ogg","m4a","flac","aac","opus","wma"];
let muList=[], muIdx=-1;
async function muLoad(){
  const dir = document.getElementById("muDir").value.trim();
  const box = document.getElementById("muList");
  if(!dir){ box.innerHTML='<div class="meta" style="padding:10px">フォルダを指定してください</div>'; return; }
  box.innerHTML='<div class="meta" style="padding:10px">読込中…</div>';
  try{
    const j = await (await api("/api/files?path="+encodeURIComponent(dir))).json();
    muList = (j.entries||[]).filter(e=>!e.dir && MU_EXTS.includes((e.name.split(".").pop()||"").toLowerCase()));
    box.innerHTML = muList.map((e,i)=>
      `<div class="mu-row" data-i="${i}" style="padding:5px 8px;cursor:pointer;border-bottom:1px solid #f0f0f0;display:flex;justify-content:space-between">`+
      `<span>🎵 ${esc(e.name)}</span><span class="meta">${fmtSize(e.size)}</span></div>`).join("")
      || '<div class="meta" style="padding:10px">音楽ファイルなし</div>';
    box.querySelectorAll(".mu-row").forEach(r=>r.onclick=()=>muPlay(+r.dataset.i));
  }catch(e){ box.innerHTML='<div class="meta" style="padding:10px">フォルダを開けません</div>'; }
}
function muPlay(i){
  if(i<0||i>=muList.length) return;
  muIdx = i;
  const a = document.getElementById("muAudio");
  a.src = "/api/file?path="+encodeURIComponent(muList[i].path)+"&inline=1";
  a.play().catch(()=>{});
  document.getElementById("muNow").textContent = "🎵 "+muList[i].name;
  document.querySelectorAll(".mu-row").forEach((r,j)=>r.style.background = j===i?"var(--accSoft)":"");
}
function muNext(){
  if(!muList.length) return;
  if(document.getElementById("muShuffle").checked) muPlay(Math.floor(Math.random()*muList.length));
  else muPlay((muIdx+1)%muList.length);
}
function muPrev(){ if(muList.length) muPlay((muIdx-1+muList.length)%muList.length); }
(function(){
  const a = document.getElementById("muAudio");
  if(a){
    a.addEventListener("ended",()=>{
      if(document.getElementById("muLoop").checked) muNext();
    });
    a.addEventListener("error",()=>{ document.getElementById("muNow").textContent=T("再生できません（形式非対応の可能性）"); });
  }
})();

/* ===== QR tool ===== */
function qrTab(t){
  document.querySelectorAll(".qr-tab").forEach(b=>b.classList.toggle("on",b.dataset.t===t));
  document.getElementById("qrGen").style.display = t==="gen"?"":"none";
  document.getElementById("qrScan").style.display = t==="scan"?"":"none";
  document.getElementById("qrWifi").style.display = t==="wifi"?"":"none";
  if(t==="scan") qrScanStart(); else qrScanStop();
}
function qrMake(){
  const t = document.getElementById("qrText").value;
  document.getElementById("qrImg").src = "/api/qrcode.png?what=custom&data="+encodeURIComponent(t||" ");
}
function qrDl(){
  const a = document.createElement("a");
  a.href = document.getElementById("qrImg").src; a.download = "qrcode.png"; a.click();
}
function qrWifiMake(){
  const s=document.getElementById("wfSsid").value, p=document.getElementById("wfPass").value,
        e=document.getElementById("wfEnc").value;
  const t = e==="nopass" ? "WIFI:T:nopass;S:"+s+";;" : "WIFI:T:"+e+";S:"+s+";P:"+p+";;";
  document.getElementById("qrText").value = t;
  qrTab("gen"); qrMake();
}
let qrStream=null;
async function qrScanStart(){
  const v = document.getElementById("qrVideo"), out = document.getElementById("qrScanResult");
  out.textContent = T("カメラ起動中…");
  try{
    qrStream = await navigator.mediaDevices.getUserMedia({video:{facingMode:"environment"}});
    v.srcObject = qrStream; await v.play();
    if(!("BarcodeDetector" in window)){ out.textContent=T("このブラウザはQR読み取り非対応です（Chrome推奨）"); return; }
    const det = new BarcodeDetector({formats:["qr_code"]});
    out.textContent = T("QRコードをかざしてください…");
    const loop = async ()=>{
      if(!qrStream) return;
      try{
        const codes = await det.detect(v);
        if(codes.length){
          const txt = codes[0].rawValue;
          out.innerHTML = T("検出: ") + "<b>"+esc(txt)+"</b> "+
            `<button class="ghost" style="padding:1px 8px;font-size:11px" onclick="copyText('${txt.replace(/'/g,"\\'")}')">コピー</button>`;
          qrScanStop(); return;
        }
      }catch(e){}
      setTimeout(loop, 400);
    };
    loop();
  }catch(e){ out.textContent = T("カメラを起動できません: ")+e.message; }
}
function qrScanStop(){
  if(qrStream){ qrStream.getTracks().forEach(t=>t.stop()); qrStream=null; }
  const v = document.getElementById("qrVideo"); if(v) v.srcObject=null;
}

/* ===== todo ===== */
let TODO = [];
async function todoLoad(){
  try{ const j = await (await api("/api/todo")).json(); TODO = j.todos||[]; }catch(e){ TODO=[]; }
  todoRender();
}
function todoRender(){
  const box = document.getElementById("todoList");
  box.innerHTML = TODO.map(t=>
    `<div style="display:flex;gap:8px;align-items:center;padding:5px 4px;border-bottom:1px solid #f0f0f0">`+
    `<input type="checkbox" ${t.done?"checked":""} onchange="todoToggle('${t.id}',this.checked)">`+
    `<span style="flex:1;${t.done?"text-decoration:line-through;color:#999":""}">${esc(t.text)}</span>`+
    `<button class="mini danger" onclick="todoDel('${t.id}')">×</button></div>`).join("")
    || '<div class="meta" style="padding:10px">タスクなし</div>';
}
async function todoSave(){
  await api("/api/todo",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({action:"set",todos:TODO})});
}
async function todoAdd(){
  const inp = document.getElementById("todoIn");
  const t = inp.value.trim(); if(!t) return;
  TODO.unshift({id:"t"+Date.now().toString(36)+Math.random().toString(36).slice(2,6),
    text:t, done:false, updated:Date.now()});
  inp.value=""; todoRender(); todoSave();
}
async function todoToggle(id,done){
  const t = TODO.find(x=>x.id===id); if(t){ t.done=done; t.updated=Date.now(); }
  todoRender(); todoSave();
}
async function todoDel(id){
  TODO = TODO.filter(x=>x.id!==id); todoRender(); todoSave();
}
async function todoSync(){
  try{
    const j = await (await api("/api/todo",{method:"POST",headers:{"Content-Type":"application/json"},
      body:JSON.stringify({action:"sync"})})).json();
    TODO = j.todos||[]; todoRender();
    toast(T("同期"), TODO.length+"件");
  }catch(e){ toast(T("エラー"),"同期失敗"); }
}

/* ===== download manager ===== */
async function dlLoad(){
  const dir = document.getElementById("dlDir").value.trim();
  const box = document.getElementById("dlList");
  if(!dir){ box.innerHTML='<div class="meta" style="padding:10px">フォルダを指定してください</div>'; return; }
  try{
    const j = await (await api("/api/files?path="+encodeURIComponent(dir))).json();
    const files = (j.entries||[]).filter(e=>!e.dir)
      .sort((a,b)=>(b.mtime||0)-(a.mtime||0)).slice(0,100);
    box.innerHTML = files.map(e=>
      `<div style="display:flex;gap:6px;align-items:center;padding:4px 6px;border-bottom:1px solid #f0f0f0">`+
      `<span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">📄 ${esc(e.name)}</span>`+
      `<span class="meta">${fmtSize(e.size)} ${fmtTime(e.mtime)}</span>`+
      `<a class="mini" href="/api/file?path=${encodeURIComponent(e.path)}" download>DL</a>`+
      `<button class="mini danger" onclick="dlDel('${e.path.replace(/'/g,"\\'")}')">×</button></div>`).join("")
      || '<div class="meta" style="padding:10px">ファイルなし</div>';
  }catch(e){ box.innerHTML='<div class="meta" style="padding:10px">フォルダを開けません</div>'; }
}
async function dlDel(path){
  if(!confirm(T("削除しますか？"))) return;
  await api("/api/delete?path="+encodeURIComponent(path),{method:"POST"});
  dlLoad();
}

/* ===== dashboard mode ===== */
let dbTimer=null, dbPhotoList=[], dbPhotoIdx=0;
function toggleDashboard(){
  const d = document.getElementById("dashboard");
  const on = d.classList.contains("hidden");
  d.classList.toggle("hidden",!on);
  if(on){ dbStart(); } else { dbStop(); }
}
function dbStart(){
  dbStop();
  const tick = ()=>{
    const n = new Date();
    document.getElementById("dbClock").textContent =
      String(n.getHours()).padStart(2,"0")+":"+String(n.getMinutes()).padStart(2,"0");
    document.getElementById("dbDate").textContent = n.toLocaleDateString("ja-JP",
      {year:"numeric",month:"long",day:"numeric",weekday:"long"});
  };
  tick(); dbTimer = setInterval(tick, 1000);
  dbWeather(); dbPhoto(); dbQuake(); dbMemo();
  setInterval(()=>{ if(!document.getElementById("dashboard").classList.contains("hidden")) dbPhoto(); }, 30000);
  setInterval(()=>{ if(!document.getElementById("dashboard").classList.contains("hidden")) dbQuake(); }, 60000);
  document.addEventListener("keydown", dbEsc);
}
function dbStop(){
  clearInterval(dbTimer); dbTimer=null;
  document.removeEventListener("keydown", dbEsc);
}
function dbEsc(e){ if(e.key==="Escape") toggleDashboard(); }
async function dbWeather(){
  try{
    const city = wGet("tbl_w_city","Tokyo");
    const g = await (await fetch("https://geocoding-api.open-meteo.com/v1/search?name="+encodeURIComponent(city)+"&count=1&language=ja")).json();
    const loc = g.results&&g.results[0]; if(!loc) return;
    const f = await (await fetch(`https://api.open-meteo.com/v1/forecast?latitude=${loc.latitude}&longitude=${loc.longitude}&current=temperature_2m,weather_code&timezone=auto`)).json();
    const c=f.current||{}; const ic=(WMO[c.weather_code]||["🌡",""])[0];
    document.getElementById("dbWeather").textContent = ic+" "+Math.round(c.temperature_2m??0)+"°C "+(WMO[c.weather_code]||["",""])[1];
    weatherAlertCheck(c, loc.name||city);
  }catch(e){}
}
async function dbPhoto(){
  try{
    const dir = wGet("tbl_w_photo_path","/sdcard/DCIM/Camera");
    const j = await (await api("/api/files?path="+encodeURIComponent(dir))).json();
    const imgs = (j.entries||[]).filter(e=>!e.dir && isImgExt(e.name));
    if(!imgs.length) return;
    if(dbPhotoIdx>=imgs.length) dbPhotoIdx=0;
    const el = document.getElementById("dbPhoto");
    el.src = "/api/file?path="+encodeURIComponent(imgs[dbPhotoIdx].path)+"&inline=1";
    dbPhotoIdx++;
  }catch(e){}
}
async function dbQuake(){
  try{
    const j = await (await api("/api/quake")).json();
    const el = document.getElementById("dbQuake");
    const list = j.recent||[];
    if(!list.length){
      const last = j.last;
      el.textContent = last && last.anm ? `${last.anm}（${T("震度")}${last.maxi||"?"}）` : T("最新情報なし");
      return;
    }
    const q = list[list.length-1];
    el.innerHTML = `${esc(q.anm||"?")}　M${esc(q.mag||"-")}　${T("震度")}${esc(q.maxi||"-")}　${esc(q.at||"")}`;
  }catch(e){ document.getElementById("dbQuake").textContent=T("取得失敗"); }
}
function dbMemo(){
  const ta = document.getElementById("dbMemo");
  ta.value = wGet("tbl_w_memo_text","");
  ta.oninput = ()=>{ wSet("tbl_w_memo_text", ta.value); };
}
