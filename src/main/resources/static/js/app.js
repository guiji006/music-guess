import { api } from './api.js';
import { GameScreen } from './game.js';
import { isSoundEnabled, toggleSound, playSfx } from './sfx.js';
import { showScreen, escapeHtml, formatSeconds, formatScore, toast } from './ui.js';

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

const DIFFICULTY_HINTS = {
    easy: '四选一，按用时计分，不限播放时长',
    normal: '按用时计分，不限播放时长',
    hard: '只播前 10 秒，答对得单题满分'
};

const ICONS = {
    music: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>',
    chevron: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m9 18 6-6-6-6"/></svg>',
    check: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 6 9 17l-5-5"/></svg>',
    x: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>',
    skip: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polygon points="5 4 15 12 5 20 5 4"/><line x1="19" x2="19" y1="5" y2="19"/></svg>'
};

const game = new GameScreen({
    onFinished: renderResult,
    onExit: goHome
});

const state = {
    boards: [],
    board: null,
    gameplay: 'guess-name',
    difficulty: 'normal',
    count: 10,
    custom: false,
    config: null,
    starting: false
};

const els = {};
let rulesReturnFocus = null;
let difficultyLayout = null;

function init() {
    [
        'gameplayOptions', 'difficultyOptions', 'difficultyHint', 'homeHint',
        'chooseBoardBtn', 'libraryBackBtn', 'libraryMeta',
        'boardGrid', 'homeEmpty', 'homeError', 'refreshBoards', 'soundToggle', 'brandLink',
        'startSheet', 'sheetTitle', 'sheetMeta', 'sheetClose',
        'countOptions', 'customCountWrap', 'customCount', 'customCountHint',
        'sheetError', 'startBtn', 'rulesBtn', 'rulesSheet', 'rulesClose',
        'resultBoard', 'resultScore', 'resultSummary', 'resultBest',
        'resultList', 'replayBtn', 'backHomeBtn', 'toast'
    ].forEach(id => {
        els[id] = document.getElementById(id);
    });

    bindEvents();
    renderSoundButton();
    showScreen('home');
    applySelections();
    updateLibraryMeta();
    loadBoards();
    window.addEventListener('resize', () => layoutDifficulty(false));
}

function bindEvents() {
    els.refreshBoards.addEventListener('click', () => loadBoards(true));
    els.brandLink.addEventListener('click', event => {
        event.preventDefault();
        if (game.state) {
            game.exit();
        } else {
            goHome();
        }
    });
    els.soundToggle.addEventListener('click', () => {
        toggleSound();
        renderSoundButton();
        if (isSoundEnabled()) {
            playSfx('click');
        }
    });

    els.gameplayOptions.addEventListener('click', event => {
        const card = event.target.closest('.gameplay-card');
        if (!card || card.disabled) {
            return;
        }
        selectGameplay(card.dataset.gameplay);
    });
    els.difficultyOptions.addEventListener('click', event => {
        const button = event.target.closest('.difficulty-option');
        if (!button || button.disabled) {
            return;
        }
        selectDifficulty(button.dataset.difficulty);
    });

    els.sheetClose.addEventListener('click', closeSheet);
    els.startSheet.addEventListener('click', event => {
        if (event.target.dataset.close === 'true') {
            closeSheet();
        }
    });

    els.rulesBtn.addEventListener('click', openRules);
    els.rulesClose.addEventListener('click', closeRules);
    els.rulesSheet.addEventListener('click', event => {
        if (event.target.closest('[data-rules-close="true"]')) {
            closeRules();
        }
    });

    document.addEventListener('keydown', event => {
        if (event.key !== 'Escape') {
            return;
        }
        if (!els.rulesSheet.hidden) {
            event.preventDefault();
            closeRules();
        } else if (!els.startSheet.hidden) {
            closeSheet();
        }
    });

    els.countOptions.addEventListener('click', event => {
        const chip = event.target.closest('.chip');
        if (!chip || chip.disabled) {
            return;
        }
        if (chip.dataset.count === 'custom') {
            els.customCountWrap.hidden = false;
            els.customCount.value = String(clampCount(els.customCount.value));
            applyCountSelection(Number(els.customCount.value), true);
            els.customCount.focus({ preventScroll: true });
        } else {
            const value = Number(chip.dataset.count);
            els.customCountWrap.hidden = true;
            els.customCount.value = String(value);
            applyCountSelection(value, false);
        }
    });

    els.customCount.addEventListener('input', () => {
        const value = Number(els.customCount.value);
        if (Number.isFinite(value) && state.board) {
            els.customCountHint.textContent = `1 - ${availableCount()}，当前 ${clampCount(value)}`;
        }
    });

    els.startBtn.addEventListener('click', startSelected);
    els.replayBtn.addEventListener('click', replay);
    els.backHomeBtn.addEventListener('click', goLibrary);
    els.chooseBoardBtn.addEventListener('click', goLibrary);
    els.libraryBackBtn.addEventListener('click', goHome);
}

