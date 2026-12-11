import { api } from './api.js';
import { Timer, GameAudio } from './player.js';
import { playSfx } from './sfx.js';
import { $, showScreen, formatSeconds, toast } from './ui.js';

const AUTO_NEXT_MS = 2200;
const LAST_QUESTION_REVEAL_MS = 1600;

/**
 * 游戏屏：播放/暂停、计时、提交、跳过、展示答案、结算。
 */
export class GameScreen {

    constructor({ onFinished, onExit }) {
        this.onFinished = onFinished;
        this.onExit = onExit;
        this.state = null;
        this.config = null;
        this.autoTimer = null;

        this.els = {
            playBtn: $('#playBtn'),
            playIcon: $('#playIcon'),
            playHint: $('#playHint'),
            timerText: $('#timerText'),
            questionIndex: $('#questionIndex'),
            audioTime: $('#audioTime'),
            audioLimit: $('#audioLimit'),
            progressFill: $('#progressFill'),
            answerForm: $('#answerForm'),
            answerInput: $('#answerInput'),
            submitBtn: $('#submitBtn'),
            skipBtn: $('#skipBtn'),
            answerHint: $('#answerHint'),
            revealPanel: $('#revealPanel'),
            revealVerdict: $('#revealVerdict'),
            revealTitle: $('#revealTitle'),
            revealArtist: $('#revealArtist'),
            revealScore: $('#revealScore'),
            nextBtn: $('#nextBtn'),
            gameBoardName: $('#gameBoardName'),
            gameModeBadge: $('#gameModeBadge')
        };

        this.timer = new Timer({ onTick: ms => this.renderTimer(ms) });
        this.audio = new GameAudio($('#audio'), {
            onTime: (current, duration) => this.renderAudioTime(current, duration),
            onLimit: () => this.handleLimit(),
            onEnded: () => this.handleEnded(),
            onError: () => this.handleAudioError()
        });

        this.bindEvents();
    }

    bindEvents() {
        this.els.playBtn.addEventListener('click', () => this.togglePlay());
        this.els.answerForm.addEventListener('submit', event => {
            event.preventDefault();
            this.submitAnswer();
        });
        this.els.skipBtn.addEventListener('click', () => this.skipQuestion());
        this.els.nextBtn.addEventListener('click', () => this.nextQuestion());
        $('#quitBtn').addEventListener('click', () => this.exit());

        document.addEventListener('visibilitychange', () => {
            if (document.hidden && this.state && this.state.phase === 'playing') {
                this.pauseByUser();
            }
        });
    }

    async start(config) {
        this.abort();
        this.config = config;
        try {
            const game = await api.startGame(config);
            this.state = {
                game,
                index: 0,
                phase: 'idle',
                locked: false,
                finishing: false,
                results: []
            };
            this.els.gameBoardName.textContent = game.boardName;
            this.els.gameModeBadge.hidden = !(game.limitSeconds > 0);
            this.els.gameModeBadge.textContent = `只播前 ${game.limitSeconds} 秒`;
            showScreen('game');
            this.loadQuestion(0);
            return true;
        } catch (error) {
            toast(error.message);
            return false;
        }
    }

