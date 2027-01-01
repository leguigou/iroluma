"""Le dépôt d'APK sur le disque : liste, dernière version, rétention. Ni HTTP ni HTML."""
import json
import os
import re
from datetime import datetime, timezone
from urllib.parse import unquote

import config
import store
from store import iso


def save_json(path, data):
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
    os.replace(tmp, path)


def load_apks():
    try:
        with open(config.APK_INDEX, encoding="utf-8") as f:
            meta = json.load(f)
    except (OSError, ValueError):
        meta = {}
    # Le disque fait foi : un fichier déposé à la main apparaît aussi.
    if os.path.isdir(config.APK_DIR):
        for name in os.listdir(config.APK_DIR):
            full = os.path.join(config.APK_DIR, name)
            if not os.path.isfile(full) or name.startswith(".") or name in meta:
                continue
            st = os.stat(full)
            meta[name] = {
                "file": name,
                "project": config.APP_NAME,
                "version": "",
                "size": st.st_size,
                "uploadedAt": iso(datetime.fromtimestamp(st.st_mtime, timezone.utc)),
                "sha256": "",
                "note": "",
            }
    items = [v for v in meta.values() if os.path.isfile(os.path.join(config.APK_DIR, v.get("file", "")))]
    items.sort(key=lambda x: (x.get("uploadedAt", ""), x.get("file", "")), reverse=True)
    return items


def split_version(raw):
    match = re.match(r"\s*([\w.\-+]+)\s*\((\d+)\)", raw or "")
    if match:
        return match.group(1), match.group(2)
    return (raw or "").strip(), ""


def latest_apk():
    """Dernier APK publié : le plus grand versionCode, à égalité le plus récent."""
    best = None
    for item in load_apks():  # déjà trié du plus récent au plus ancien
        name, code = split_version(item.get("version", ""))
        if not code.isdigit():
            continue
        if best is None or int(code) > best[0]:
            best = (int(code), name, item)
    return best


def prune_apks():
    """Ne garde que les APK_KEEP plus récents ; jamais celui de latest.apk."""
    if config.APK_KEEP <= 0 or not os.path.isdir(config.APK_DIR):
        return
    items = load_apks()
    if len(items) <= config.APK_KEEP:
        return
    best = latest_apk()
    protected = best[2].get("file") if best else None
    removed = []
    for it in items[config.APK_KEEP:]:
        name = it.get("file", "")
        if not name or name == protected:
            continue
        try:
            os.unlink(os.path.join(config.APK_DIR, name))
            removed.append(name)
        except OSError:
            pass
    if not removed:
        return
    with store.LOCK:
        try:
            with open(config.APK_INDEX, encoding="utf-8") as f:
                meta = json.load(f)
        except (OSError, ValueError):
            meta = {}
        for name in removed:
            meta.pop(name, None)
        save_json(config.APK_INDEX, meta)
    print(f"{len(removed)} ancien(s) APK supprime(s), {config.APK_KEEP} conserve(s)", flush=True)


def safe_name(raw):
    name = unquote(raw or "").strip().replace("\\", "/").split("/")[-1]
    name = re.sub(r"[^A-Za-z0-9._-]", "_", name)
    if not name or name.startswith("."):
        return ""
    return name[:120]
