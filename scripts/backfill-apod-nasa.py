#!/usr/bin/env python3
"""Backfill backend/service/src/main/resources/apod_data.json from science.nasa.gov.

Uses NASA's public WordPress endpoint (no API key required):
    https://science.nasa.gov/wp-json/wp/v2/apod-basic
"""

from __future__ import annotations

import argparse
import concurrent.futures
import html as html_lib
import json
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any, Dict, List, Optional

API_URL = "https://science.nasa.gov/wp-json/wp/v2/apod-basic"
DEFAULT_OUT = Path(__file__).resolve().parent.parent / "backend" / "service" / "src" / "main" / "resources" / "apod_data.json"

IMG_SRC_RE = re.compile(r'<img[^>]+src=["\']([^"\']+)["\']', re.IGNORECASE)
IFRAME_SRC_RE = re.compile(r'<iframe[^>]+src=["\']([^"\']+)["\']', re.IGNORECASE)
MP4_RE = re.compile(r'(?:src|href)=["\']([^"\']+\.mp4[^"\']*)["\']', re.IGNORECASE)
TAG_RE = re.compile(r"<[^>]*>")
WS_RE = re.compile(r"\s+")


def normalize_url(raw: Optional[str]) -> str:
    value = (raw or "").strip()
    if value.startswith("//"):
        return f"https:{value}"
    return value


def strip_html(raw: Optional[str]) -> str:
    if not raw:
        return ""
    text = re.sub(r"<br\s*/?>", " ", raw, flags=re.IGNORECASE)
    text = TAG_RE.sub("", text)
    text = html_lib.unescape(text)
    return WS_RE.sub(" ", text).strip()


def normalize_record(record: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    date = (record.get("date") or "").strip()
    if not date:
        return None

    basic_html = record.get("basic_html") or ""
    media_type = (record.get("media_type") or "image").strip().lower()
    hdurl = normalize_url(record.get("hdurl"))

    url = hdurl
    resolved_type = media_type

    if media_type == "video":
        iframe_match = IFRAME_SRC_RE.search(basic_html)
        mp4_match = MP4_RE.search(basic_html)
        video_url = normalize_url(
            iframe_match.group(1) if iframe_match else (mp4_match.group(1) if mp4_match else "")
        )
        if video_url:
            url = video_url
        elif hdurl:
            resolved_type = "image"
            url = hdurl
    else:
        img_match = IMG_SRC_RE.search(basic_html)
        img_url = normalize_url(img_match.group(1) if img_match else "")
        url = img_url or hdurl

    explanation = strip_html(record.get("explanation"))
    explanation = re.sub(r"^Explanation:\s*", "", explanation, flags=re.IGNORECASE)
    explanation = re.sub(r"\s*Tomorrow's picture:.*$", "", explanation, flags=re.IGNORECASE).strip()

    item: Dict[str, Any] = {
        "date": date,
        "title": strip_html(record.get("title")),
        "explanation": explanation,
        "credit": strip_html(record.get("credit") or record.get("copyright")),
        "copyright": strip_html(record.get("copyright")),
        "media_type": resolved_type,
        "service_version": "v1",
        "url": url,
    }
    if hdurl:
        item["hdurl"] = hdurl
    return item


def fetch_page(page: int, per_page: int = 25, retries: int = 4) -> tuple[List[Dict[str, Any]], int]:
    url = f"{API_URL}?per_page={per_page}&page={page}"
    req = urllib.request.Request(url, headers={"User-Agent": "apod-monorepo-sync/1.0"})
    last_err: Optional[Exception] = None
    for attempt in range(1, retries + 1):
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                total_pages = int(resp.headers.get("X-WP-TotalPages", "1"))
                payload = json.loads(resp.read().decode("utf-8"))
                return payload if isinstance(payload, list) else [], total_pages
        except Exception as exc:  # noqa: BLE001
            last_err = exc
            if attempt == retries:
                raise
    raise RuntimeError(f"Failed page {page}: {last_err}")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    parser.add_argument("--max-pages", type=int, default=0, help="0 = fetch all pages")
    parser.add_argument("--workers", type=int, default=10)
    args = parser.parse_args()

    first_records, total_pages = fetch_page(1)
    if args.max_pages > 0:
        total_pages = min(total_pages, args.max_pages)
    print(f"Fetching {total_pages} pages (25 records/page) with {args.workers} workers...", flush=True)

    by_date: Dict[str, Dict[str, Any]] = {}
    for raw in first_records:
        norm = normalize_record(raw)
        if norm:
            by_date[norm["date"]] = norm

    pages = list(range(2, total_pages + 1))
    done = 1
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as pool:
        futures = {pool.submit(fetch_page, p): p for p in pages}
        for fut in concurrent.futures.as_completed(futures):
            p = futures[fut]
            try:
                recs, _ = fut.result()
                for raw in recs:
                    norm = normalize_record(raw)
                    if norm:
                        by_date[norm["date"]] = norm
            except Exception as exc:  # noqa: BLE001
                print(f"WARNING: page {p} failed: {exc}", file=sys.stderr, flush=True)
            done += 1
            if done % 50 == 0 or done == total_pages:
                print(f"Progress: {done}/{total_pages} pages ({len(by_date)} unique records)", flush=True)

    # Sort oldest -> newest to match existing apod_data.json convention
    sorted_records = sorted(by_date.values(), key=lambda r: r["date"])

    # If partial backfill, merge onto existing file rather than overwriting older history
    if args.max_pages > 0 and args.out.exists():
        with args.out.open("r", encoding="utf-8") as f:
            existing = json.load(f)
        merged = {r["date"]: r for r in existing if isinstance(r, dict) and r.get("date")}
        merged.update(by_date)
        sorted_records = sorted(merged.values(), key=lambda r: r["date"])

    max_url = max((len(r.get("url") or "") for r in sorted_records), default=0)
    max_hdurl = max((len(r.get("hdurl") or "") for r in sorted_records), default=0)
    print(f"Max URL length: {max_url}, max hdurl length: {max_hdurl}", flush=True)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("w", encoding="utf-8") as f:
        json.dump(sorted_records, f, indent=2, ensure_ascii=False)
        f.write("\n")

    newest = sorted_records[-1] if sorted_records else {}
    print(
        f"Wrote {len(sorted_records)} records to {args.out}. "
        f"Newest: {newest.get('date')} ({newest.get('media_type')}) -> {newest.get('url')}",
        flush=True,
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