    loadQuestion(index) {
        const state = this.state;
        if (!state) {
            return;
        }
        clearTimeout(this.autoTimer);
        state.index = index;
        state.phase = 'idle';
        state.locked = false;

        this.timer.reset();
        this.audio.reset();
        const question = state.game.questions[index];
        this.audio.load(question.audioUrl);
        this.audio.setLimit(state.game.limitSeconds);

        this.els.questionIndex.textContent = `第 ${index + 1} / ${state.game.questionCount} 题`;
        this.els.playBtn.disabled = false;
        this.els.playBtn.classList.remove('is-playing');
        this.els.playBtn.setAttribute('aria-label', '播放');
        this.els.playIcon.textContent = '▶';
        this.els.playHint.textContent = '点播放开始计时';
        this.els.timerText.textContent = '0.0s';
        this.els.audioTime.textContent = '0.0s';
        this.els.audioLimit.textContent = state.game.limitSeconds > 0 ? `/ ${state.game.limitSeconds}s` : '';
        this.els.progressFill.style.width = '0%';

        this.els.answerForm.hidden = false;
        this.els.revealPanel.hidden = true;
        this.els.answerInput.value = '';
        this.els.answerInput.disabled = false;
        this.els.submitBtn.disabled = true;
        this.els.skipBtn.disabled = false;
        this.els.nextBtn.hidden = true;
        this.els.answerHint.textContent = state.game.limitSeconds > 0
            ? `到 ${state.game.limitSeconds} 秒会自动暂停；暂停后可提交，也可以直接跳过。`
            : '先点播放，暂停后才能提交；也可以直接跳过。';
    }

    renderTimer(ms) {
        if (this.els.timerText) {
            this.els.timerText.textContent = formatSeconds(ms);
        }
    }

    renderAudioTime(current, duration) {
        const position = Number.isFinite(current) ? Math.max(0, current) : 0;
        const span = this.audio.limit > 0 ? this.audio.limit : (duration > 0 ? duration : 0);
        this.els.audioTime.textContent = `${position.toFixed(1)}s`;
        this.els.progressFill.style.width = span > 0
            ? `${Math.min(100, (position / span) * 100)}%`
            : '0%';
    }

    async togglePlay() {
        const state = this.state;
        if (!state || state.phase === 'paused' || state.phase === 'revealed') {
            return;
        }
        if (state.phase === 'playing') {
            this.pauseByUser();
            return;
        }

        state.phase = 'playing';
        this.els.playBtn.classList.add('is-playing');
        this.els.playBtn.setAttribute('aria-label', '暂停');
        this.els.playIcon.textContent = '❚❚';
        this.els.playHint.textContent = '播放中，计时进行中……';
        this.timer.start();

        try {
            await this.audio.play();
        } catch (error) {
            this.timer.stop();
            state.phase = 'idle';
            this.els.playBtn.classList.remove('is-playing');
            this.els.playBtn.setAttribute('aria-label', '播放');
            this.els.playIcon.textContent = '▶';
            this.els.playHint.textContent = '点播放开始计时';
            toast('浏览器没能播放音频，请检查音量后再点一次播放');
        }
    }

    pauseByUser() {
        const state = this.state;
        if (!state || state.phase !== 'playing') {
            return;
        }
        this.audio.pause();
        this.timer.stop();
        state.phase = 'paused';
        state.locked = true;

        this.els.playBtn.disabled = true;
        this.els.playBtn.classList.remove('is-playing');
        this.els.playIcon.textContent = '▶';
        this.els.playHint.textContent = '已暂停，计时已锁定';
        this.els.submitBtn.disabled = false;
        this.els.answerHint.textContent = '输入歌名后提交；答错会显示正确答案。';
        this.els.answerInput.focus({ preventScroll: true });
    }

    handleLimit() {
        const state = this.state;
        if (!state || state.phase !== 'playing') {
            return;
        }
        this.timer.stop();
        state.phase = 'paused';
        state.locked = true;

        this.els.playBtn.disabled = true;
        this.els.playBtn.classList.remove('is-playing');
        this.els.playIcon.textContent = '▶';
        this.els.playHint.textContent = `已播满 ${state.game.limitSeconds} 秒，自动暂停并锁定`;
        this.els.submitBtn.disabled = false;
        this.els.answerHint.textContent = '前 15 秒已播完，凭记忆输入歌名吧。';
        this.els.answerInput.focus({ preventScroll: true });
    }

    handleEnded() {
        if (this.state && this.state.phase === 'playing') {
            this.els.playHint.textContent = '播放结束，记得暂停后提交';
        }
    }

    handleAudioError() {
        toast('这首歌的音频无法播放，可能是格式或文件问题，可以先跳过');
    }

