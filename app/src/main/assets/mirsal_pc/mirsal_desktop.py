#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Mirsal Desktop (مرسال للكمبيوتر)
Standalone Python 3 Desktop Application for communicating with Mirsal Android App.
Features:
- Pure Python GUI (Tkinter / ttk) — no web browser, no Flask, no Chrome required.
- Local SQLite database (mirsal_data/mirsal_pc.db) storing persistent chat & file history.
- Local files directory (mirsal_data/files/) storing all downloaded images & attachments.
- Supports Wi-Fi, Hotspot, LAN Auto-Discovery (UDP), and 1-click USB ADB Tunnel (VPN-safe).
"""

from __future__ import annotations

import datetime
import http.client
import json
import mimetypes
import os
import platform
import queue
import shutil
import socket
import sqlite3
import subprocess
import threading
import time
from pathlib import Path
import urllib.parse

try:
    import tkinter as tk
    from tkinter import filedialog, messagebox, scrolledtext, ttk
    HAS_TK = True
except ImportError:
    tk = None  # type: ignore[assignment]
    filedialog = None  # type: ignore[assignment]
    messagebox = None  # type: ignore[assignment]
    scrolledtext = None  # type: ignore[assignment]
    ttk = None  # type: ignore[assignment]
    HAS_TK = False

try:
    from PIL import Image, ImageTk  # Optional for inline image thumbnails
    HAS_PIL = True
except Exception:
    HAS_PIL = False

APP_TITLE = "مرسال للكمبيوتر • Mirsal Desktop"
DEFAULT_PORT = 8080
DISCOVERY_UDP_PORT = 45678
CHUNK_SIZE = 65536


def format_size(num_bytes: int) -> str:
    if num_bytes <= 0:
        return "0 B"
    if num_bytes < 1024:
        return f"{num_bytes} B"
    kb = num_bytes / 1024.0
    if kb < 1024:
        return f"{kb:.1f} KB"
    mb = kb / 1024.0
    if mb < 1024:
        return f"{mb:.2f} MB"
    return f"{mb / 1024.0:.2f} GB"


def format_time(ts_ms: int) -> str:
    if not ts_ms:
        return ""
    dt = datetime.datetime.fromtimestamp(ts_ms / 1000.0)
    return dt.strftime("%Y-%m-%d %H:%M")


def open_path_in_os(path: Path) -> None:
    target = str(path)
    system = platform.system()
    if system == "Windows":
        os.startfile(target)  # type: ignore[attr-defined]
    elif system == "Darwin":
        subprocess.Popen(["open", target])
    else:
        subprocess.Popen(["xdg-open", target])


def find_adb_executable() -> str | None:
    adb_in_path = shutil.which("adb")
    if adb_in_path:
        return adb_in_path
    candidates = []
    if platform.system() == "Windows":
        local_app = os.environ.get("LOCALAPPDATA", "")
        user_prof = os.environ.get("USERPROFILE", "")
        candidates.extend([
            os.path.join(local_app, "Android", "Sdk", "platform-tools", "adb.exe"),
            os.path.join(user_prof, "platform-tools", "adb.exe"),
            os.path.join(str(Path(__file__).resolve().parent), "adb.exe"),
        ])
    else:
        home = os.path.expanduser("~")
        candidates.extend([
            os.path.join(home, "Android", "Sdk", "platform-tools", "adb"),
            os.path.join(home, "Library", "Android", "sdk", "platform-tools", "adb"),
            "/usr/local/bin/adb",
            "/usr/bin/adb",
        ])
    for cand in candidates:
        if cand and os.path.isfile(cand):
            return cand
    return None


class LocalDatabase:
    """SQLite database manager inside mirsal_data/mirsal_pc.db."""

    def __init__(self, base_dir: Path):
        self.base_dir = base_dir
        self.data_dir = base_dir / "mirsal_data"
        self.files_dir = self.data_dir / "files"
        self.data_dir.mkdir(parents=True, exist_ok=True)
        self.files_dir.mkdir(parents=True, exist_ok=True)
        self.db_path = self.data_dir / "mirsal_pc.db"
        self._lock = threading.Lock()
        self._conn = sqlite3.connect(str(self.db_path), check_same_thread=False)
        self._conn.row_factory = sqlite3.Row
        self._init_schema()

    def _init_schema(self) -> None:
        with self._lock:
            cur = self._conn.cursor()
            cur.execute(
                """
                CREATE TABLE IF NOT EXISTS settings (
                    key TEXT PRIMARY KEY,
                    value TEXT NOT NULL
                )
                """
            )
            cur.execute(
                """
                CREATE TABLE IF NOT EXISTS sessions (
                    id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    subtitle TEXT NOT NULL DEFAULT '',
                    last_timestamp INTEGER NOT NULL DEFAULT 0
                )
                """
            )
            cur.execute(
                """
                CREATE TABLE IF NOT EXISTS messages (
                    local_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    remote_id INTEGER NOT NULL,
                    session_id TEXT NOT NULL,
                    sender TEXT NOT NULL,
                    sender_name TEXT NOT NULL,
                    msg_type TEXT NOT NULL,
                    text_content TEXT NOT NULL DEFAULT '',
                    file_name TEXT NOT NULL DEFAULT '',
                    file_size_bytes INTEGER NOT NULL DEFAULT 0,
                    mime_type TEXT NOT NULL DEFAULT '',
                    local_file_path TEXT NOT NULL DEFAULT '',
                    speed_label TEXT NOT NULL DEFAULT '',
                    timestamp INTEGER NOT NULL DEFAULT 0,
                    UNIQUE(session_id, remote_id)
                )
                """
            )
            cur.execute(
                """
                INSERT OR IGNORE INTO sessions (id, title, subtitle, last_timestamp)
                VALUES ('pc_portal', 'بوابة الكمبيوتر', 'المحادثة الرئيسية مع الهاتف', 0)
                """
            )
            self._conn.commit()

    def get_setting(self, key: str, default: str = "") -> str:
        with self._lock:
            row = self._conn.execute("SELECT value FROM settings WHERE key = ?", (key,)).fetchone()
            return row["value"] if row else default

    def set_setting(self, key: str, value: str) -> None:
        with self._lock:
            self._conn.execute(
                "INSERT INTO settings (key, value) VALUES (?, ?) "
                "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                (key, value),
            )
            self._conn.commit()

    def upsert_session(self, session_id: str, title: str, subtitle: str, last_ts: int) -> None:
        with self._lock:
            self._conn.execute(
                """
                INSERT INTO sessions (id, title, subtitle, last_timestamp)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    title = excluded.title,
                    subtitle = excluded.subtitle,
                    last_timestamp = MAX(sessions.last_timestamp, excluded.last_timestamp)
                """,
                (session_id, title, subtitle, last_ts),
            )
            self._conn.commit()

    def list_sessions(self) -> list[dict]:
        with self._lock:
            rows = self._conn.execute(
                "SELECT id, title, subtitle, last_timestamp FROM sessions ORDER BY last_timestamp DESC, id ASC"
            ).fetchall()
            return [dict(r) for r in rows]

    def get_max_remote_id(self, session_id: str) -> int:
        with self._lock:
            row = self._conn.execute(
                "SELECT COALESCE(MAX(remote_id), 0) AS max_id FROM messages WHERE session_id = ? AND remote_id > 0",
                (session_id,),
            ).fetchone()
            return int(row["max_id"]) if row else 0

    def upsert_message(self, msg: dict, local_file_path: str = "") -> None:
        with self._lock:
            self._conn.execute(
                """
                INSERT INTO messages (
                    remote_id, session_id, sender, sender_name, msg_type,
                    text_content, file_name, file_size_bytes, mime_type,
                    local_file_path, speed_label, timestamp
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(session_id, remote_id) DO UPDATE SET
                    text_content = excluded.text_content,
                    local_file_path = CASE
                        WHEN excluded.local_file_path != '' THEN excluded.local_file_path
                        ELSE messages.local_file_path
                    END,
                    speed_label = excluded.speed_label
                """,
                (
                    int(msg.get("id", 0)),
                    msg.get("sessionId", "pc_portal"),
                    msg.get("sender", "PEER"),
                    msg.get("senderName", ""),
                    msg.get("type", "TEXT"),
                    msg.get("textContent", ""),
                    msg.get("fileName", ""),
                    int(msg.get("fileSizeBytes", 0) or 0),
                    msg.get("mimeType", ""),
                    local_file_path,
                    msg.get("speedLabel", ""),
                    int(msg.get("timestamp", 0) or 0),
                ),
            )
            self._conn.commit()

    def get_messages(self, session_id: str, search_query: str = "") -> list[dict]:
        with self._lock:
            q = search_query.strip()
            if q:
                like = f"%{q}%"
                rows = self._conn.execute(
                    """
                    SELECT * FROM messages
                    WHERE session_id = ? AND (text_content LIKE ? OR file_name LIKE ?)
                    ORDER BY timestamp ASC, remote_id ASC, local_id ASC
                    """,
                    (session_id, like, like),
                ).fetchall()
            else:
                rows = self._conn.execute(
                    """
                    SELECT * FROM messages
                    WHERE session_id = ?
                    ORDER BY timestamp ASC, remote_id ASC, local_id ASC
                    """,
                    (session_id,),
                ).fetchall()
            return [dict(r) for r in rows]

    def get_stats(self) -> tuple[int, int]:
        with self._lock:
            row = self._conn.execute(
                "SELECT COUNT(*) AS cnt, COALESCE(SUM(file_size_bytes), 0) AS total_bytes FROM messages"
            ).fetchone()
            return (int(row["cnt"]), int(row["total_bytes"])) if row else (0, 0)

    def unique_file_path(self, filename: str) -> Path:
        safe = "".join(c if (c.isalnum() or c in "._- ") else "_" for c in filename).strip()
        if not safe:
            safe = f"file_{int(time.time())}"
        candidate = self.files_dir / safe
        if candidate.exists():
            stem = candidate.stem
            suffix = candidate.suffix
            candidate = self.files_dir / f"{stem}_{int(time.time())}{suffix}"
        return candidate

    def close(self) -> None:
        with self._lock:
            self._conn.close()


class MirsalDesktopApp:
    def __init__(self, root: "tk.Tk"):
        self.root = root
        self.root.title(APP_TITLE)
        self.root.geometry("1080x720")
        self.root.minsize(840, 560)

        self.db = LocalDatabase(Path(__file__).resolve().parent)
        self.ui_queue: queue.Queue = queue.Queue()
        self.image_refs: list = []

        self.host_var = tk.StringVar(value=self.db.get_setting("last_host", "192.168.1.10"))
        self.port_var = tk.StringVar(value=self.db.get_setting("last_port", str(DEFAULT_PORT)))
        self.pc_name_var = tk.StringVar(value=self.db.get_setting("pc_name", socket.gethostname() or "Mirsal PC"))
        self.search_var = tk.StringVar(value="")
        self.status_var = tk.StringVar(value="غير متصل — يعمل بوضع السجل المحلي (SQLite)")
        self.progress_var = tk.DoubleVar(value=0.0)
        self.progress_text_var = tk.StringVar(value="")

        self.current_session_id = self.db.get_setting("last_session_id", "pc_portal")
        self.connected = False
        self.phone_device_name = ""
        self._closing = False
        self._stop_event = threading.Event()
        self._sync_thread: threading.Thread | None = None

        self._configure_styles()
        self._build_ui()
        self._refresh_sessions_ui()
        self._refresh_messages_ui()
        self._refresh_stats_ui()

        self.root.protocol("WM_DELETE_WINDOW", self._on_close)
        self.root.after(120, self._process_ui_queue)

    def _configure_styles(self) -> None:
        style = ttk.Style()
        try:
            style.theme_use("clam")
        except Exception:
            pass
        style.configure("TFrame", background="#F3F6F4")
        style.configure("Sidebar.TFrame", background="#FFFFFF")
        style.configure("Header.TFrame", background="#064E3B")
        style.configure("Header.TLabel", background="#064E3B", foreground="#FFFFFF", font=("Segoe UI", 12, "bold"))
        style.configure("SubHeader.TLabel", background="#064E3B", foreground="#A7F3D0", font=("Segoe UI", 9))
        style.configure("Accent.TButton", font=("Segoe UI", 10, "bold"))

    def _build_ui(self) -> None:
        # Top Header Bar
        header = ttk.Frame(self.root, style="Header.TFrame", padding=(14, 10))
        header.pack(fill=tk.X)

        left_head = ttk.Frame(header, style="Header.TFrame")
        left_head.pack(side=tk.RIGHT, fill=tk.Y)
        ttk.Label(left_head, text="مرسال للكمبيوتر (Python + SQLite)", style="Header.TLabel").pack(anchor=tk.E)
        ttk.Label(left_head, textvariable=self.status_var, style="SubHeader.TLabel").pack(anchor=tk.E)

        right_head = ttk.Frame(header, style="Header.TFrame")
        right_head.pack(side=tk.LEFT, fill=tk.Y)
        ttk.Button(right_head, text="فتح مجلد الملفات", command=self._open_files_folder).pack(side=tk.LEFT, padx=4)
        ttk.Button(right_head, text="معلومات قاعدة البيانات", command=self._show_db_info).pack(side=tk.LEFT, padx=4)

        # Main Paned Layout
        body = ttk.PanedWindow(self.root, orient=tk.HORIZONTAL)
        body.pack(fill=tk.BOTH, expand=True)

        # Chat Area (Left in LTR packing, main panel)
        chat_container = ttk.Frame(body, padding=10)
        body.add(chat_container, weight=3)

        # Search bar
        search_bar = ttk.Frame(chat_container)
        search_bar.pack(fill=tk.X, pady=(0, 8))
        ttk.Label(search_bar, text="بحث في السجل:").pack(side=tk.RIGHT, padx=(6, 0))
        search_entry = ttk.Entry(search_bar, textvariable=self.search_var, justify="right")
        search_entry.pack(side=tk.RIGHT, fill=tk.X, expand=True, padx=4)
        search_entry.bind("<KeyRelease>", lambda _e: self._refresh_messages_ui())
        ttk.Button(search_bar, text="تحديث", command=self._refresh_messages_ui).pack(side=tk.LEFT)

        # Scrollable Canvas for WhatsApp-style bubbles
        feed_frame = ttk.Frame(chat_container)
        feed_frame.pack(fill=tk.BOTH, expand=True)

        self.canvas = tk.Canvas(feed_frame, bg="#E5DDD5", highlightthickness=0)
        scrollbar = ttk.Scrollbar(feed_frame, orient=tk.VERTICAL, command=self.canvas.yview)
        self.messages_frame = tk.Frame(self.canvas, bg="#E5DDD5")
        self.messages_frame.bind(
            "<Configure>",
            lambda _e: self.canvas.configure(scrollregion=self.canvas.bbox("all")),
        )
        self.canvas_window = self.canvas.create_window((0, 0), window=self.messages_frame, anchor="nw")
        self.canvas.configure(yscrollcommand=scrollbar.set)
        self.canvas.bind(
            "<Configure>",
            lambda e: self.canvas.itemconfigure(self.canvas_window, width=e.width),
        )
        self.canvas.bind_all("<MouseWheel>", self._on_mousewheel)

        scrollbar.pack(side=tk.RIGHT, fill=tk.Y)
        self.canvas.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)

        # Progress Bar
        self.progress_bar_frame = ttk.Frame(chat_container)
        self.progress_bar = ttk.Progressbar(self.progress_bar_frame, variable=self.progress_var, maximum=100)
        self.progress_label = ttk.Label(self.progress_bar_frame, textvariable=self.progress_text_var)
        self.progress_label.pack(side=tk.RIGHT, padx=6)
        self.progress_bar.pack(side=tk.LEFT, fill=tk.X, expand=True)

        # Bottom Composer
        composer = ttk.Frame(chat_container, padding=(0, 8, 0, 0))
        composer.pack(fill=tk.X)

        ttk.Button(composer, text="إرسال ملفات", command=self._pick_and_send_files).pack(side=tk.LEFT, padx=(0, 6))
        self.send_btn = ttk.Button(composer, text="إرسال", style="Accent.TButton", command=self._send_text_message)
        self.send_btn.pack(side=tk.LEFT, padx=(0, 6))

        self.msg_input = scrolledtext.ScrolledText(composer, height=3, wrap=tk.WORD, font=("Segoe UI", 10))
        self.msg_input.pack(side=tk.RIGHT, fill=tk.X, expand=True)
        self.msg_input.bind("<Return>", self._on_enter_pressed)

        # Sidebar (Right side: Connection & Sessions)
        sidebar = ttk.Frame(body, style="Sidebar.TFrame", padding=12)
        body.add(sidebar, weight=1)

        conn_box = ttk.LabelFrame(sidebar, text="الاتصال بالهاتف", padding=10)
        conn_box.pack(fill=tk.X, pady=(0, 10))

        ttk.Label(conn_box, text="اسم الكمبيوتر:").pack(anchor=tk.E)
        ttk.Entry(conn_box, textvariable=self.pc_name_var, justify="right").pack(fill=tk.X, pady=(2, 6))

        ttk.Label(conn_box, text="عنوان IP الهاتف (Wi-Fi / Hotspot):").pack(anchor=tk.E)
        ttk.Entry(conn_box, textvariable=self.host_var).pack(fill=tk.X, pady=(2, 6))

        ttk.Label(conn_box, text="المنفذ (Port):").pack(anchor=tk.E)
        ttk.Entry(conn_box, textvariable=self.port_var).pack(fill=tk.X, pady=(2, 8))

        btn_row1 = ttk.Frame(conn_box)
        btn_row1.pack(fill=tk.X, pady=2)
        self.connect_btn = ttk.Button(btn_row1, text="اتصال مباشر", command=self._connect_manual)
        self.connect_btn.pack(side=tk.RIGHT, fill=tk.X, expand=True, padx=(2, 0))
        self.disconnect_btn = ttk.Button(btn_row1, text="قطع", command=self._disconnect, state=tk.DISABLED)
        self.disconnect_btn.pack(side=tk.LEFT, fill=tk.X, expand=True, padx=(0, 2))

        ttk.Button(conn_box, text="بحث تلقائي عن الهاتف (Wi-Fi)", command=self._discover_phone_async).pack(
            fill=tk.X, pady=(6, 2)
        )
        ttk.Button(conn_box, text="اتصال عبر كيبل USB (تجاوز VPN)", command=self._connect_via_usb_adb).pack(
            fill=tk.X, pady=2
        )

        # Discovered devices listbox
        self.discovered_frame = ttk.LabelFrame(sidebar, text="الأجهزة المكتشفة", padding=6)
        self.discovered_list = tk.Listbox(self.discovered_frame, height=3)
        self.discovered_list.pack(fill=tk.X)
        self.discovered_list.bind("<<ListboxSelect>>", self._on_discovered_selected)
        self._discovered_peers: list[dict] = []

        # Sessions list
        sess_box = ttk.LabelFrame(sidebar, text="المحادثات المحفوظة", padding=8)
        sess_box.pack(fill=tk.BOTH, expand=True, pady=(6, 6))
        self.sessions_list = tk.Listbox(sess_box, font=("Segoe UI", 10))
        self.sessions_list.pack(fill=tk.BOTH, expand=True)
        self.sessions_list.bind("<<ListboxSelect>>", self._on_session_selected)
        self._session_ids: list[str] = []

        # Stats Footer
        self.stats_label = ttk.Label(sidebar, text="", font=("Segoe UI", 9))
        self.stats_label.pack(anchor=tk.E, pady=(4, 0))

    def _on_mousewheel(self, event) -> None:
        if platform.system() == "Darwin":
            self.canvas.yview_scroll(int(-1 * event.delta), "units")
        else:
            self.canvas.yview_scroll(int(-1 * (event.delta / 120)), "units")

    def _on_enter_pressed(self, event) -> str | None:
        if not (event.state & 0x1):  # Shift not held
            self._send_text_message()
            return "break"
        return None

    def _open_files_folder(self) -> None:
        try:
            open_path_in_os(self.db.files_dir)
        except Exception as exc:
            messagebox.showerror("خطأ", f"تعذر فتح المجلد: {exc}")

    def _show_db_info(self) -> None:
        cnt, total_bytes = self.db.get_stats()
        messagebox.showinfo(
            "مجلد وقاعدة بيانات مرسال",
            f"مسار قاعدة البيانات (SQLite):\n{self.db.db_path}\n\n"
            f"مجلد الملفات المستلمة:\n{self.db.files_dir}\n\n"
            f"إجمالي الرسائل المحفوظة: {cnt}\n"
            f"إجمالي حجم الملفات: {format_size(total_bytes)}",
        )

    def _save_connection_prefs(self) -> tuple[str, int, str]:
        host = self.host_var.get().strip() or "127.0.0.1"
        try:
            port = max(1024, min(65535, int(self.port_var.get().strip())))
        except ValueError:
            port = DEFAULT_PORT
            self.port_var.set(str(port))
        pc_name = self.pc_name_var.get().strip() or "Mirsal PC"
        self.db.set_setting("last_host", host)
        self.db.set_setting("last_port", str(port))
        self.db.set_setting("pc_name", pc_name)
        return host, port, pc_name

    def _connect_manual(self) -> None:
        host, port, _ = self._save_connection_prefs()
        self._start_connection(host, port)

    def _connect_via_usb_adb(self) -> None:
        _, port, _ = self._save_connection_prefs()
        adb_exe = find_adb_executable()
        if not adb_exe:
            messagebox.showwarning(
                "أداة ADB غير موجودة",
                "لم يتم العثور على adb.exe على جهازك.\n"
                "قم بتثبيت Android Platform Tools أو فعّل 'ربط USB' من الهاتف واستخدم عنوان IP الشبكة.",
            )
            return

        def worker() -> None:
            try:
                subprocess.run([adb_exe, "start-server"], check=False, capture_output=True)
                res = subprocess.run(
                    [adb_exe, "forward", f"tcp:{port}", f"tcp:{port}"],
                    capture_output=True,
                    text=True,
                )
                if res.returncode != 0:
                    err = (res.stderr or res.stdout or "تأكد من توصيل السلك وتفعيل تصحيح أخطاء USB").strip()
                    self.ui_queue.put(("error", f"فشل ربط USB ADB:\n{err}"))
                    return
                self.ui_queue.put(("set_host_and_connect", ("127.0.0.1", port)))
            except Exception as exc:
                self.ui_queue.put(("error", f"تعذر تشغيل ADB: {exc}"))

        self.status_var.set("جاري إعداد نفق USB الآمن (تجاوز VPN)...")
        threading.Thread(target=worker, daemon=True).start()

    def _discover_phone_async(self) -> None:
        self.status_var.set("جاري البحث عن هواتف مرسال على الشبكة المحلية...")

        def worker() -> None:
            found: list[dict] = []
            seen_hosts: set[str] = set()
            sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            try:
                sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
                sock.settimeout(1.6)
                sock.sendto(b"MIRSAL_DISCOVER_V1", ("255.255.255.255", DISCOVERY_UDP_PORT))
                deadline = time.time() + 1.6
                while time.time() < deadline:
                    try:
                        data, addr = sock.recvfrom(2048)
                        ip = addr[0]
                        if ip in seen_hosts:
                            continue
                        info = json.loads(data.decode("utf-8"))
                        seen_hosts.add(ip)
                        found.append(
                            {
                                "host": ip,
                                "port": int(info.get("port", DEFAULT_PORT)),
                                "deviceName": info.get("deviceName", ip),
                            }
                        )
                    except socket.timeout:
                        break
                    except Exception:
                        continue
            finally:
                sock.close()
            self.ui_queue.put(("discovered", found))

        threading.Thread(target=worker, daemon=True).start()

    def _on_discovered_selected(self, _event) -> None:
        sel = self.discovered_list.curselection()
        if not sel:
            return
        peer = self._discovered_peers[sel[0]]
        self.host_var.set(peer["host"])
        self.port_var.set(str(peer["port"]))
        self._start_connection(peer["host"], peer["port"])

    def _start_connection(self, host: str, port: int) -> None:
        self._disconnect(silent=True)
        self._stop_event.clear()
        self.status_var.set(f"جاري الاتصال بـ {host}:{port} ...")
        self.connect_btn.configure(state=tk.DISABLED)

        def sync_loop() -> None:
            try:
                conn = http.client.HTTPConnection(host, port, timeout=4)
                conn.request("GET", "/api/info")
                resp = conn.getresponse()
                if resp.status != 200:
                    raise RuntimeError(f"HTTP {resp.status}")
                info = json.loads(resp.read().decode("utf-8"))
                conn.close()
            except Exception as exc:
                self.ui_queue.put(("connect_failed", f"تعذر الاتصال بـ {host}:{port}\n{exc}"))
                return

            self.ui_queue.put(("connected", (host, port, info.get("deviceName", "هاتف أندرويد"))))

            while not self._stop_event.is_set():
                try:
                    self._sync_sessions_once(host, port)
                    self._sync_messages_once(host, port, self.current_session_id)
                except Exception:
                    self.ui_queue.put(("status", f"إعادة محاولة الاتصال مع {host}:{port}..."))
                self._stop_event.wait(0.9)

        self._sync_thread = threading.Thread(target=sync_loop, daemon=True)
        self._sync_thread.start()

    def _disconnect(self, silent: bool = False) -> None:
        self._stop_event.set()
        self.connected = False
        self.connect_btn.configure(state=tk.NORMAL)
        self.disconnect_btn.configure(state=tk.DISABLED)
        if not silent:
            self.status_var.set("غير متصل — عرض السجل المحفوظ محلياً (SQLite)")

    def _sync_sessions_once(self, host: str, port: int) -> None:
        conn = http.client.HTTPConnection(host, port, timeout=4)
        conn.request("GET", "/api/sessions")
        resp = conn.getresponse()
        if resp.status == 200:
            items = json.loads(resp.read().decode("utf-8"))
            changed = False
            for s in items:
                self.db.upsert_session(
                    s["id"],
                    s.get("title", s["id"]),
                    s.get("subtitle", ""),
                    int(s.get("lastTimestamp", 0) or 0),
                )
                changed = True
            if changed:
                self.ui_queue.put(("refresh_sessions", None))
        conn.close()

    def _sync_messages_once(self, host: str, port: int, session_id: str) -> None:
        since_id = self.db.get_max_remote_id(session_id)
        conn = http.client.HTTPConnection(host, port, timeout=6)
        qs = urllib.parse.urlencode({"sessionId": session_id, "since": since_id})
        conn.request("GET", f"/api/messages?{qs}")
        resp = conn.getresponse()
        if resp.status != 200:
            conn.close()
            return
        items = json.loads(resp.read().decode("utf-8"))
        conn.close()
        if not items:
            return

        for msg in items:
            local_file = ""
            mtype = msg.get("type", "TEXT")
            if mtype in ("IMAGE", "FILE", "APK") and msg.get("fileName"):
                local_file = self._download_attachment_if_needed(host, port, msg)
            self.db.upsert_message(msg, local_file)

        self.ui_queue.put(("refresh_messages", None))

    def _download_attachment_if_needed(self, host: str, port: int, msg: dict) -> str:
        msg_id = int(msg["id"])
        file_name = msg.get("fileName") or f"file_{msg_id}"
        dest = self.db.unique_file_path(file_name)
        try:
            conn = http.client.HTTPConnection(host, port, timeout=30)
            conn.request("GET", f"/api/files/{msg_id}")
            resp = conn.getresponse()
            if resp.status == 200:
                total = int(resp.getheader("Content-Length") or msg.get("fileSizeBytes") or 0)
                downloaded = 0
                with open(dest, "wb") as f:
                    while True:
                        chunk = resp.read(CHUNK_SIZE)
                        if not chunk:
                            break
                        f.write(chunk)
                        downloaded += len(chunk)
                        if total > 0:
                            pct = min(100.0, (downloaded / total) * 100.0)
                            self.ui_queue.put(("progress", (pct, f"تنزيل {file_name} ({pct:.0f}%)")))
                self.ui_queue.put(("progress_done", None))
                conn.close()
                return str(dest)
            conn.close()
        except Exception:
            self.ui_queue.put(("progress_done", None))
        return ""

    def _send_text_message(self) -> None:
        text = self.msg_input.get("1.0", tk.END).strip()
        if not text:
            return
        if not self.connected:
            messagebox.showwarning("غير متصل", "اتصل بالهاتف أولاً عبر Wi-Fi أو نقطة الاتصال أو كيبل USB.")
            return
        self.msg_input.delete("1.0", tk.END)
        host, port, pc_name = self._save_connection_prefs()
        session_id = self.current_session_id

        def worker() -> None:
            try:
                payload = json.dumps(
                    {"sessionId": session_id, "text": text, "senderName": pc_name},
                    ensure_ascii=False,
                ).encode("utf-8")
                conn = http.client.HTTPConnection(host, port, timeout=6)
                conn.request(
                    "POST",
                    "/api/messages",
                    body=payload,
                    headers={"Content-Type": "application/json; charset=UTF-8"},
                )
                resp = conn.getresponse()
                resp.read()
                conn.close()
                self._sync_messages_once(host, port, session_id)
            except Exception as exc:
                self.ui_queue.put(("error", f"تعذر إرسال الرسالة: {exc}"))

        threading.Thread(target=worker, daemon=True).start()

    def _pick_and_send_files(self) -> None:
        if not self.connected:
            messagebox.showwarning("غير متصل", "اتصل بالهاتف أولاً لإرسال الملفات.")
            return
        paths = filedialog.askopenfilenames(title="اختر ملفات أو صور لإرسالها إلى الهاتف")
        if not paths:
            return
        host, port, pc_name = self._save_connection_prefs()
        session_id = self.current_session_id

        def worker() -> None:
            for p in paths:
                file_path = Path(p)
                if not file_path.is_file():
                    continue
                size = file_path.stat().st_size
                mime, _ = mimetypes.guess_type(str(file_path))
                mime = mime or "application/octet-stream"
                try:
                    conn = http.client.HTTPConnection(host, port, timeout=60)
                    conn.putrequest("POST", "/api/upload")
                    conn.putheader("Content-Length", str(size))
                    conn.putheader("Content-Type", "application/octet-stream")
                    conn.putheader("X-File-Name", urllib.parse.quote(file_path.name, safe=""))
                    conn.putheader("X-Mime-Type", mime)
                    conn.putheader("X-Session-Id", session_id)
                    conn.putheader("X-Sender-Name", urllib.parse.quote(pc_name, safe=""))
                    conn.endheaders()

                    sent = 0
                    with open(file_path, "rb") as f:
                        while True:
                            chunk = f.read(CHUNK_SIZE)
                            if not chunk:
                                break
                            conn.send(chunk)
                            sent += len(chunk)
                            if size > 0:
                                pct = min(100.0, (sent / size) * 100.0)
                                self.ui_queue.put(("progress", (pct, f"إرسال {file_path.name} ({pct:.0f}%)")))

                    resp = conn.getresponse()
                    raw = resp.read()
                    conn.close()
                    if resp.status == 200:
                        msg_obj = json.loads(raw.decode("utf-8"))
                        self.db.upsert_message(msg_obj, str(file_path))
                        self.ui_queue.put(("refresh_messages", None))
                except Exception as exc:
                    self.ui_queue.put(("error", f"تعذر إرسال {file_path.name}: {exc}"))
                finally:
                    self.ui_queue.put(("progress_done", None))

        threading.Thread(target=worker, daemon=True).start()

    def _on_session_selected(self, _event) -> None:
        sel = self.sessions_list.curselection()
        if not sel:
            return
        sid = self._session_ids[sel[0]]
        if sid != self.current_session_id:
            self.current_session_id = sid
            self.db.set_setting("last_session_id", sid)
            self._refresh_messages_ui()

    def _refresh_sessions_ui(self) -> None:
        sessions = self.db.list_sessions()
        self.sessions_list.delete(0, tk.END)
        self._session_ids = []
        active_idx = 0
        for idx, s in enumerate(sessions):
            self._session_ids.append(s["id"])
            self.sessions_list.insert(tk.END, f"• {s['title']}")
            if s["id"] == self.current_session_id:
                active_idx = idx
        if self._session_ids:
            self.sessions_list.selection_set(active_idx)

    def _refresh_stats_ui(self) -> None:
        cnt, total_bytes = self.db.get_stats()
        self.stats_label.configure(text=f"SQLite: {cnt} رسالة • الملفات: {format_size(total_bytes)}")

    def _refresh_messages_ui(self) -> None:
        for child in self.messages_frame.winfo_children():
            child.destroy()
        self.image_refs.clear()

        msgs = self.db.get_messages(self.current_session_id, self.search_var.get())
        if not msgs:
            empty = tk.Label(
                self.messages_frame,
                text="لا توجد رسائل في هذه المحادثة بعد.\nاتصل بالهاتف وأرسل نصاً أو ملفاً، وسيُحفظ السجل تلقائياً في SQLite.",
                bg="#FFFFFF",
                fg="#54656F",
                font=("Segoe UI", 10),
                padx=20,
                pady=16,
            )
            empty.pack(pady=40, padx=24)
            self._refresh_stats_ui()
            return

        for msg in msgs:
            self._render_message_bubble(msg)

        self._refresh_stats_ui()
        self.root.after(50, lambda: self.canvas.yview_moveto(1.0))

    def _render_message_bubble(self, msg: dict) -> None:
        is_phone = msg.get("sender") == "ME"
        bg = "#FFFFFF" if is_phone else "#D9FDD3"
        anchor = "e" if is_phone else "w"
        sender_label = (self.phone_device_name or "الهاتف") if is_phone else (msg.get("sender_name") or "الكمبيوتر")

        row = tk.Frame(self.messages_frame, bg="#E5DDD5")
        row.pack(fill=tk.X, padx=12, pady=4)

        bubble = tk.Frame(row, bg=bg, padx=12, pady=8, bd=1, relief=tk.SOLID, highlightthickness=0)
        bubble.pack(anchor=anchor)

        tk.Label(
            bubble,
            text=sender_label,
            bg=bg,
            fg="#047857",
            font=("Segoe UI", 9, "bold"),
            anchor="e",
        ).pack(anchor="e")

        mtype = msg.get("msg_type", "TEXT")
        local_path = msg.get("local_file_path") or ""
        path_obj = Path(local_path) if local_path else None

        if mtype in ("IMAGE", "FILE", "APK"):
            fname = msg.get("file_name") or "ملف"
            fsize = format_size(int(msg.get("file_size_bytes", 0) or 0))
            if mtype == "IMAGE" and HAS_PIL and path_obj and path_obj.is_file():
                try:
                    img = Image.open(path_obj)
                    img.thumbnail((280, 220))
                    photo = ImageTk.PhotoImage(img)
                    self.image_refs.append(photo)
                    img_lbl = tk.Label(bubble, image=photo, bg=bg, cursor="hand2")
                    img_lbl.pack(pady=(4, 4))
                    img_lbl.bind("<Button-1>", lambda _e, p=path_obj: open_path_in_os(p))
                except Exception:
                    pass

            file_box = tk.Frame(bubble, bg="#F3F4F6", padx=8, pady=6)
            file_box.pack(fill=tk.X, pady=(4, 4))
            tk.Label(
                file_box,
                text=f"📎 {fname} ({fsize})",
                bg="#F3F4F6",
                fg="#111827",
                font=("Segoe UI", 9, "bold"),
            ).pack(side=tk.RIGHT, padx=(6, 0))
            if path_obj and path_obj.is_file():
                tk.Button(
                    file_box,
                    text="فتح",
                    bg="#064E3B",
                    fg="#FFFFFF",
                    relief=tk.FLAT,
                    padx=8,
                    command=lambda p=path_obj: open_path_in_os(p),
                ).pack(side=tk.LEFT)

        text_content = msg.get("text_content") or ""
        if text_content:
            tk.Label(
                bubble,
                text=text_content,
                bg=bg,
                fg="#111B21",
                font=("Segoe UI", 10),
                justify=tk.RIGHT,
                wraplength=460,
            ).pack(anchor="e", pady=(2, 2))

        meta_parts = [format_time(int(msg.get("timestamp", 0) or 0))]
        if msg.get("speed_label"):
            meta_parts.insert(0, f"⚡ {msg['speed_label']}")
        tk.Label(
            bubble,
            text="  •  ".join(p for p in meta_parts if p),
            bg=bg,
            fg="#54656F",
            font=("Segoe UI", 8),
        ).pack(anchor="w")

    def _process_ui_queue(self) -> None:
        try:
            while True:
                kind, payload = self.ui_queue.get_nowait()
                if kind == "connected":
                    host, port, phone_name = payload
                    self.connected = True
                    self.phone_device_name = phone_name
                    self.connect_btn.configure(state=tk.DISABLED)
                    self.disconnect_btn.configure(state=tk.NORMAL)
                    self.status_var.set(f"متصل بـ {phone_name} ({host}:{port})")
                elif kind == "connect_failed":
                    self.connected = False
                    self.connect_btn.configure(state=tk.NORMAL)
                    self.disconnect_btn.configure(state=tk.DISABLED)
                    self.status_var.set("فشل الاتصال — السجل المحلي متاح")
                    messagebox.showerror("تعذر الاتصال", payload)
                elif kind == "set_host_and_connect":
                    host, port = payload
                    self.host_var.set(host)
                    self.port_var.set(str(port))
                    self._start_connection(host, port)
                elif kind == "discovered":
                    peers = payload
                    self._discovered_peers = peers
                    self.discovered_list.delete(0, tk.END)
                    if peers:
                        self.discovered_frame.pack(fill=tk.X, pady=(6, 0))
                        for p in peers:
                            self.discovered_list.insert(tk.END, f"{p['deviceName']} ({p['host']}:{p['port']})")
                        self.status_var.set(f"تم العثور على {len(peers)} جهاز مرسال")
                    else:
                        self.status_var.set("لم يُعثر على أجهزة تلقائياً — أدخل IP الهاتف أو استخدم USB")
                elif kind == "refresh_sessions":
                    self._refresh_sessions_ui()
                elif kind == "refresh_messages":
                    self._refresh_messages_ui()
                elif kind == "progress":
                    pct, text = payload
                    self.progress_bar_frame.pack(fill=tk.X, pady=(6, 0))
                    self.progress_var.set(pct)
                    self.progress_text_var.set(text)
                elif kind == "progress_done":
                    self.progress_bar_frame.pack_forget()
                elif kind == "status":
                    self.status_var.set(payload)
                elif kind == "error":
                    messagebox.showerror("تنبيه", payload)
        except queue.Empty:
            pass
        if not self._closing:
            self.root.after(120, self._process_ui_queue)

    def _on_close(self) -> None:
        self._closing = True
        self._stop_event.set()
        self.db.close()
        self.root.destroy()


def main() -> None:
    if not HAS_TK or tk is None:
        raise SystemExit(
            "Tkinter GUI library is required. Install python3-tk on Linux, "
            "or use the standard Python installer on Windows/macOS."
        )
    root = tk.Tk()
    MirsalDesktopApp(root)
    root.mainloop()


if __name__ == "__main__":
    main()
