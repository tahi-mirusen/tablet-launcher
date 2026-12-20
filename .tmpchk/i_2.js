
// PWA Service Worker（HTTPS/localhostのみ有効。HTTPのLAN IPではブラウザが登録を拒否する）
if("serviceWorker" in navigator){
  navigator.serviceWorker.register("/sw.js").catch(()=>{});
}
