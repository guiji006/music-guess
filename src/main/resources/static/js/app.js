import { api } from './api.js';
import { GameScreen } from './game.js';
import { isSoundEnabled, toggleSound, playSfx } from './sfx.js';
import { $, showScreen, escapeHtml, formatSeconds, toast } from './ui.js';

const MODE_LABELS = {
    normal: '猜歌名',
    preview10: '急速抢答',
    'guess-singer': '猜歌手',
    'guess-era': '猜年代'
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
    mode: 'normal',
    count: 10,
    custom: false,
    config: null,
    starting: false
};

const els = {};

function init() {
    [
        'boardGrid', 'homeEmpty', 'homeError', 'refreshBoards', 'soundToggle', 'brandLink',
        'startSheet', 'sheetTitle', 'sheetMeta', 'sheetClose', 'modeOptions', 'modeHint',
        'countOptions', 'customCountWrap', 'customCount', 'customCountHint',
        'sheetError', 'startBtn', 'resultBoard', 'resultScore', 'resultSummary', 'resultBest',
        'resultList', 'replayBtn', 'backHomeBtn', 'toast'
    ].forEach(id => {
        els[id] = document.getElementById(id);
    });

    bindEvents();
    renderSoundButton();
    showScreen('home');
    loadBoards();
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

    els.sheetClose.addEventListener('click', closeSheet);
    els.startSheet.addEventListener('click', event => {
        if (event.target.dataset.close === 'true') {
            closeSheet();
        }
    });
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape' && !els.startSheet.hidden) {
            closeSheet();
        }
    });

    els.modeOptions.addEventListener('click', event => {
        const chip = event.target.closest('.mode-chip');
        if (!chip || chip.disabled) {
            return;
        }
        selectMode(chip.dataset.mode);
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
    els.backHomeBtn.addEventListener('click', goHome);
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
        els.homeError.textContent = `题库加载失败：${error.message}`;
        els.homeError.hidden = false;
    }
}

function bestLabel(board) {
    const entries = Object.values(board.bestByMode || {});
    if (!entries.length) {
        return { text: '还没有成绩', empty: true };
    }
    let best = entries[0];
    for (const item of entries) {
        if (item.score > best.score) {
            best = item;
        }
    }
    return {
        text: `最高 ${best.score} 分 · ${MODE_LABELS[best.mode] || best.mode}`,
        empty: false
    };
}

function renderBoards() {
    const boards = state.boards;
    els.homeEmpty.hidden = boards.length > 0;
    els.boardGrid.hidden = boards.length === 0;
    if (boards.length === 0) {
        els.boardGrid.innerHTML = '';
        return;
    }

    els.boardGrid.innerHTML = boards.map((board, index) => {
        const best = bestLabel(board);
        return `
        <button class="board-card" type="button" data-index="${index}">
            <span class="board-cover" aria-hidden="true">${escapeHtml(Array.from(board.name)[0] || '')}${board.name ? '' : ICONS.music}</span>
            <span class="board-body">
                <span class="board-name">${escapeHtml(board.name)}</span>
                <span class="board-meta">
                    <span class="board-count">${board.count} 首歌</span>
                    <span class="board-best${best.empty ? ' is-empty' : ''}">${escapeHtml(best.text)}</span>
                </span>
            </span>
            <span class="board-arrow" aria-hidden="true">${ICONS.chevron}</span>
        </button>`;
    }).join('');

    els.boardGrid.querySelectorAll('.board-card').forEach(card => {
        card.addEventListener('click', () => openSheet(boards[Number(card.dataset.index)]));
    });
}

/* ==================== 开局设置 ==================== */

function openSheet(board) {
    state.board = board;

    els.sheetTitle.textContent = board.name;
    els.sheetError.hidden = true;
    els.startBtn.disabled = false;
    els.startBtn.textContent = '开始游戏';

    els.modeOptions.querySelectorAll('.mode-chip').forEach(chip => {
        const mode = chip.dataset.mode;
        chip.disabled = (mode === 'guess-singer' && board.singerCount === 0)
            || (mode === 'guess-era' && board.eraCount === 0);
        chip.classList.remove('is-selected');
    });
    els.modeHint.hidden = true;

    selectMode('normal');

    if (board.eraCount === 0) {
        els.modeHint.textContent = '该板块无年代数据，猜年代不可用';
        els.modeHint.hidden = false;
    } else if (board.singerCount === 0) {
        els.modeHint.textContent = '该板块没有可用的歌手信息，猜歌手不可用';
        els.modeHint.hidden = false;
    }

    els.startSheet.hidden = false;
    document.body.classList.add('sheet-open');
}

