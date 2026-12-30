/**
 * 计时器：从第一次播放开始累计；暂停时冻结，普通难度继续播放时接着累计。
 */
export class Timer {
    constructor({ onTick } = {}) {
        this.onTick = onTick;
        this.base = 0;
        this.startedAt = 0;
        this.running = false;
        this.intervalId = null;
    }

    get elapsed() {
        return this.base + (this.running ? performance.now() - this.startedAt : 0);
    }

    start() {
        if (this.running) {
            return;
        }
        this.startedAt = performance.now();
        this.running = true;
        this.emit();
        this.intervalId = setInterval(() => this.emit(), 100);
    }

    stop() {
        if (!this.running) {
            return;
        }
        this.base += performance.now() - this.startedAt;
        this.running = false;
        this.clearInterval();
        // 停止时补一次渲染，避免最后一次 tick 与暂停之间的显示落后
        this.emit();
    }

    reset() {
        this.stop();
        this.base = 0;
        this.emit();
    }

    emit() {
        if (typeof this.onTick === 'function') {
            this.onTick(this.elapsed);
        }
    }

    clearInterval() {
        if (this.intervalId != null) {
            clearInterval(this.intervalId);
            this.intervalId = null;
        }
    }
}

/**
 * 包一层 <audio>：负责换题、播放、困难难度 10 秒上限和异常兜底。
 */
export class GameAudio {
    constructor(audio, handlers = {}) {
        this.audio = audio;
        this.handlers = handlers;
        this.limit = 0;
        this.limitReached = false;

        audio.addEventListener('timeupdate', () => {
            const current = audio.currentTime || 0;
            if (typeof this.handlers.onTime === 'function') {
                this.handlers.onTime(current, audio.duration || 0);
            }
            if (this.limit > 0 && !this.limitReached && current >= this.limit) {
                const limit = this.limit;
                // 保留 limit，让锁定后回显的进度仍以 10 秒为分母。
                this.limitReached = true;
                audio.pause();
                try {
                    audio.currentTime = limit;
                } catch (e) {
                    /* 某些浏览器在未加载完成时不允许 seek，忽略即可 */
                }
                if (typeof this.handlers.onLimit === 'function') {
                    this.handlers.onLimit();
                }
            }
        });

        // 音频元数据就绪时也回显一次时间，这样未播放时也能看到歌曲总时长。
        const emitTime = () => {
            if (typeof this.handlers.onTime === 'function') {
                this.handlers.onTime(audio.currentTime || 0, audio.duration || 0);
            }
            if (this.startAt > 0 && !this.seekStarted) {
                this.seekStarted = true;
                this.trySeekToStart();
            }
        };
        audio.addEventListener('loadedmetadata', emitTime);
        audio.addEventListener('durationchange', emitTime);

        audio.addEventListener('ended', () => {
            if (typeof this.handlers.onEnded === 'function') {
                this.handlers.onEnded();
            }
        });

        audio.addEventListener('error', () => {
            if (typeof this.handlers.onError === 'function') {
                this.handlers.onError(audio.error);
            }
        });
    }

    load(url, startAt = 0) {
        this.limit = 0;
        this.limitReached = false;
        this.startAt = Number(startAt) > 0 ? Number(startAt) : 0;
        this.seekStarted = false;
        this.audio.src = url;
        this.audio.load();
        this.trySeekToStart();
    }

    /** 加载后尽早 seek 到唱段起点；元数据就绪时再试一次 */
    trySeekToStart() {
        if (this.startAt <= 0) {
            return;
        }
        try {
            this.audio.currentTime = this.startAt;
        } catch (e) {
            /* 未加载完成时不允许 seek，等后续事件再试 */
        }
    }

    setLimit(seconds) {
        this.limit = Number(seconds) > 0 ? Number(seconds) : 0;
        this.limitReached = false;
    }

    play() {
        if (this.startAt > 0 && !this.seekStarted) {
            this.seekStarted = true;
            this.trySeekToStart();
        }
        return this.audio.play();
    }

    pause() {
        try {
            this.audio.pause();
        } catch (e) {
            /* 忽略：还没开始播放时 pause 可能抛错 */
        }
    }

    reset() {
        this.limit = 0;
        this.limitReached = false;
        this.startAt = 0;
        this.seekStarted = false;
        this.pause();
        this.audio.removeAttribute('src');
        try {
            this.audio.load();
        } catch (e) {
            /* 忽略 */
        }
    }
}