/* ==================== 首页 ==================== */

async function loadBoards(notify = false) {
    els.homeError.hidden = true;
    try {
        state.boards = await api.boards();
        renderBoards();
        if (notify) {
            toast(`题库已刷新：${state.boards.length} 个板块`);
        }
    } catch (error) {
        els.boardGrid.innerHTML = '';
        els.boardGrid.hidden = true;
        els.homeEmpty.hidden = true;
        els.homeHint.hidden = true;
        els.homeError.textContent = `题库加载失败：${error.message}`;
        els.homeError.hidden = false;
    }
}

function supportsGameplay(board, gameplay) {
    if (!board) {
        return false;
    }
    if (gameplay === 'guess-singer') {
        // 以歌手命名的专题板块（周杰伦、陈奕迅等）不能用来猜歌手，否则板块名就是答案。
        return board.singerCount > 0 && !board.namedAfterArtist;
    }
    if (gameplay === 'guess-era') {
        return board.eraCount > 0;
    }
    if (gameplay === 'guess-lyric') {
        return board.lyricCount > 0;
    }
    return board.count > 0;
}

function bestFor(board) {
    const key = `${state.gameplay}:${state.difficulty}`;
    return board.bestByMode ? board.bestByMode[key] : null;
}

function bestText(board, available) {
    if (!available) {
        return { text: '该玩法不可用', empty: true };
    }
    const best = bestFor(board);
    if (!best) {
        return { text: '还没有成绩', empty: true };
    }
    return { text: `最高 ${best.score} 分`, empty: false };
}

function renderBoards() {
    const boards = state.boards;
    els.homeEmpty.hidden = boards.length > 0;
    els.boardGrid.hidden = boards.length === 0;
    els.homeHint.hidden = true;
    if (boards.length === 0) {
        els.boardGrid.innerHTML = '';
        return;
    }

    const supported = boards
        .filter(board => supportsGameplay(board, state.gameplay))
        .sort((a, b) => Array.from(b.name || '').length - Array.from(a.name || '').length);
    els.homeEmpty.hidden = supported.length > 0;
    els.boardGrid.hidden = supported.length === 0;
    els.homeHint.hidden = supported.length > 0;
    if (supported.length === 0) {
        els.boardGrid.innerHTML = '';
        if (boards.length > 0) {
            els.homeHint.textContent = `当前没有支持「${GAMEPLAY_LABELS[state.gameplay]}」的板块`;
            els.homeHint.hidden = false;
        }
        return;
    }

    els.boardGrid.innerHTML = supported.map((board, index) => {
        const best = bestText(board, true);
        const bestClass = !best.empty ? '' : ' is-empty';
        const cover = Array.from(board.name || '')[0] || ICONS.music;
        return `
        <button class="board-card" type="button" data-index="${index}">
            <span class="board-cover" aria-hidden="true">${escapeHtml(cover)}</span>
            <span class="board-body">
                <span class="board-name">${escapeHtml(board.name)}</span>
                <span class="board-meta">
                    <span>${board.count} 首歌</span>
                    <span class="board-best${bestClass}">${escapeHtml(best.text)}</span>
                </span>
            </span>
            <span class="board-arrow" aria-hidden="true">${ICONS.chevron}</span>
        </button>`;
    }).join('');

    els.boardGrid.querySelectorAll('.board-card').forEach(card => {
        card.addEventListener('click', () => openSheet(supported[Number(card.dataset.index)]));
    });
}

