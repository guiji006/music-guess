# -*- coding: utf-8 -*-
"""
拾音 · 歌曲批量下载器
====================
读取同目录下的「歌单.txt」，逐行把歌下载到 music/华语经典/（可改 TARGET_DIR）。

歌单格式（每行一首，支持三种写法）：
    歌手 - 歌名 - 年份       # 自动按「歌名 - 歌手 - 年份.mp3」命名，跳过已存在文件
    歌手 - 歌名              # 同上，不写年份
    https://...              # 直接给链接（YouTube / Bilibili 等 yt-dlp 支持的站）

以 # 开头的行是注释，会被忽略。空行忽略。

默认在 Bilibili 搜索（YouTube 国内直连不通时也能用）。
搜索结果会按「标题匹配度 + 时长 + 播放量」自动挑最合适的一条，
下载后转成 192kbps mp3，重命名为 歌名 - 歌手 - 年份.mp3。

用法：
    双击 download.bat          # 推荐
    或  python download_songs.py [歌单.txt路径]
        python download_songs.py --out 其它目录/   # 输出到其它目录
"""
import json
import os
import re
import subprocess
import sys
import time
import urllib.parse
import urllib.request

# ---------------- 路径配置（一般不用改） ----------------
BASE_DIR = os.path.dirname(os.path.abspath(__file__))
DL_DIR = os.path.join(BASE_DIR, "tools", "dl")
PYLIBS = os.path.join(DL_DIR, "pylibs")
FFMPEG = os.path.join(DL_DIR, "ffmpeg", "ffmpeg-master-latest-win64-gpl", "bin", "ffmpeg.exe")
TMP_DIR = os.environ.get("DL_TMP") or os.path.join(BASE_DIR, "tools", "dl", "_tmp")
TARGET_DIR = os.environ.get("DL_TARGET") or os.path.join(BASE_DIR, "music", "华语经典")
PLAYLIST = os.path.join(BASE_DIR, "歌单.txt")
LOG_FILE = os.path.join(BASE_DIR, "tools", "dl", "下载日志.txt")

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/120.0 Safari/537.36")

# 搜索源优先级：bilibili 为主；每轮失败后试 YouTube（直连不通会自动跳过）
SEARCH_ENGINES = ["bilibili", "youtube"]

# ---------------- 小工具 ----------------
def log(msg):
    line = time.strftime("%H:%M:%S ") + msg
    try:
        print(line, flush=True)
    except UnicodeEncodeError:
        pass  # 个别 emoji 标题在 GBK 控制台打不出，跳过显示但不中断
    try:
        with open(LOG_FILE, "a", encoding="utf-8") as f:
            f.write(line + "\n")
    except OSError:
        pass


def sanitize(name):
    """去掉 Windows 文件名非法字符"""
    name = re.sub(r'[\\/:*?"<>|\r\n]', "", name).strip().rstrip(" .")
    return name[:80] or "未命名"


def run_ytdlp(args, **kw):
    env = dict(os.environ)
    env["PYTHONPATH"] = PYLIBS + (os.pathsep + env["PYTHONPATH"] if env.get("PYTHONPATH") else "")
    env.pop("YTDLP_NO_LAZY_EXTRACTORS", None)
    return subprocess.run(
        [sys.executable, "-m", "yt_dlp", *args],
        env=env, capture_output=True, text=True, encoding="utf-8", errors="replace", **kw
    )


# ---------------- Bilibili 搜索 ----------------
def bili_search(keyword, limit=10, tries=3):
    url = ("https://api.bilibili.com/x/web-interface/search/type?search_type=video&keyword="
           + urllib.parse.quote(keyword))
    last_err = None
    for attempt in range(tries):
        req = urllib.request.Request(url, headers={
            "User-Agent": UA,
            "Referer": "https://www.bilibili.com/",
        })
        try:
            with urllib.request.urlopen(req, timeout=20) as r:
                data = json.load(r)
            if data.get("code") != 0:
                return []
            out = []
            for it in (data.get("data") or {}).get("result") or []:
                bvid = it.get("bvid")
                if not bvid:
                    continue
                title = re.sub(r"<[^>]+>", "", it.get("title") or "")
                dur = it.get("duration") or ""
                secs = 0
                m = re.match(r"(\d+):(\d+)", dur)
                if m:
                    secs = int(m.group(1)) * 60 + int(m.group(2))
                out.append({
                    "bvid": bvid,
                    "title": title,
                    "author": it.get("author") or "",
                    "seconds": secs,
                    "play": it.get("play") or 0,
                })
            return out
        except urllib.error.HTTPError as e:
            last_err = "HTTP %d" % e.code
            # 412 限流：退避更久再试
            time.sleep((5 + 5 * attempt) if e.code == 412 else 2 * (attempt + 1))
        except Exception as e:
            last_err = str(e)
            time.sleep(2)
    log("  B站搜索被限流(%s)，等待后仍失败" % last_err)
    return []