function closeSheet() {
    els.startSheet.hidden = true;
    document.body.classList.remove('sheet-open');
}

function selectMode(mode) {
    state.mode = mode;
    els.modeOptions.querySelectorAll('.mode-chip').forEach(chip => {
        const selected = chip.dataset.mode === mode;
        chip.classList.toggle('is-selected', selected);
        chip.setAttribute('aria-pressed', String(selected));
    });

    if (mode === 'guess-era' && state.board && state.board.eraCount === 0) {
        els.modeHint.textContent = '该板块无年代数据';
        els.modeHint.hidden = false;
    } else if (mode === 'guess-singer' && state.board && state.board.singerCount === 0) {
        els.modeHint.textContent = '该板块没有可用的歌手信息';
        els.modeHint.hidden = false;
    } else {
        els.modeHint.hidden = true;
    }

    refreshSheetMeta();
    refreshCountOptions();
}

function availableCount() {
    if (!state.board) {
        return 0;
    }
    if (state.mode === 'guess-era') {
        return state.board.eraCount;
    }
    if (state.mode === 'guess-singer') {
        return state.board.singerCount;
    }
    return state.board.count;
}

function refreshSheetMeta() {
    if (!state.board) {
        return;
    }
    const available = availableCount();
    const best = state.board.bestByMode ? state.board.bestByMode[state.mode] : null;
    let text = `共 ${state.board.count} 首歌`;
    if (state.mode === 'guess-era' || state.mode === 'guess-singer') {
        text += ` · 本模式可用 ${available} 首`;
    }
    text += best
        ? ` · 最高 ${best.score} 分（${best.questionCount} 题）`
        : ' · 还没有成绩';
    els.sheetMeta.textContent = text;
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
        els.sheetError.textContent = state.mode === 'guess-era' ? '该板块无年代数据' : '该模式没有可用歌曲';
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
        mode: state.mode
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
    const modeLabel = MODE_LABELS[data.mode] || data.mode;
    els.resultBoard.textContent = `${data.boardName} · ${data.questionCount} 题 · ${modeLabel}`;

    els.resultScore.textContent = String(data.total);
    const wrong = data.questionCount - data.correctCount - data.skippedCount;
    els.resultSummary.textContent =
        `满分 ${data.totalPossible} · 答对 ${data.correctCount} · 答错 ${wrong} · 跳过 ${data.skippedCount}`;

    if (data.newRecord) {
        els.resultBest.innerHTML = `<span class="record-badge">新纪录</span> 本模式最高分 ${data.best ? data.best.score : data.total} 分`;
    } else if (data.best) {
        els.resultBest.textContent = `本模式最高分 ${data.best.score} 分（${data.best.questionCount} 题）`;
    } else {
        els.resultBest.textContent = '';
    }

    els.resultList.innerHTML = data.items.map(item => {
        const modifier = item.skipped ? 'is-skipped' : (item.correct ? 'is-correct' : 'is-wrong');
        const icon = item.skipped ? ICONS.skip : (item.correct ? ICONS.check : ICONS.x);
        const time = item.skipped ? '跳过' : `用时 ${formatSeconds(item.elapsedMs)}`;
        const continueTag = item.usedContinue
            ? ` · 继续听 ${item.continueCount} 次`
            : '';
        let secondary = item.artist || '未知歌手';
        if (item.answerKind === 'artist') {
            secondary = `《${item.title}》`;
        } else if (item.answerKind === 'era') {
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
                    <span class="result-time">${time}${continueTag}</span>
                    <strong class="result-points">${item.score} 分</strong>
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
    loadBoards();
}

/* ==================== 音效开关 ==================== */

function renderSoundButton() {
    const enabled = isSoundEnabled();
    els.soundToggle.setAttribute('aria-pressed', String(enabled));
    els.soundToggle.classList.toggle('is-off', !enabled);
}

init();