function applySelections() {
    if (state.gameplay !== 'guess-name' && state.difficulty === 'easy') {
        state.difficulty = 'normal';
    }
    els.gameplayOptions.querySelectorAll('.gameplay-card').forEach(card => {
        const selected = card.dataset.gameplay === state.gameplay;
        card.classList.toggle('is-selected', selected);
        card.setAttribute('aria-pressed', String(selected));
    });
    els.difficultyOptions.querySelectorAll('.difficulty-option').forEach(button => {
        if (button.dataset.difficulty === 'easy') {
            button.hidden = state.gameplay !== 'guess-name';
        }
        const selected = button.dataset.difficulty === state.difficulty;
        button.classList.toggle('is-selected', selected);
        button.setAttribute('aria-pressed', String(selected));
    });
    els.difficultyHint.textContent = DIFFICULTY_HINTS[state.difficulty];
    updateLibraryMeta();
    layoutDifficulty(true);
}

/**
 * 难度切换的滑动标签。选中底色从旧位置横向拉伸覆盖两端，再收拢到新位置；
 * 切到其他玩法隐藏「简易」时，胶囊宽度也同步伸缩。
 */
function layoutDifficulty(animate) {
    const options = els.difficultyOptions;
    const thumb = options && options.querySelector('.difficulty-thumb');
    if (!thumb) {
        return;
    }
    const visible = Array.from(options.querySelectorAll('.difficulty-option'))
        .filter(button => !button.hidden);
    const target = visible.find(button => button.dataset.difficulty === state.difficulty) || visible[0];
    if (!target) {
        return;
    }

    options.getAnimations().forEach(animation => animation.cancel());
    thumb.getAnimations().forEach(animation => animation.cancel());

    const optionsRect = options.getBoundingClientRect();
    const targetRect = target.getBoundingClientRect();
    const style = getComputedStyle(options);
    const borderRight = parseFloat(style.borderRightWidth) || 0;
    const right = optionsRect.right - borderRight - targetRect.right;
    const width = targetRect.width;
    const containerWidth = optionsRect.width;
    const previous = difficultyLayout;

    thumb.style.right = `${right}px`;
    thumb.style.width = `${width}px`;
    difficultyLayout = { right, width, containerWidth };

    const reduceMotion = window.matchMedia
        && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (!animate || !previous || reduceMotion) {
        return;
    }
    const unionRight = Math.min(previous.right, right);
    const unionEnd = Math.max(previous.right + previous.width, right + width);
    thumb.animate([
        { right: `${previous.right}px`, width: `${previous.width}px` },
        { right: `${unionRight}px`, width: `${unionEnd - unionRight}px`, offset: 0.46 },
        { right: `${right}px`, width: `${width}px` }
    ], { duration: 280, easing: 'cubic-bezier(0.22, 0.8, 0.24, 1)' });

    if (Math.abs(previous.containerWidth - containerWidth) > 0.5) {
        options.animate([
            { width: `${previous.containerWidth}px` },
            { width: `${containerWidth}px` }
        ], { duration: 280, easing: 'cubic-bezier(0.22, 0.8, 0.24, 1)' });
    }
}

function updateLibraryMeta() {
    if (els.libraryMeta) {
        els.libraryMeta.textContent = `${GAMEPLAY_LABELS[state.gameplay]} · ${DIFFICULTY_LABELS[state.difficulty]}`;
    }
}

function selectGameplay(gameplay) {
    if (!GAMEPLAY_LABELS[gameplay] || gameplay === state.gameplay) {
        return;
    }
    state.gameplay = gameplay;
    if (gameplay !== 'guess-name' && state.difficulty === 'easy') {
        state.difficulty = 'normal';
    }
    state.board = null;
    applySelections();
    renderBoards();
}

function selectDifficulty(difficulty) {
    if (!DIFFICULTY_LABELS[difficulty] || difficulty === state.difficulty
            || (difficulty === 'easy' && state.gameplay !== 'guess-name')) {
        return;
    }
    state.difficulty = difficulty;
    state.board = null;
    applySelections();
    renderBoards();
}