    async submitAnswer() {
        const state = this.state;
        if (!state || !state.locked || state.phase !== 'paused') {
            toast('请先暂停，再提交答案');
            return;
        }
        const answer = this.els.answerInput.value.trim();
        if (!answer) {
            toast('先输入歌名再提交');
            this.els.answerInput.focus({ preventScroll: true });
            return;
        }

        this.els.submitBtn.disabled = true;
        this.els.skipBtn.disabled = true;
        this.els.answerInput.disabled = true;

        try {
            const result = await api.answer(state.game.gameId, {
                index: state.index,
                answer,
                elapsedMs: Math.round(this.timer.elapsed)
            });
            state.results.push(result);
            this.showReveal(result, false);
        } catch (error) {
            toast(error.message);
            this.els.submitBtn.disabled = false;
            this.els.skipBtn.disabled = false;
            this.els.answerInput.disabled = false;
        }
    }

    async skipQuestion() {
        const state = this.state;
        if (!state || state.phase === 'revealed') {
            return;
        }

        const isLast = state.index === state.game.questionCount - 1;
        this.timer.stop();
        this.audio.pause();
        this.els.playBtn.disabled = true;
        this.els.submitBtn.disabled = true;
        this.els.skipBtn.disabled = true;
        this.els.answerInput.disabled = true;

        try {
            const result = await api.skip(state.game.gameId, state.index);
            state.results.push(result);
            if (isLast) {
                // 最后一题跳过：直接进结果页
                await this.finish();
            } else {
                this.showReveal(result, true);
            }
        } catch (error) {
            toast(error.message);
            this.els.skipBtn.disabled = false;
        }
    }

    showReveal(result, skipped) {
        const state = this.state;
        if (!state) {
            return;
        }
        state.phase = 'revealed';
        const isLast = state.index === state.game.questionCount - 1;

        this.els.answerForm.hidden = true;
        this.els.revealPanel.hidden = false;
        this.els.revealVerdict.textContent = skipped ? '已跳过' : (result.correct ? '答对了' : '答错了');
        this.els.revealVerdict.className = `reveal-verdict ${result.correct ? 'ok' : 'bad'}`;
        this.els.revealTitle.textContent = result.title || '（未知歌名）';
        this.els.revealArtist.textContent = result.artist ? `— ${result.artist}` : '';
        this.els.revealScore.textContent = skipped
            ? '本题 0 分'
            : `本题 ${result.score} 分 · 用时 ${formatSeconds(result.elapsedMs)}`;
        this.els.nextBtn.hidden = false;
        this.els.nextBtn.textContent = isLast ? '查看结果' : '下一题';

        playSfx(skipped ? 'skip' : (result.correct ? 'correct' : 'wrong'));

        clearTimeout(this.autoTimer);
        this.autoTimer = setTimeout(() => {
            if (isLast) {
                this.finish();
            } else {
                this.nextQuestion();
            }
        }, isLast ? LAST_QUESTION_REVEAL_MS : AUTO_NEXT_MS);
    }

    nextQuestion() {
        const state = this.state;
        if (!state) {
            return;
        }
        clearTimeout(this.autoTimer);
        if (state.index + 1 >= state.game.questionCount) {
            this.finish();
            return;
        }
        this.loadQuestion(state.index + 1);
    }

    async finish() {
        const state = this.state;
        if (!state || state.finishing) {
            return;
        }
        state.finishing = true;
        clearTimeout(this.autoTimer);
        try {
            const result = await api.finish(state.game.gameId);
            this.onFinished(result);
            this.abort();
        } catch (error) {
            state.finishing = false;
            toast(error.message);
        }
    }

    abort() {
        clearTimeout(this.autoTimer);
        this.timer.stop();
        this.audio.reset();
        this.state = null;
    }

    exit() {
        if (!this.state) {
            return;
        }
        if (!window.confirm('退出后本局成绩不会保存，确定退出吗？')) {
            return;
        }
        this.abort();
        this.onExit();
    }
}
