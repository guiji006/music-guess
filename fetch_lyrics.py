# -*- coding: utf-8 -*-
"""
拾音 · 歌词批量抓取器
=====================
扫描 music/ 下各板块的音频文件（命名规则：歌名 - 歌手 - 年代.mp3），
按「歌名 + 歌手」在网易云音乐搜索匹配的歌曲，把 LRC 歌词保存为同名 .lrc
（例如 music/华语经典/红豆 - 王菲 - 2003.mp3 → 红豆 - 王菲 - 2003.lrc）。

「接歌词」玩法只在存在有效歌词的歌曲上开放，后台会自动从 .lrc 中定位
重复出现的副歌片段并切成三句题（前两句提示 + 下一句作答）。

用法：
    python fetch_lyrics.py                     # 处理 music/ 下全部板块
    python fetch_lyrics.py --board 华语经典      # 只处理某个板块（可重复指定）
    python fetch_lyrics.py --force             # 覆盖已有的 .lrc
    python fetch_lyrics.py --limit 5           # 只处理前 N 首（调试用）

已存在的 .lrc 默认跳过，中断后重新运行即可从断点继续。
每次运行会追加记录到 tools/dl/歌词抓取日志.txt，没抓到的歌列在 tools/dl/歌词未抓到.txt。
"""
import argparse
import glob
import json
import os
import random
import re
import subprocess
import sys
import time
import unicodedata
import urllib.error
import urllib.parse
import urllib.request

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")
except Exception:
    pass

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
MUSIC_DIR = os.environ.get("LYRICS_MUSIC_DIR") or os.path.join(BASE_DIR, "music")
LOG_DIR = os.path.join(BASE_DIR, "tools", "dl")
LOG_FILE = os.path.join(LOG_DIR, "歌词抓取日志.txt")
FAILED_FILE = os.path.join(LOG_DIR, "歌词未抓到.txt")

AUDIO_EXTENSIONS = {".mp3", ".wav", ".m4a", ".ogg"}
SEPARATOR = " - "
UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/120.0 Safari/537.36")
HEADERS = {
    "User-Agent": UA,
    "Referer": "https://music.163.com/",
    "Accept": "*/*",
}
# 注意：旧的 /api/search/get/web 很快会被网易云限流（code 405 操作频繁），
# cloudsearch/pc 字段是 ar（歌手数组）/ dt（毫秒），这里两种字段都兼容。
SEARCH_URL = "https://music.163.com/api/cloudsearch/pc?s={query}&type=1&limit={limit}&offset=0"
LYRIC_URL = "https://music.163.com/api/song/lyric?id={song_id}&lv=1&kv=1&tv=-1"
TIME_LINE = re.compile(r"^\s*\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?\]\s*\S")
BRACKETS = re.compile(r"[\(（\[【].*?[\)）\]】]")
YEAR_TAIL = re.compile(r"[\s\-–—]*(?:19|20)\d{2}\s*$")


def log(msg):
    line = time.strftime("%H:%M:%S ") + msg
    try:
        print(line, flush=True)
    except UnicodeEncodeError:
        pass
    try:
        os.makedirs(LOG_DIR, exist_ok=True)
        with open(LOG_FILE, "a", encoding="utf-8") as fh:
            fh.write(line + "\n")
    except OSError:
        pass


def norm(text):
    """归一化：NFKC、去标点空白、小写（只用于比对，不改动画词）。"""
    text = unicodedata.normalize("NFKC", text or "")
    return re.sub(r"[\W_]+", "", text, flags=re.UNICODE).lower()


def parse_name(base):
    """从「歌名 - 歌手 - 年代」里拆出歌名与歌手。"""
    parts = [p.strip() for p in base.split(SEPARATOR) if p.strip()]
    if not parts:
        return "", ""
    title = parts[0]
    if len(parts) >= 3:
        artist = " - ".join(parts[1:-1])
    elif len(parts) == 2:
        artist = parts[1]
    else:
        artist = ""
    return title.strip(), artist.strip()