/* ==================== 题数设置 ==================== */

function openSheet(board) {
    if (!board || !supportsGameplay(board, state.gameplay)) {
        return;
    }
    state.board = board;

    els.sheetTitle.textContent = board.name;
    els.sheetError.hidden = true;
    els.startBtn.disabled = false;
    els.startBtn.textContent = '开始游戏';

    refreshSheetMeta();
    refreshCountOptions();

    els.startSheet.hidden = false;
    syncSheetOpen();
}

function closeSheet() {
    els.startSheet.hidden = true;
    syncSheetOpen();
}

function syncSheetOpen() {
    document.body.classList.toggle('sheet-open', !els.startSheet.hidden || !els.rulesSheet.hidden);
}

function openRules() {
    if (!els.rulesSheet.hidden) {
        return;
    }
    rulesReturnFocus = els.rulesBtn;
    els.rulesSheet.hidden = false;
    syncSheetOpen();
    els.rulesClose.focus({ preventScroll: true });
}

function closeRules() {
    if (els.rulesSheet.hidden) {
        return;
    }
    els.rulesSheet.hidden = true;
    syncSheetOpen();
    const target = rulesReturnFocus && document.contains(rulesReturnFocus) ? rulesReturnFocus : els.rulesBtn;
    rulesReturnFocus = null;
    if (target && typeof target.focus === 'function') {
        target.focus({ preventScroll: true });
    }
}

function availableCount() {
    if (!state.board) {
        return 0;
    }
    if (state.gameplay === 'guess-era') {
        return state.board.eraCount;
    }
    if (state.gameplay === 'guess-singer') {
        return state.board.singerCount;
    }
    if (state.gameplay === 'guess-lyric') {
        return state.board.lyricCount;
    }
    return state.board.count;
}

function refreshSheetMeta() {
    if (!state.board) {
        return;
    }
    const available = availableCount();
    const best = bestFor(state.board);
    const parts = [
        `${GAMEPLAY_LABELS[state.gameplay]} · ${DIFFICULTY_LABELS[state.difficulty]}`,
        `共 ${state.board.count} 首歌`
    ];
    if (state.gameplay === 'guess-era' || state.gameplay === 'guess-singer' || state.gameplay === 'guess-lyric') {
        parts.push(`本玩法可用 ${available} 首`);
    }
    parts.push(best ? `最高 ${best.score} 分（${best.questionCount} 题）` : '还没有成绩');
    els.sheetMeta.textContent = parts.join(' · ');
}

function refreshCountOptions() {
    const max = availableCount();
    els.customCount.max = String(Math.max(1, max));
    els.customCount.min = '1';
    els.customCountHint.textContent = `1 - ${max}`;

    els.countOptions.querySelectorAll('.chip').forEach(chip => {
        const raw = chip.dataset.count;
        chip.disabled = raw !== 'custom' && Number(raw) > max;
    });

    let defaultCount;
    let custom = false;
    if (max >= 10) {
        defaultCount = 10;
    } else if (max >= 5) {
        defaultCount = 5;
    } else {
        defaultCount = Math.max(1, max);
        custom = true;
    }
    els.customCount.value = String(defaultCount);
    els.customCountWrap.hidden = !custom;
    applyCountSelection(defaultCount, custom);
}

function applyCountSelection(value, custom) {
    state.custom = custom;
    state.count = custom ? clampCount(els.customCount.value) : value;

    els.countOptions.querySelectorAll('.chip').forEach(chip => {
        const chipValue = chip.dataset.count;
        const selected = chipValue === 'custom'
            ? custom
            : !custom && Number(chipValue) === value;
        chip.classList.toggle('is-selected', selected);
        chip.setAttribute('aria-pressed', String(selected));
    });
}

function clampCount(value) {
    const max = Math.max(1, availableCount());
    const number = Math.floor(Number(value));
    if (!Number.isFinite(number)) {
        return 1;
    }
    return Math.max(1, Math.min(number, max));
}