def score_video(v, singer, song):
    """挑「标题最像目标歌」的结果：含歌手+歌名 -> 只含歌名 -> 含歌手；时长 150~480s 加分"""
    t = (v["title"] or "").lower()
    singer_l = (singer or "").lower().strip()
    song_l = (song or "").lower().strip()
    s = 0.0
    if singer_l and song_l and singer_l in t and song_l in t:
        s += 100
    elif song_l and song_l in t:
        s += 60
    elif singer_l and singer_l in t:
        s += 30
    # 时长越接近 3-5 分钟越好
    d = v["seconds"]
    if 150 <= d <= 480:
        s += 15
    elif 60 <= d < 150 or 480 < d <= 600:
        s += 5
    # 播放量加成（对数）
    if v["play"] > 0:
        s += min(10, 0.8 * (v["play"] ** 0.12) - 5)
    return s


def pick_best(results, singer, song):
    if not results:
        return None
    return max(results, key=lambda v: score_video(v, singer, song))


# ---------------- 下载 ----------------
def download_bvid(bvid, out_path):
    """下载某个 b 站视频，转 mp3，存到 out_path（.mp3）。返回 True/False"""
    os.makedirs(TMP_DIR, exist_ok=True)
    tmp_mp3 = os.path.join(TMP_DIR, bvid + ".mp3")
    if not os.path.exists(tmp_mp3):
        args = [
            "--ffmpeg-location", FFMPEG,
            "--add-header", "User-Agent:" + UA,
            "--add-header", "Referer:https://www.bilibili.com/",
            "-x", "--audio-format", "mp3", "--audio-quality", "192K",
            "--no-playlist", "--no-warnings", "--no-progress",
            "--paths", TMP_DIR, "--output", "%(id)s.%(ext)s",
            "--retries", "3", "--fragment-retries", "3",
            "https://www.bilibili.com/video/" + bvid,
        ]
        r = run_ytdlp(args, timeout=600)
        if r.returncode != 0 or not os.path.exists(tmp_mp3):
            log("    下载失败：" + (r.stderr.strip().splitlines()[-1] if r.stderr.strip() else "未知错误"))
            return False
    try:
        os.replace(tmp_mp3, out_path)
        return True
    except OSError as e:
        log("    改名失败: %s" % e)
        return False


def download_one(singer, song, year, url=None):
    target = os.path.join(TARGET_DIR, "%s - %s - %s.mp3" % (sanitize(song), sanitize(singer), year))
    if os.path.exists(target):
        log("  已存在，跳过：" + os.path.basename(target))
        return "skip"
    if url:
        log("  下载链接：%s" % url)
        r = run_ytdlp([
            "--ffmpeg-location", FFMPEG,
            "-x", "--audio-format", "mp3", "--audio-quality", "192K",
            "--no-playlist", "--no-warnings", "--no-progress",
            "--paths", TMP_DIR, "--output", "%(id)s.%(ext)s",
            "--retries", "3",
            url,
        ], timeout=600)
        if r.returncode == 0:
            mp3s = [f for f in os.listdir(TMP_DIR) if f.endswith(".mp3")]
            for f in mp3s:
                src = os.path.join(TMP_DIR, f)
                if os.path.exists(src):
                    try:
                        os.replace(src, target)
                        log("  完成：" + os.path.basename(target))
                        return "ok"
                    except OSError as e:
                        log("  改名失败: %s" % e)
            return "fail"
        log("  下载失败：" + (r.stderr.strip().splitlines()[-1] if r.stderr.strip() else "未知错误"))
        return "fail"

    for eng in SEARCH_ENGINES:
        kw = singer + " " + song
        if eng == "bilibili":
            results = bili_search(kw)
            if not results:
                time.sleep(1)
                results = bili_search(song + " 音频")
            if not results:
                time.sleep(1)
                results = bili_search(song + " 官方")
            best = pick_best(results, singer, song)
            if best:
                log("  找到（B站）：%s | %s" % (best["title"][:50], best["author"]))
                log("    → https://www.bilibili.com/video/%s" % best["bvid"])
                if download_bvid(best["bvid"], target):
                    log("  完成：" + os.path.basename(target))
                    return "ok"
            else:
                log("  B站搜索无结果")
        else:
            log("  尝试 YouTube 搜索…")
            r = run_ytdlp([
                "--ffmpeg-location", FFMPEG,
                "-x", "--audio-format", "mp3", "--audio-quality", "192K",
                "--no-playlist", "--no-warnings", "--no-progress",
                "--paths", TMP_DIR, "--output", "%(id)s.%(ext)s",
                "--retries", "2",
                "ytsearch1:" + kw,
            ], timeout=300)
            if r.returncode == 0:
                mp3s = [f for f in os.listdir(TMP_DIR) if f.endswith(".mp3")]
                for f in mp3s:
                    src = os.path.join(TMP_DIR, f)
                    if os.path.exists(src):
                        try:
                            os.replace(src, target)
                            log("  完成（YouTube）：" + os.path.basename(target))
                            return "ok"
                        except OSError as e:
                            log("  改名失败: %s" % e)
                return "fail"
            else:
                log("  YouTube 不可用：" + (r.stderr.strip().splitlines()[-1] if r.stderr.strip() else "未知错误"))
        time.sleep(1)
    return "fail"