def split_artists(artist):
    artist = YEAR_TAIL.sub("", artist or "").strip()
    pieces = re.split(r"\s*(?:/|、|,|，|;|；|&|＆|×|\+|\s+[xX]\s+|feat\.?|ft\.?)\s*", artist)
    return [norm(p) for p in pieces if norm(p)]


_last_request_at = 0.0
MIN_REQUEST_INTERVAL = 0.8  # 秒；请求太快会被网易云限流（搜索接口返回 code=406）


def pace():
    """两次请求之间至少间隔 MIN_REQUEST_INTERVAL 秒。"""
    global _last_request_at
    wait = MIN_REQUEST_INTERVAL - (time.time() - _last_request_at)
    if wait > 0:
        time.sleep(wait)
    _last_request_at = time.time()


def http_json(url, tries=3):
    """请求 JSON；失败返回 {"__error__": "..."}。"""
    last = "unknown"
    for attempt in range(tries):
        try:
            pace()
            req = urllib.request.Request(url, headers=HEADERS)
            with urllib.request.urlopen(req, timeout=20) as resp:
                raw = resp.read().decode("utf-8", errors="replace")
            data = json.loads(raw)
            if isinstance(data, dict):
                return data
            last = "非 JSON 对象"
        except urllib.error.HTTPError as exc:
            last = "HTTP %d" % exc.code
            if exc.code in (403, 429, 503):
                time.sleep(5 + 5 * attempt)
                continue
            time.sleep(2 * (attempt + 1))
        except Exception as exc:  # noqa: BLE001 - 网络异常都重试
            last = str(exc)
            time.sleep(2 * (attempt + 1))
    return {"__error__": last}


def search_songs(keyword, limit=10):
    url = SEARCH_URL.format(query=urllib.parse.quote(keyword), limit=limit)
    for attempt in range(4):
        data = http_json(url)
        if "__error__" in data:
            return None, data["__error__"]
        code = data.get("code")
        if code in (200, 0, None):
            songs = (data.get("result") or {}).get("songs") or []
            return songs, None
        if code in (406, 405, 429, -460, 403):
            # 限流：冷却后重试，逐次加长等待
            time.sleep(6 + 6 * attempt)
            continue
        return None, "搜索接口返回 code=%s" % code
    return None, "搜索接口持续限流 code=%s" % code


def find_ffprobe():
    """在项目 tools/dl/ffmpeg 下找自带的 ffprobe；找不到返回 None。"""
    pattern = os.path.join(BASE_DIR, "tools", "dl", "ffmpeg", "**", "ffprobe.exe")
    found = glob.glob(pattern, recursive=True)
    return found[0] if found else None


