import { api } from './api.js';
import { Timer, GameAudio } from './player.js';
import { playSfx } from './sfx.js';
import { $, showScreen, formatSeconds, formatScore, toast } from './ui.js';


const GAMEPLAY_LABELS = {
    'guess-name': '猜歌名',
    'guess-singer': '猜歌手',
    'guess-era': '猜年代',
    'guess-lyric': '接歌词'
};

const DIFFICULTY_LABELS = {
    easy: '简易',
    normal: '普通',
    hard: '困难'
};

const ERA_LABELS = {
    '80s': '80年代',
    '90s': '90年代',
    '00s': '00年代',
    '10s': '10年代',
    '20s': '20年代'
};

/**
 * 游戏屏：大圆形播放/暂停、进度条、计时、作答、跳过、展示答案、结算。
 * 普通难度可反复暂停/继续；困难难度到 10 秒后由 GameAudio 自动暂停并锁定。
 */
export class GameScreen {

    constructor({ onFinished, onExit }) {
        this.onFinished = onFinished;
        this.onExit = onExit;
        this.state = null;
        this.config = null;

        this.els = {
            playBtn: $('#playBtn'),
            playHint: $('#playHint'),
            questionIndex: $('#questionIndex'),
            timerText: $('#timerText'),
            audioTime: $('#audioTime'),
            audioLimit: $('#audioLimit'),
            progressFill: $('#progressFill'),
            audioProgress: $('#audioProgress'),
            answerForm: $('#answerForm'),
            answerLabel: $('#answerLabel'),
            answerInput: $('#answerInput'),
            eraChoices: $('#eraChoices'),
            titleChoices: $('#titleChoices'),
            lyricHint: $('#lyricHint'),
            lyricHintText: $('#lyricHintText'),
            submitBtn: $('#submitBtn'),
            skipBtn: $('#skipBtn'),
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
        this.skipArmed = false;
        this.skipTimer = null;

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
        this.els.eraChoices.addEventListener('click', event => {
            const button = event.target.closest('.era-option');
            if (button && !button.disabled) {
                this.chooseEra(button.dataset.era);
            }
        });
        this.els.titleChoices.addEventListener('click', event => {
            const button = event.target.closest('.title-choice-option');
            if (button && !button.disabled) {
                this.chooseTitleChoice(button.dataset.title);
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
                finishing: false,
                sending: false,
                selectedEra: null,
                selectedTitleChoice: null,
                results: []
            };
            this.els.gameBoardName.textContent = game.boardName;
            this.els.gameModeBadge.textContent =
                `${GAMEPLAY_LABELS[game.gameplay] || game.gameplay} · ${DIFFICULTY_LABELS[game.difficulty] || game.difficulty}`;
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
        const isChoice = kind === 'era' || kind === 'title-choice';
        this.els.answerInput.hidden = isChoice;
        this.els.eraChoices.hidden = kind !== 'era';
        this.els.titleChoices.hidden = kind !== 'title-choice';

        if (kind === 'artist') {
            this.els.answerLabel.textContent = '歌手';
            this.els.answerInput.placeholder = '输入歌手名';
        } else if (kind === 'era') {
            this.els.answerLabel.textContent = '年代';
        } else if (kind === 'lyric') {
            this.els.answerLabel.textContent = '下一句歌词';
            this.els.answerInput.placeholder = '输入下一句歌词';
        } else if (kind === 'title-choice') {
            this.els.answerLabel.textContent = '选择歌名';
        } else {
            this.els.answerLabel.textContent = '歌名';
            this.els.answerInput.placeholder = '输入歌名';
        }

        this.els.eraChoices.innerHTML = '';
        if (kind === 'era') {
            for (const code of game.choices || []) {
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'era-option';
                button.dataset.era = code;
                button.setAttribute('aria-pressed', 'false');
                button.textContent = ERA_LABELS[code] || code;
                this.els.eraChoices.appendChild(button);
            }
        }
        this.els.titleChoices.innerHTML = '';
    }

    loadQuestion(index) {
        const state = this.state;
        if (!state) {
            return;
        }
        this.resetQuit();
        this.resetSkip();
        state.index = index;
        state.phase = 'idle';
        state.sending = false;
        state.selectedEra = null;
        state.selectedTitleChoice = null;

        this.timer.reset();
        this.audio.reset();
        const question = state.game.questions[index];
        const isLyric = state.game.answerKind === 'lyric';
        this.audio.load(question.audioUrl, isLyric ? (question.playStartSeconds || 0) : 0);
        const limit = isLyric && question.pauseAtSeconds > 0 ? question.pauseAtSeconds : state.game.limitSeconds;
        this.audio.setLimit(limit);

        this.els.lyricHint.hidden = !isLyric;
        if (isLyric) {
            this.els.lyricHintText.textContent = (question.hintLines || []).map(line => `「${line}」`).join(' ');
        }

        this.els.questionIndex.textContent = `第 ${index + 1} / ${state.game.questionCount} 题`;
        this.els.playBtn.disabled = false;
        this.els.playBtn.classList.remove('is-playing');
        this.els.playBtn.setAttribute('aria-label', '播放');
        this.els.playHint.textContent = isLyric ? '点击播放，从开头或副歌开始' : '点击播放';
        this.els.timerText.textContent = '0.0s';
        this.els.audioTime.textContent = '0.0s';
        if (isLyric && limit > 0) {
            this.els.audioLimit.textContent = `/ ${Math.max(0, limit - (question.playStartSeconds || 0)).toFixed(1)}s`;
        } else {
            this.els.audioLimit.textContent = limit > 0 ? `/ ${limit}s` : '';
        }
        this.els.progressFill.style.width = '0%';
        this.els.audioProgress.setAttribute('aria-valuenow', '0');

        this.els.answerForm.hidden = false;
        this.els.revealPanel.hidden = true;
        this.els.answerInput.value = '';
        this.els.answerInput.disabled = false;
        this.els.submitBtn.disabled = true;
        this.els.skipBtn.disabled = false;
        this.els.nextBtn.hidden = true;
        this.renderTitleChoices(question);
        this.setChoicesDisabled(true);
        this.resetEraSelection();
    }

    resetEraSelection() {
        this.els.eraChoices.querySelectorAll('.era-option').forEach(button => {
            button.classList.remove('is-selected');
            button.setAttribute('aria-pressed', 'false');
        });
    }

    setEraDisabled(disabled) {
        this.els.eraChoices.querySelectorAll('.era-option').forEach(button => {
            button.disabled = disabled;
        });
    }

    setTitleChoicesDisabled(disabled) {
        this.els.titleChoices.querySelectorAll('.title-choice-option').forEach(button => {
            button.disabled = disabled;
        });
    }

    setChoicesDisabled(disabled) {
        this.setEraDisabled(disabled);
        this.setTitleChoicesDisabled(disabled);
    }

    renderTitleChoices(question) {
        this.els.titleChoices.innerHTML = '';
        if (!this.state || this.state.game.answerKind !== 'title-choice') {
            return;
        }
        for (const title of question.options || []) {
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'title-choice-option';
            button.dataset.title = title;
            button.setAttribute('aria-pressed', 'false');
            button.textContent = title;
            this.els.titleChoices.appendChild(button);
        }
    }

    updateSubmitState() {
        const state = this.state;
        if (!state) {
            return;
        }
        const canSubmitPhase = state.phase === 'paused' || state.phase === 'limited' || state.phase === 'ended';
        const kind = state.game.answerKind;
        const hasAnswer = kind === 'era' ? Boolean(state.selectedEra)
            : (kind === 'title-choice' ? Boolean(state.selectedTitleChoice) : true);
        this.els.submitBtn.disabled = !(canSubmitPhase && hasAnswer && !state.sending && !state.finishing);
    }

    renderTimer(ms) {
        if (this.els.timerText) {
            this.els.timerText.textContent = formatSeconds(ms);
        }
    }

    /**
     * 沿用原来的音频进度逻辑：困难用 10 秒上限，普通用音频总时长。
     * 接歌词的进度按唱段内部计算：从唱段起点显示 0，播到停点即唱段全长。
     * 进度条只调整位置和大小；这里同时把已播时间、总时长回显在进度条下方。
     */
    renderAudioTime(current, duration) {
        const state = this.state;
        const question = state && state.game && state.game.answerKind === 'lyric'
            ? state.game.questions[state.index] : null;
        const isLyric = Boolean(question);
        const raw = Number.isFinite(current) ? Math.max(0, current) : 0;
        let position = raw;
        let span = this.audio.limit > 0 ? this.audio.limit : (duration > 0 && Number.isFinite(duration) ? duration : 0);
        if (isLyric) {
            const clipStart = question.playStartSeconds || 0;
            const clipEnd = question.pauseAtSeconds || state.game.limitSeconds || duration || 0;
            span = Math.max(0, clipEnd - clipStart);
            position = Math.min(span, Math.max(0, raw - clipStart));
        }
        const percent = span > 0 ? Math.min(100, Math.max(0, (position / span) * 100)) : 0;
        this.els.audioTime.textContent = `${position.toFixed(1)}s`;
        if (isLyric) {
            this.els.audioLimit.textContent = span > 0 ? `/ ${span.toFixed(1)}s` : '';
        } else if (this.audio.limit > 0) {
            this.els.audioLimit.textContent = `/ ${this.audio.limit}s`;
        } else {
            this.els.audioLimit.textContent = duration > 0 && Number.isFinite(duration)
                ? `/ ${duration.toFixed(0)}s`
                : '';
        }
        this.els.progressFill.style.width = `${percent}%`;
        this.els.audioProgress.setAttribute('aria-valuenow', String(Math.round(percent)));
    }

    async togglePlay() {
        const state = this.state;
        if (!state || state.sending || state.finishing) {
            return;
        }
        if (state.phase === 'playing') {
            this.pauseByUser();
            return;
        }
        if (state.phase !== 'idle' && state.phase !== 'paused') {
            return;
        }
        const previousPhase = state.phase;
        state.phase = 'playing';
        this.els.playBtn.classList.add('is-playing');
        this.els.playBtn.setAttribute('aria-label', '暂停');
        this.els.playHint.textContent = '播放中';
        this.timer.start();
        if (state.game.answerKind === 'era' || state.game.answerKind === 'title-choice') {
            this.setChoicesDisabled(false);
        }
        this.updateSubmitState();

        try {
            await this.audio.play();
        } catch (error) {
            if (this.state !== state) {
                return;
            }
            this.timer.stop();
            state.phase = previousPhase;
            this.els.playBtn.classList.remove('is-playing');
            this.els.playBtn.setAttribute('aria-label', '播放');
            this.els.playHint.textContent = previousPhase === 'paused' ? '已暂停' : '点击播放';
            if (previousPhase === 'idle') {
                this.setChoicesDisabled(true);
            }
            this.updateSubmitState();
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
        this.els.playBtn.classList.remove('is-playing');
        this.els.playBtn.setAttribute('aria-label', '播放');
        this.els.playBtn.disabled = false;
        this.els.playHint.textContent = '已暂停';
        this.updateSubmitState();
        if (state.game.answerKind !== 'era' && state.game.answerKind !== 'title-choice') {
            this.els.answerInput.focus({ preventScroll: true });
        }
    }

    handleLimit() {
        const state = this.state;
        if (!state || state.phase !== 'playing') {
            return;
        }
        this.timer.stop();
        state.phase = 'limited';
        this.els.playBtn.disabled = true;
        this.els.playBtn.classList.remove('is-playing');
        this.els.playBtn.setAttribute('aria-label', '播放');
        this.els.playHint.textContent = state.game.answerKind === 'lyric'
            ? '已唱完两句，请接下一句'
            : `已播满 ${state.game.limitSeconds} 秒`;
        this.updateSubmitState();
        if (state.game.answerKind !== 'era' && state.game.answerKind !== 'title-choice') {
            this.els.answerInput.focus({ preventScroll: true });
        }
    }

    handleEnded() {
        const state = this.state;
        if (!state || state.phase !== 'playing') {
            return;
        }
        this.timer.stop();
        state.phase = 'ended';
        this.els.playBtn.disabled = true;
        this.els.playBtn.classList.remove('is-playing');
        this.els.playBtn.setAttribute('aria-label', '播放');
        this.els.playHint.textContent = '播放结束';
        this.updateSubmitState();
        if (state.game.answerKind !== 'era' && state.game.answerKind !== 'title-choice') {
            this.els.answerInput.focus({ preventScroll: true });
        }
    }

    handleAudioError() {
        toast('这首歌的音频无法播放，可能是格式或文件问题，可以先跳过');
    }

    chooseEra(code) {
        const state = this.state;
        if (!state || state.sending || state.phase === 'revealed' || state.phase === 'idle' || state.phase === 'skipping') {
            return;
        }
        if (!ERA_LABELS[code]) {
            return;
        }
        state.selectedEra = code;
        this.els.eraChoices.querySelectorAll('.era-option').forEach(button => {
            const selected = button.dataset.era === code;
            button.classList.toggle('is-selected', selected);
            button.setAttribute('aria-pressed', String(selected));
        });
        this.updateSubmitState();
    }

    chooseTitleChoice(title) {
        const state = this.state;
        if (!state || state.game.answerKind !== 'title-choice' || state.sending
                || state.phase === 'revealed' || state.phase === 'idle' || state.phase === 'skipping') {
            return;
        }
        const buttons = Array.from(this.els.titleChoices.querySelectorAll('.title-choice-option'));
        if (!buttons.some(button => button.dataset.title === title)) {
            return;
        }
        state.selectedTitleChoice = title;
        buttons.forEach(button => {
            const selected = button.dataset.title === title;
            button.classList.toggle('is-selected', selected);
            button.setAttribute('aria-pressed', String(selected));
        });
        this.updateSubmitState();
    }

    async submitAnswer() {
        const state = this.state;
        if (!state || state.sending || state.finishing || state.phase === 'revealed' || state.phase === 'skipping') {
            return;
        }
        if (state.phase !== 'paused' && state.phase !== 'limited' && state.phase !== 'ended') {
            toast('请先暂停，再提交答案');
            return;
        }

        let answer;
        if (state.game.answerKind === 'era') {
            if (!state.selectedEra) {
                toast('先选择一个年代');
                return;
            }
            answer = state.selectedEra;
        } else if (state.game.answerKind === 'title-choice') {
            if (!state.selectedTitleChoice) {
                toast('先选择一个歌名');
                return;
            }
            answer = state.selectedTitleChoice;
        } else {
            answer = this.els.answerInput.value.trim();
            if (!answer) {
                toast(state.game.answerKind === 'artist' ? '先输入歌手名再提交'
                    : (state.game.answerKind === 'lyric' ? '先输入下一句歌词再提交' : '先输入歌名再提交'));
                this.els.answerInput.focus({ preventScroll: true });
                return;
            }
        }
        await this.sendAnswer(answer);
    }

    async sendAnswer(answer) {
        const state = this.state;
        state.sending = true;
        this.els.submitBtn.disabled = true;
        this.els.skipBtn.disabled = true;
        this.els.answerInput.disabled = true;
        this.setChoicesDisabled(true);

        try {
            const result = await api.answer(state.game.gameId, {
                index: state.index,
                answer,
                elapsedMs: Math.round(this.timer.elapsed)
            });
            if (this.state !== state) {
                return;
            }
            state.results.push(result);
            state.sending = false;
            this.showReveal(result, false);
        } catch (error) {
            if (this.state !== state) {
                return;
            }
            toast(error.message);
            state.sending = false;
            this.els.skipBtn.disabled = false;
            this.els.answerInput.disabled = false;
            this.setChoicesDisabled(false);
            this.updateSubmitState();
        }
    }

    async skipQuestion() {
        const state = this.state;
        if (!state || state.sending || state.finishing || state.phase === 'revealed' || state.phase === 'skipping') {
            return;
        }
        if (!this.skipArmed) {
            this.skipArmed = true;
            this.els.skipBtn.textContent = '再点一次确认跳过';
            this.els.skipBtn.classList.add('is-armed');
            clearTimeout(this.skipTimer);
            this.skipTimer = setTimeout(() => this.resetSkip(), 3000);
            return;
        }
        this.resetSkip();
        const phaseBefore = state.phase;
        this.timer.stop();
        this.audio.pause();
        state.sending = true;
        this.els.playBtn.disabled = true;
        this.els.playBtn.classList.remove('is-playing');
        this.els.submitBtn.disabled = true;
        this.els.skipBtn.disabled = true;
        this.els.answerInput.disabled = true;
        this.setChoicesDisabled(true);

        try {
            const result = await api.skip(state.game.gameId, state.index);
            if (this.state !== state) {
                return;
            }
            state.results.push(result);
            state.sending = false;
            this.showReveal(result, true);
        } catch (error) {
            if (this.state !== state) {
                return;
            }
            toast(error.message);
            state.sending = false;
            state.phase = phaseBefore;
            this.els.skipBtn.disabled = false;
            this.els.answerInput.disabled = false;
            this.els.playBtn.disabled = false;
            this.setChoicesDisabled(phaseBefore === 'idle');

            if (phaseBefore === 'playing') {
                this.els.playBtn.classList.add('is-playing');
                this.els.playBtn.setAttribute('aria-label', '暂停');
                this.els.playHint.textContent = '播放中';
                this.timer.start();
                try {
                    await this.audio.play();
                } catch (e) {
                    /* 音频恢复失败时仍允许用户再点播放或跳过 */
                }
            } else if (phaseBefore === 'paused') {
                this.els.playHint.textContent = '已暂停';
            } else if (phaseBefore === 'limited') {
                this.els.playBtn.disabled = true;
                this.els.playHint.textContent = state.game.answerKind === 'lyric'
                    ? '已唱完两句，请接下一句'
                    : `已播满 ${state.game.limitSeconds} 秒`;
            } else if (phaseBefore === 'ended') {
                this.els.playBtn.disabled = true;
                this.els.playHint.textContent = '播放结束';
            } else {
                this.els.playBtn.classList.remove('is-playing');
                this.els.playBtn.setAttribute('aria-label', '播放');
                this.els.playHint.textContent = '点击播放';
            }
            this.updateSubmitState();
        }
    }

    showReveal(result, skipped) {
        const state = this.state;
        if (!state) {
            return;
        }
        this.resetSkip();
        state.phase = 'revealed';
        state.sending = false;
        const isLast = state.index === state.game.questionCount - 1;
        const kind = state.game.answerKind;

        this.els.playBtn.disabled = true;
        this.els.playBtn.classList.remove('is-playing');
        this.els.playBtn.setAttribute('aria-label', '播放');
        if (this.els.playHint.textContent === '播放中') {
            this.els.playHint.textContent = '已暂停';
        }
        this.els.answerForm.hidden = true;
        this.els.revealPanel.hidden = false;
        this.els.revealVerdict.textContent = skipped ? '已跳过' : (result.correct ? '答对了' : '答错了');
        this.els.revealVerdict.className = `reveal-verdict ${skipped ? 'is-muted' : (result.correct ? 'is-ok' : 'is-bad')}`;

        this.els.revealLabel.textContent = kind === 'artist' ? '正确歌手'
            : (kind === 'era' ? '正确年代' : (kind === 'lyric' ? '下一句歌词' : '正确答案'));
        this.els.revealTitle.textContent = result.correctAnswer || '（未知）';
        if (kind === 'artist') {
            this.els.revealArtist.textContent = result.title ? `《${result.title}》` : '';
        } else if (kind === 'era' || kind === 'lyric') {
            this.els.revealArtist.textContent = `《${result.title}》${result.artist ? ' · ' + result.artist : ''}`;
        } else {
            this.els.revealArtist.textContent = result.artist ? `— ${result.artist}` : '';
        }

        if (skipped) {
            this.els.revealScore.textContent = '本题 0 分';
        } else {
            this.els.revealScore.textContent =
                `本题 ${formatScore(result.score)} 分 · 用时 ${formatSeconds(result.elapsedMs)}`;
        }

        this.els.nextBtn.hidden = false;
        this.els.nextBtn.textContent = isLast ? '查看结果' : '下一题';

        playSfx(skipped ? 'skip' : (result.correct ? 'correct' : 'wrong'));
    }

    nextQuestion() {
        const state = this.state;
        if (!state) {
            return;
        }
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
        try {
            const result = await api.finish(state.game.gameId);
            this.onFinished(result);
            this.abort();
        } catch (error) {
            if (this.state === state) {
                state.finishing = false;
                toast(error.message);
            }
        }
    }

    abort() {
        clearTimeout(this.quitTimer);
        this.quitArmed = false;
        this.els.quitBtn.textContent = '退出本局';
        this.els.quitBtn.classList.remove('is-armed');
        this.resetSkip();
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

    resetSkip() {
        clearTimeout(this.skipTimer);
        this.skipArmed = false;
        this.els.skipBtn.textContent = '跳过';
        this.els.skipBtn.classList.remove('is-armed');
    }
}
