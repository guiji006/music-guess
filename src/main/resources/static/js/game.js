import { api } from './api.js';
import { Timer, GameAudio } from './player.js';
import { playSfx } from './sfx.js';
import { $, showScreen, formatSeconds, toast } from './ui.js';

const AUTO_NEXT_MS = 2200;
const LAST_QUESTION_REVEAL_MS = 1600;

const MODE_LABELS = {
    normal: '猜歌名',
    preview10: '急速抢答',
    'guess-singer': '猜歌手',
    'guess-era': '猜年代'
};

const ERA_LABELS = {
    '80s': '80年代',
    '90s': '90年代',
    '00s': '00年代',
    '10s': '10年代',
    '20s': '20年代'
};

/**
 * 游戏屏：播放/暂停、继续听、计时、作答、跳过、展示答案、结算。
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
            answerLabel: $('#answerLabel'),
            answerInput: $('#answerInput'),
            eraChoices: $('#eraChoices'),
            submitBtn: $('#submitBtn'),
            continueBtn: $('#continueBtn'),
            skipBtn: $('#skipBtn'),
            answerHint: $('#answerHint'),
            revealPanel: $('#revealPanel'),
            revealVerdict: $('#revealVerdict'),
            revealLabel: $('#revealLabel'),
            revealTitle: $('#revealTitle'),
            revealArtist: $('#revealArtist'),
            revealScore: $('#revealScore'),
            nextBtn: $('#nextBtn'),
            quitBtn: $('#quitBtn'),
            gameBoardName: $('#gameBoardName'),
            gameModeBadge: $('#gameModeBadge')
        };

        this.quitArmed = false;
        this.quitTimer = null;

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
        this.els.continueBtn.addEventListener('click', () => this.continueListening());
        this.els.answerForm.addEventListener('submit', event => {
            event.preventDefault();
            this.submitAnswer();
        });
        this.els.skipBtn.addEventListener('click', () => this.skipQuestion());
        this.els.nextBtn.addEventListener('click', () => this.nextQuestion());
        this.els.eraChoices.addEventListener('click', event => {
            const button = event.target.closest('.era-option');
            if (button && !button.disabled) {
                this.chooseEra(button.dataset.era);
            }
        });
        this.els.quitBtn.addEventListener('click', () => this.exit());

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
                results: [],
                usedContinue: false,
                continueCount: 0,
                continueAllowed: game.mode !== 'preview10'
            };
            this.els.gameBoardName.textContent = game.boardName;
            this.els.gameModeBadge.hidden = false;
            this.els.gameModeBadge.textContent = MODE_LABELS[game.mode] || game.mode;
            this.configureAnswerUi(game);
            showScreen('game');
            this.loadQuestion(0);
            return true;
        } catch (error) {
            toast(error.message);
            return false;
        }
    }

    configureAnswerUi(game) {
        const kind = game.answerKind;
        this.els.answerInput.hidden = kind === 'era';
        this.els.submitBtn.hidden = kind === 'era';
        this.els.eraChoices.hidden = kind !== 'era';

        if (kind === 'artist') {
            this.els.answerLabel.textContent = '歌手（多位歌手答对其中一位即可）';
            this.els.answerInput.placeholder = '暂停后输入歌手名';
        } else if (kind === 'era') {
            this.els.answerLabel.textContent = '选择这首歌的年代';
        } else {
            this.els.answerLabel.textContent = '歌名（歌手不参与判定）';
            this.els.answerInput.placeholder = '暂停后输入歌名';
        }

        this.els.eraChoices.innerHTML = '';
        if (kind === 'era') {
            for (const code of game.choices || []) {
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'era-option';
                button.dataset.era = code;
                button.innerHTML = `<span>${code}</span><small>${ERA_LABELS[code] || ''}</small>`;
                this.els.eraChoices.appendChild(button);
            }
        }
    }

    loadQuestion(index) {
        const state = this.state;
        if (!state) {
            return;
        }
        clearTimeout(this.autoTimer);
        this.resetQuit();
        state.index = index;
        state.phase = 'idle';
        state.locked = false;
        state.usedContinue = false;
        state.continueCount = 0;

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
        this.els.continueBtn.disabled = true;
        this.els.skipBtn.disabled = false;
        this.els.nextBtn.hidden = true;
        this.setEraDisabled(true);

        const kind = state.game.answerKind;
        if (kind === 'era') {
            this.els.answerHint.textContent = '先点播放，然后点选一个年代提交；选完即锁定计时。';
        } else if (kind === 'artist') {
            this.els.answerHint.textContent = '先点播放，暂停后才能提交；答对其中一位歌手即可。';
        } else {
            if (state.game.mode === 'preview10') {
                this.els.answerHint.textContent = '急速抢答：答对 100 分，答错 0 分；只播前 10 秒，继续听不可用。';
            } else {
                this.els.answerHint.textContent = state.game.limitSeconds > 0
                    ? `到 ${state.game.limitSeconds} 秒会自动暂停并锁定；暂停后可提交。`
                    : '先点播放，暂停后才能提交；也可以直接跳过。';
            }
        }
    }

    setEraDisabled(disabled) {
        this.els.eraChoices.querySelectorAll('.era-option').forEach(button => {
            button.disabled = disabled;
        });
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
        if (!state || (state.phase !== 'idle' && state.phase !== 'playing')) {
            return;
        }
        if (state.phase === 'playing') {
            this.pauseByUser();
            return;
        }

        state.phase = 'playing';
        state.locked = false;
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
            return;
        }
        if (state.game.answerKind === 'era') {
            this.setEraDisabled(false);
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
        this.els.continueBtn.disabled = !state.continueAllowed;
        this.els.submitBtn.disabled = false;
        this.setEraDisabled(false);

        const kind = state.game.answerKind;
        if (kind === 'era') {
            this.els.answerHint.textContent = '点选一个年代提交；选完即锁定计时。';
        } else {
            this.els.answerHint.textContent = '输入后提交；答错会显示正确答案。';
            this.els.answerInput.focus({ preventScroll: true });
        }
    }

    async continueListening() {
        const state = this.state;
        if (!state || state.phase !== 'paused' || !state.continueAllowed) {
            return;
        }
        this.els.continueBtn.disabled = true;
        try {
            await this.audio.play();
        } catch (error) {
            this.els.continueBtn.disabled = false;
            toast('浏览器没能继续播放，请再点一次');
            return;
        }

        this.timer.start();
        state.phase = 'playing';
        state.locked = false;
        state.usedContinue = true;
        state.continueCount += 1;

        this.els.playBtn.disabled = false;
        this.els.playBtn.classList.add('is-playing');
        this.els.playBtn.setAttribute('aria-label', '暂停');
        this.els.playIcon.textContent = '❚❚';
        this.els.playHint.textContent = '继续播放中，计时继续累加';
        this.els.submitBtn.disabled = true;
        this.els.answerHint.textContent = '继续播放中；再次暂停后可提交。';
        if (state.game.answerKind === 'era') {
            this.setEraDisabled(false);
        } else {
            this.setEraDisabled(true);
        }
    }

    handleLimit() {
        const state = this.state;
        if (!state || state.phase !== 'playing') {
            return;
        }
        this.timer.stop();
        state.phase = 'limited';
        state.locked = true;

        this.els.playBtn.disabled = true;
        this.els.playBtn.classList.remove('is-playing');
        this.els.playIcon.textContent = '▶';
        this.els.playHint.textContent = `已播满 ${state.game.limitSeconds} 秒，自动锁定`;
        this.els.continueBtn.disabled = true;
        this.els.submitBtn.disabled = false;
        this.setEraDisabled(false);
        this.els.answerHint.textContent = `前 ${state.game.limitSeconds} 秒已播完，凭记忆作答吧。`;
        if (state.game.answerKind !== 'era') {
            this.els.answerInput.focus({ preventScroll: true });
        }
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
        if (!state || (state.phase !== 'paused' && state.phase !== 'limited')) {
            toast('请先暂停，再提交答案');
            return;
        }
        if (state.game.answerKind === 'era') {
            return;
        }
        const answer = this.els.answerInput.value.trim();
        if (!answer) {
            toast(state.game.answerKind === 'artist' ? '先输入歌手名再提交' : '先输入歌名再提交');
            this.els.answerInput.focus({ preventScroll: true });
            return;
        }
        await this.sendAnswer(answer);
    }

    async chooseEra(code) {
        const state = this.state;
        if (!state || state.phase === 'revealed') {
            return;
        }
        if (state.phase === 'idle') {
            toast('先点播放，再选年代');
            return;
        }
        if (state.phase === 'playing') {
            this.audio.pause();
            this.timer.stop();
            state.locked = true;
            state.phase = 'paused';
            this.els.playBtn.disabled = true;
            this.els.playBtn.classList.remove('is-playing');
            this.els.playIcon.textContent = '▶';
            this.els.playHint.textContent = '已选年代，计时已锁定';
        }
        await this.sendAnswer(code);
    }

    async sendAnswer(answer) {
        const state = this.state;
        this.els.submitBtn.disabled = true;
        this.els.continueBtn.disabled = true;
        this.els.skipBtn.disabled = true;
        this.els.answerInput.disabled = true;
        this.setEraDisabled(true);

        try {
            const result = await api.answer(state.game.gameId, {
                index: state.index,
                answer,
                elapsedMs: Math.round(this.timer.elapsed),
                usedContinue: state.usedContinue,
                continueCount: state.continueCount
            });
            state.results.push(result);
            this.showReveal(result, false);
        } catch (error) {
            toast(error.message);
            this.els.submitBtn.disabled = false;
            this.els.skipBtn.disabled = false;
            this.els.answerInput.disabled = false;
            this.setEraDisabled(false);
            this.els.continueBtn.disabled = state.phase !== 'paused' || !state.continueAllowed;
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
        this.els.continueBtn.disabled = true;
        this.els.skipBtn.disabled = true;
        this.els.answerInput.disabled = true;
        this.setEraDisabled(true);

        try {
            const result = await api.skip(state.game.gameId, state.index);
            state.results.push(result);
            if (isLast) {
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
        const kind = state.game.answerKind;

        this.els.answerForm.hidden = true;
        this.els.revealPanel.hidden = false;
        this.els.revealVerdict.textContent = skipped ? '已跳过' : (result.correct ? '答对了' : '答错了');
        this.els.revealVerdict.className = `reveal-verdict ${result.correct ? 'ok' : 'bad'}`;

        this.els.revealLabel.textContent = kind === 'artist' ? '正确歌手' : (kind === 'era' ? '正确年代' : '正确答案');
        this.els.revealTitle.textContent = result.correctAnswer || '（未知）';
        if (kind === 'artist') {
            this.els.revealArtist.textContent = result.title ? `《${result.title}》` : '';
        } else if (kind === 'era') {
            this.els.revealArtist.textContent = `《${result.title}》${result.artist ? ' · ' + result.artist : ''}`;
        } else {
            this.els.revealArtist.textContent = result.artist ? `— ${result.artist}` : '';
        }

        if (skipped) {
            this.els.revealScore.textContent = '本题 0 分';
        } else {
            let text = `本题 ${result.score} 分 · 用时 ${formatSeconds(result.elapsedMs)}`;
            if (result.usedContinue) {
                text += ` · 继续听 ${result.continueCount} 次`;
                if (result.deduction > 0) {
                    text += `（−${result.deduction} 分）`;
                }
            }
            this.els.revealScore.textContent = text;
        }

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
        clearTimeout(this.quitTimer);
        this.quitArmed = false;
        this.els.quitBtn.textContent = '退出本局';
        this.els.quitBtn.classList.remove('is-armed');
        this.timer.stop();
        this.audio.reset();
        this.state = null;
    }

    exit() {
        if (!this.state) {
            return;
        }
        if (!this.quitArmed) {
            this.quitArmed = true;
            this.els.quitBtn.textContent = '再点一次确认退出';
            this.els.quitBtn.classList.add('is-armed');
            clearTimeout(this.quitTimer);
            this.quitTimer = setTimeout(() => this.resetQuit(), 3000);
            return;
        }
        clearTimeout(this.quitTimer);
        this.abort();
        this.onExit();
    }

    resetQuit() {
        this.quitArmed = false;
        this.els.quitBtn.textContent = '退出本局';
        this.els.quitBtn.classList.remove('is-armed');
    }
}