def local_duration(path, ffprobe):
    """用 ffprobe 读本地音频时长（秒）；失败返回 None。"""
    if not ffprobe or not os.path.exists(path):
        return None
    try:
        result = subprocess.run(
            [ffprobe, "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path],
            capture_output=True, text=True, timeout=30)
        return float(result.stdout.strip())
    except Exception:
        return None


# 候选配音时长与本地文件允许的最大差距（秒）：超过认为不是同一录音，歌词时间轴对不上
MAX_DURATION_DELTA = 12.0


def artists_of(song):
    """云搜索用 ar，普通搜索用 artists。"""
    return song.get("artists") or song.get("ar") or []


def duration_of(song):
    """云搜索用 dt，普通搜索用 duration（均为毫秒）。"""
    value = song.get("duration") or song.get("dt")
    try:
        return float(value) if value else None
    except (TypeError, ValueError):
        return None


def pick_candidate(songs, title, artist, duration=None):
    """在搜索结果中挑出歌名、歌手对得上且时长接近的一首，对不上返回 None。

    返回值是带 `_match` 说明的候选 dict；找不到返回 None。
    """
    want_title = norm(title)
    want_stripped = norm(BRACKETS.sub("", title))
    want_artists = split_artists(artist)
    best, best_score = None, -1
    for song in songs or []:
        name = song.get("name") or ""
        cand_key = norm(name)
        cand_stripped = norm(BRACKETS.sub("", name))
        if want_title and cand_key == want_title:
            title_score = 100
            match_kind = "同名"
        elif want_stripped and cand_stripped == want_stripped:
            # 搜索结果名带 (Live)/(伴奏) 等括号后缀，降低优先级
            title_score = 60
            match_kind = "同名异版：" + name
        else:
            continue
        cand_artists = [norm(a.get("name") or "") for a in artists_of(song)]
        artist_score = 0
        for cand in cand_artists:
            for want in want_artists:
                if not cand or not want:
                    continue
                if cand == want:
                    artist_score = max(artist_score, 50)
                elif want in cand or cand in want:
                    artist_score = max(artist_score, 25)
        if want_artists and artist_score == 0:
            continue
        score = title_score + artist_score
        delta = None
        cand_dur = duration_of(song)
        if duration and cand_dur:
            delta = abs(float(cand_dur) / 1000.0 - duration)
            if delta > MAX_DURATION_DELTA:
                continue  # 不是同一个录音
            if delta <= 3:
                score += 30
            elif delta <= 8:
                score += 10
            else:
                score += 0
        if score > best_score:
            best = dict(song)
            best["_match"] = match_kind
            best["_delta"] = None if delta is None else round(delta, 1)
            best_score = score
    return best


def lyric_ok(text):
    """判断是否是一份能用的歌词（至少 3 行有时间的非空行）。"""
    if not text:
        return False
    timed = [ln for ln in text.splitlines() if TIME_LINE.match(ln)]
    if len(timed) < 3:
        return False
    joined = "\n".join(timed)
    if "此歌曲为没有填词的纯音乐" in joined or "纯音乐，请欣赏" in joined:
        return False
    return True


def fetch_lyric(song_id):
    url = LYRIC_URL.format(song_id=song_id)
    data = http_json(url)
    if "__error__" in data:
        return None, data["__error__"]
    if data.get("nolyric") or data.get("uncollected"):
        return None, "该歌曲没有歌词"
    text = ((data.get("lrc") or {}).get("lyric") or "").strip()
    if not lyric_ok(text):
        return None, "歌词为空或时间轴不完整"
    return text, None


def write_lrc(path, text):
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(text.strip() + "\n")
    os.replace(tmp, path)


def collect_tracks(boards):
    tracks = []
    for board in boards:
        folder = os.path.join(MUSIC_DIR, board)
        if not os.path.isdir(folder):
            continue
        for name in sorted(os.listdir(folder), key=lambda s: s.lower()):
            if name.startswith(".") or name.startswith("~$"):
                continue
            base, ext = os.path.splitext(name)
            if ext.lower() in AUDIO_EXTENSIONS:
                tracks.append((board, folder, name, base))
    return tracks


def main():
    parser = argparse.ArgumentParser(description="拾音 · 歌词批量抓取器")
    parser.add_argument("--board", action="append", help="只处理指定板块，可重复指定")
    parser.add_argument("--force", action="store_true", help="覆盖已有的 .lrc")
    parser.add_argument("--limit", type=int, default=0, help="只处理前 N 首（调试用）")
    parser.add_argument("--delay", type=float, default=0.35, help="每首歌之后的间隔秒数（默认 0.35）")
    args = parser.parse_args()

    if not os.path.isdir(MUSIC_DIR):
        print("找不到音乐目录：%s" % MUSIC_DIR)
        return 1
    if args.board:
        boards = args.board
    else:
        boards = sorted(
            d for d in os.listdir(MUSIC_DIR)
            if not d.startswith(".") and os.path.isdir(os.path.join(MUSIC_DIR, d))
        )
    tracks = collect_tracks(boards)
    if args.limit and args.limit > 0:
        tracks = tracks[:args.limit]
    log("===== 开始抓取歌词：%d 个板块，%d 个音频 =====" % (len(boards), len(tracks)))

    stats = {"ok": 0, "exists": 0, "no_match": 0, "no_lyric": 0, "error": 0}
    failed = []
    ffprobe = find_ffprobe()
    started = time.time()
    try:
        for idx, (board, folder, name, base) in enumerate(tracks, 1):
            target = os.path.join(folder, base + ".lrc")
            if os.path.exists(target) and not args.force:
                stats["exists"] += 1
                continue
            title, artist = parse_name(base)
            tag = "[%d/%d] %s/%s" % (idx, len(tracks), board, name)
            if not title:
                stats["no_match"] += 1
                failed.append((board, name, "文件名无法解析歌名"))
                log("%s -> 跳过（文件名无法解析）" % tag)
                continue
            songs, err = search_songs("%s %s" % (title, artist) if artist else title)
            if err is None and not songs and artist:
                # 歌名+歌手没搜到，退而只用歌名搜（仍要求歌手对得上）
                songs, err = search_songs(title, limit=20)
            if err is not None:
                stats["error"] += 1
                failed.append((board, name, "搜索失败：" + err))
                log("%s -> 搜索失败：%s" % (tag, err))
                time.sleep(1.5)
                continue
            duration = local_duration(os.path.join(folder, name), ffprobe)
            candidate = pick_candidate(songs, title, artist, duration)
            if candidate is None:
                stats["no_match"] += 1
                failed.append((board, name, "没有歌名+歌手+时长都匹配的结果"))
                log("%s -> 未匹配（%s / %s）" % (tag, title, artist))
                time.sleep(args.delay)
                continue
            lyric, err = fetch_lyric(candidate.get("id"))
            if lyric is None:
                if err and err.startswith("该歌曲没有歌词") or (err and "时间轴" in err):
                    stats["no_lyric"] += 1
                    failed.append((board, name, err))
                    log("%s -> 无可用歌词（%s）" % (tag, candidate.get("name")))
                else:
                    stats["error"] += 1
                    failed.append((board, name, "歌词接口失败：" + str(err)))
                    log("%s -> 歌词接口失败：%s" % (tag, err))
                    time.sleep(1.5)
                continue
            try:
                write_lrc(target, lyric)
            except OSError as exc:
                stats["error"] += 1
                failed.append((board, name, "写入失败：" + str(exc)))
                log("%s -> 写入失败：%s" % (tag, exc))
                continue
            stats["ok"] += 1
            artists = "/".join(a.get("name") or "" for a in artists_of(candidate))
            note = ""
            if candidate.get("_match") != "同名":
                note = "，%s，时长差 %s 秒" % (candidate.get("_match"), candidate.get("_delta"))
            log("%s -> 已保存（%s - %s，%d 行%s）" % (tag, candidate.get("name"), artists, len(lyric.splitlines()), note))
            time.sleep(args.delay + random.random() * 0.2)
    except KeyboardInterrupt:
        log("收到中断，已保存的歌词不受影响，重新运行即可继续。")

    elapsed = time.time() - started
    summary = ("===== 完成：新抓 %d，已有跳过 %d，未匹配 %d，无歌词 %d，失败 %d，用时 %.0f 秒 ====="
               % (stats["ok"], stats["exists"], stats["no_match"], stats["no_lyric"], stats["error"], elapsed))
    log(summary)
    try:
        os.makedirs(LOG_DIR, exist_ok=True)
        with open(FAILED_FILE, "w", encoding="utf-8") as fh:
            if failed:
                for board, name, reason in failed:
                    fh.write("%s\t%s\t%s\n" % (board, name, reason))
            else:
                fh.write("（本次没有未抓到的歌曲）\n")
    except OSError:
        pass
    print(json.dumps(stats, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
