/**
 * 音效：用 Web Audio 现场合成，不依赖任何音频文件；开关状态记在 localStorage。
 */
const STORAGE_KEY = 'music-guess.sound';
let audioContext = null;

export function isSoundEnabled() {
    try {
        return localStorage.getItem(STORAGE_KEY) !== 'off';
    } catch (e) {
        return true;
    }
}

export function toggleSound() {
    const next = !isSoundEnabled();
    try {
        localStorage.setItem(STORAGE_KEY, next ? 'on' : 'off');
    } catch (e) {
        /* 隐私模式下写不了 localStorage，忽略 */
    }
    return next;
}

export function playSfx(kind) {
    if (!isSoundEnabled()) {
        return;
    }
    try {
        const Ctx = window.AudioContext || window.webkitAudioContext;
        if (!Ctx) {
            return;
        }
        audioContext = audioContext || new Ctx();
        if (audioContext.state === 'suspended') {
            audioContext.resume();
        }
        const now = audioContext.currentTime;

        const beep = (frequency, startAt, duration, type = 'sine', volume = 0.06) => {
            const oscillator = audioContext.createOscillator();
            const gain = audioContext.createGain();
            oscillator.type = type;
            oscillator.frequency.setValueAtTime(frequency, startAt);
            gain.gain.setValueAtTime(0.0001, startAt);
            gain.gain.exponentialRampToValueAtTime(volume, startAt + 0.015);
            gain.gain.exponentialRampToValueAtTime(0.0001, startAt + duration);
            oscillator.connect(gain);
            gain.connect(audioContext.destination);
            oscillator.start(startAt);
            oscillator.stop(startAt + duration + 0.02);
        };

        if (kind === 'correct') {
            beep(660, now, 0.12);
            beep(990, now + 0.12, 0.18);
        } else if (kind === 'wrong') {
            beep(220, now, 0.16, 'sawtooth', 0.05);
            beep(160, now + 0.14, 0.24, 'sawtooth', 0.05);
        } else if (kind === 'skip') {
            beep(320, now, 0.1, 'triangle', 0.04);
        } else {
            beep(520, now, 0.05, 'sine', 0.03);
        }
    } catch (e) {
        /* 音效失败不影响游戏 */
    }
}
