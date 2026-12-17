#!/usr/bin/env python3
"""SevTabOS データ収集 受信サーバー（PC側）

タブレットの Collector が POST してきた JSONL データを
このスクリプトと同じフォルダの collected-data/ に日別ファイルで保存します。

使い方:
    python collector_receiver.py [ポート]      # 既定ポート 8790

タブレット側の設定 → データ収集 → 送信先URL に
    http://<このPCのIPアドレス>:8790
を入力してください（例: http://192.168.2.5:8790）

受信データは匿名化されています（ユーザー名・ファイル名・通知本文などは含まれません）。
"""

import json
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8790
OUT_DIR = Path(__file__).resolve().parent / "collected-data"
OUT_DIR.mkdir(exist_ok=True)
_lock = threading.Lock()
_stats = {"posts": 0, "bytes": 0, "last": 0.0, "files": {}}


def _safe_name(raw: str) -> str:
    """ファイル名を d_YYYY-MM-DD.jsonl 形式に制限"""
    name = Path(raw).name
    if not (name.startswith("d_") and name.endswith(".jsonl")):
        return "unknown.jsonl"
    return name


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):  # アクセスログは抑制
        pass

    def _send(self, code: int, body: bytes = b"", ctype: str = "text/plain; charset=utf-8"):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)

    def do_GET(self):
        u = urlparse(self.path)
        if u.path in ("/", "/status"):
            s = {
                "ok": True,
                "posts": _stats["posts"],
                "bytes": _stats["bytes"],
                "last": _stats["last"],
                "files": _stats["files"],
                "outDir": str(OUT_DIR),
            }
            self._send(200, json.dumps(s, ensure_ascii=False, indent=2).encode(),
                       "application/json; charset=utf-8")
            return
        if u.path == "/files":
            files = sorted(OUT_DIR.glob("*.jsonl"))
            body = "\n".join(f"{f.name}\t{f.stat().st_size} bytes" for f in files)
            self._send(200, body.encode() or b"(no files)")
            return
        self._send(404, b"not found")

    def do_POST(self):
        # /ingest?name=d_YYYY-MM-DD.jsonl または任意パス（nameパラメータ優先）
        u = urlparse(self.path)
        q = parse_qs(u.query)
        name = _safe_name(q.get("name", [Path(u.path).name or "unknown.jsonl"])[0])
        try:
            length = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            length = 0
        if length <= 0 or length > 64 * 1024 * 1024:
            self._send(400, b"bad length")
            return
        data = self.rfile.read(length)
        dest = OUT_DIR / name
        with _lock:
            # 追記（同一ファイルへの部分送信を順に連結）
            with dest.open("ab") as f:
                f.write(data)
            _stats["posts"] += 1
            _stats["bytes"] += len(data)
            _stats["last"] = time.time()
            _stats["files"][name] = dest.stat().st_size
        self._send(200, b'{"ok":true}')


if __name__ == "__main__":
    # 同一LANのタブレットから届くよう 0.0.0.0 で待ち受け
    server = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    print(f"SevTabOS collector receiver")
    print(f"  listening : http://0.0.0.0:{PORT}")
    print(f"  save to   : {OUT_DIR}")
    print(f"  status    : http://localhost:{PORT}/status")
    print(f"  files     : http://localhost:{PORT}/files")
    print("Ctrl+C で終了")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