async function startSelected() {
    if (!state.board || state.starting) {
        return;
    }
    const max = availableCount();
    if (max < 1) {
        els.sheetError.textContent = state.gameplay === 'guess-era' ? '该板块无年代数据' : '该玩法没有可用歌曲';
        els.sheetError.hidden = false;
        return;
    }

    const count = state.custom ? clampCount(els.customCount.value) : state.count;
    if (count < 1) {
        els.sheetError.textContent = '题数至少为 1';
        els.sheetError.hidden = false;
        return;
    }

    state.config = {
        boardId: state.board.id,
        count,
        gameplay: state.gameplay,
        difficulty: state.difficulty
    };

    state.starting = true;
    els.sheetError.hidden = true;
    els.startBtn.disabled = true;
    els.startBtn.textContent = '正在开局…';

    const ok = await game.start(state.config);

    state.starting = false;
    els.startBtn.disabled = false;
    els.startBtn.textContent = '开始游戏';
    if (ok) {
        closeSheet();
    }
}

async function replay() {
    if (!state.config) {
        goHome();
        return;
    }
    const ok = await game.start(state.config);
    if (!ok) {
        toast('重新开局失败，回首页试试');
    }
}

/* ==================== 结果页 ==================== */

function renderResult(data) {
    const gameplay = GAMEPLAY_LABELS[data.gameplay] || data.gameplay;
    const difficulty = DIFFICULTY_LABELS[data.difficulty] || data.difficulty;
    els.resultBoard.textContent = `${data.boardName} · ${data.questionCount} 题 · ${gameplay} · ${difficulty}`;

    els.resultScore.textContent = String(data.total);
    const wrong = data.questionCount - data.correctCount - data.skippedCount;
    els.resultSummary.textContent =
        `满分 ${data.totalPossible} · 答对 ${data.correctCount} · 答错 ${wrong} · 跳过 ${data.skippedCount}`;

    if (data.newRecord) {
        els.resultBest.innerHTML = `<span class="record-badge">新纪录</span> 本组合最高分 ${data.best ? data.best.score : data.total} 分`;
    } else if (data.best) {
        els.resultBest.textContent = `本组合最高分 ${data.best.score} 分（${data.best.questionCount} 题）`;
    } else {
        els.resultBest.textContent = '';
    }

    els.resultList.innerHTML = data.items.map(item => {
        const modifier = item.skipped ? 'is-skipped' : (item.correct ? 'is-correct' : 'is-wrong');
        const icon = item.skipped ? ICONS.skip : (item.correct ? ICONS.check : ICONS.x);
        const time = item.skipped ? '跳过' : `用时 ${formatSeconds(item.elapsedMs)}`;
        let secondary = item.artist || '未知歌手';
        if (item.answerKind === 'artist') {
            secondary = `《${item.title}》`;
        } else if (item.answerKind === 'era' || item.answerKind === 'lyric') {
            secondary = `《${item.title}》${item.artist ? ' · ' + item.artist : ''}`;
        }
        return `
            <li class="result-item ${modifier}">
                <span class="result-icon" aria-hidden="true">${icon}</span>
                <span class="result-song">
                    <span class="result-title">${escapeHtml(item.correctAnswer)}</span>
                    <span class="result-artist">${escapeHtml(secondary)}</span>
                </span>
                <span class="result-nums">
                    <span class="result-time">${time}</span>
                    <strong class="result-points">${formatScore(item.score)} 分</strong>
                </span>
            </li>`;
    }).join('');

    showScreen('result');
    if (data.newRecord) {
        playSfx('correct');
    }
    loadBoards();
}

function goHome() {
    game.abort();
    showScreen('home');
    updateLibraryMeta();
    loadBoards();
}

function goLibrary() {
    if (state.starting) {
        return;
    }
    game.abort();
    showScreen('library');
    updateLibraryMeta();
    renderBoards();
    loadBoards();
}

/* ==================== 音效开关 ==================== */

function renderSoundButton() {
    const enabled = isSoundEnabled();
    els.soundToggle.setAttribute('aria-pressed', String(enabled));
    els.soundToggle.classList.toggle('is-off', !enabled);
}

init();
