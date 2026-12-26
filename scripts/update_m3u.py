import concurrent.futures
import urllib.request
from pathlib import Path

SOURCES = [
    ("Marathi", "https://iptv-org.github.io/iptv/languages/mar.m3u"),
    ("Hindi", "https://iptv-org.github.io/iptv/languages/hin.m3u"),
]
OUT_FILE = Path("my_channels.m3u")
HEADERS = {"User-Agent": "Mozilla/5.0 (Linux; Android TV)"}


def fetch_entries(label: str, url: str) -> list[tuple[str, str]]:
    req = urllib.request.Request(url, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=15) as r:
        lines = r.read().decode("utf-8", errors="ignore").splitlines()
    entries, extinf = [], ""
    for line in lines:
        line = line.strip()
        if line.startswith("#EXTINF"):
            extinf = line if "group-title=" in line else f'{line.replace(",", f" group-title=\"{label}\",", 1)}'
        elif line.startswith("http") and extinf:
            entries.append((extinf, line))
            extinf = ""
    return entries


def is_alive(item: tuple[str, str]) -> bool:
    _, url = item
    for method in ("HEAD", "GET"):
        try:
            req = urllib.request.Request(url, headers=HEADERS, method=method)
            with urllib.request.urlopen(req, timeout=5) as r:
                if 200 <= r.status < 400:
                    return True
        except Exception:
            continue
    return False


def main() -> None:
    seen, candidates = set(), []
    for label, src in SOURCES:
        for extinf, url in fetch_entries(label, src):
            if url not in seen:
                seen.add(url)
                candidates.append((extinf, url))

    with concurrent.futures.ThreadPoolExecutor(max_workers=16) as pool:
        alive = [item for item, ok in zip(candidates, pool.map(is_alive, candidates)) if ok]

    out_lines = ["#EXTM3U"]
    for extinf, url in alive:
        out_lines.append(extinf)
        out_lines.append(url)
    OUT_FILE.write_text("\n".join(out_lines) + "\n", encoding="utf-8")
    print(f"Saved {len(alive)} working channels out of {len(candidates)}")


if __name__ == "__main__":
    main()