# ---------------- 主流程 ----------------
def parse_line(line):
    line = line.strip()
    if not line or line.startswith("#") or line.startswith("//"):
        return None
    if line.lower().startswith("http://") or line.lower().startswith("https://"):
        return {"url": line}
    parts = [p.strip() for p in line.split("-")]
    if len(parts) >= 3:
        singer, song, year = parts[0], parts[1], parts[2]
    elif len(parts) == 2:
        singer, song, year = parts[0], parts[1], ""
    else:
        singer, song, year = "", line, ""
    return {"singer": singer, "song": song, "year": year}


def main():
    playlist = sys.argv[1] if len(sys.argv) > 1 else PLAYLIST
    for i, a in enumerate(sys.argv):
        if a == "--out" and i + 1 < len(sys.argv):
            global TARGET_DIR
            TARGET_DIR = os.path.abspath(sys.argv[i + 1])
    if not os.path.exists(playlist):
        log("找不到歌单：%s" % playlist)
        return 1
    os.makedirs(TARGET_DIR, exist_ok=True)
    os.makedirs(TMP_DIR, exist_ok=True)

    lines = []
    with open(playlist, encoding="utf-8-sig") as f:
        for raw in f:
            item = parse_line(raw)
            if item:
                lines.append((raw.strip(), item))

    if not lines:
        print("歌单为空（或全是注释）。请把歌曲按「歌手 - 歌名 - 年份」写入歌单.txt 后重试。")
        return 1

    print("")
    print("=" * 60)
    print("拾音 · 歌曲批量下载器")
    print("歌单：%s  （共 %d 首）" % (playlist, len(lines)))
    print("输出：%s" % TARGET_DIR)
    print("=" * 60)
    print("")

    stats = {"ok": 0, "skip": 0, "fail": 0}
    for i, (raw, item) in enumerate(lines, 1):
        try:
            if "url" in item:
                log("[%d/%d] %s" % (i, len(lines), raw))
                r = download_one("", "", "", url=item["url"])
            else:
                singer = item["singer"] or "未知歌手"
                song = item["song"] or raw
                year = item["year"] or ""
                log("[%d/%d] %s - %s %s" % (i, len(lines), singer, song, year))
                r = download_one(singer, song, year)
            stats[r] = stats.get(r, 0) + 1
        except Exception as e:
            log("  意外错误：%s" % e)
            stats["fail"] = stats.get("fail", 0) + 1
        print("")
        time.sleep(1)  # 控制节奏，避免触发 B 站风控

    print("=" * 60)
    print("完成：成功 %d 首，跳过 %d 首，失败 %d 首" % (stats["ok"], stats["skip"], stats["fail"]))
    print("输出目录：%s" % TARGET_DIR)
    print("日志：%s" % LOG_FILE)
    print("=" * 60)
    return 0


if __name__ == "__main__":
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
        sys.stderr.reconfigure(encoding="utf-8", errors="replace")
    except (AttributeError, ValueError):
        pass
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        print("\n已取消。")
        sys.exit(130)