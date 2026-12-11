import { api } from './api.js';
import { GameScreen } from './game.js';
import { isSoundEnabled, toggleSound, playSfx } from './sfx.js';
import { $, showScreen, escapeHtml, formatSeconds, toast } from './ui.js';

const game = new GameScreen({
    onFinished: renderResult,
    onExit: goHome
});

const state = {
    boards: [],
    board: null,
    count: 10,
    custom: false,
    config: null,
    starting: false
};

const els = {};

function init() {
    [
        'boardGrid', 'homeEmpty', 'homeError', 'refreshBoards', 'soundToggle', 'brandLink',
        'startSheet', 'sheetTitle', 'sheetMeta', 'sheetClose', 'countOptions', 'customCountWrap',
        'customCount', 'customCountHint', 'previewToggle', 'sheetError', 'startBtn',
        'resultBoard', 'resultScore', 'resultSummary', 'resultBest', 'resultList',
        'replayBtn', 'backHomeBtn', 'toast'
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
            els.customCountHint.textContent = `1 - ${state.board.count}，当前 ${clampCount(value)}`;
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

function renderBoards() {
    const boards = state.boards;
    els.homeEmpty.hidden = boards.length > 0;
    els.boardGrid.hidden = boards.length === 0;
    if (boards.length === 0) {
        els.boardGrid.innerHTML = '';
        return;
    }

    els.boardGrid.innerHTML = boards.map((board, index) => `
        <button class="board-card" type="button" data-index="${index}">
            <span class="board-cover" aria-hidden="true">${escapeHtml(Array.from(board.name)[0] || '♪')}</span>
            <span class="board-body">
                <span class="board-name">${escapeHtml(board.name)}</span>
                <span class="board-count">${board.count} 首歌</span>
                <span class="board-best${board.best ? '' : ' is-empty'}">${board.best
                    ? `最高 ${board.best.score} 分 · ${board.best.questionCount} 题`
                    : '还没有成绩'}</span>
            </span>
            <span class="board-arrow" aria-hidden="true">›</span>
        </button>`).join('');

    els.boardGrid.querySelectorAll('.board-card').forEach(card => {
        card.addEventListener('click', () => openSheet(boards[Number(card.dataset.index)]));
    });
}

/* ==================== 开局设置 ==================== */

function openSheet(board) {
    state.board = board;
    state.config = state.config || null;

    els.sheetTitle.textContent = board.name;
    els.sheetMeta.textContent = board.best
        ? `共 ${board.count} 首歌 · 本板块最高 ${board.best.score} 分（${board.best.questionCount} 题）`
        : `共 ${board.count} 首歌`;
    els.previewToggle.checked = false;
    els.sheetError.hidden = true;
    els.startBtn.disabled = false;
    els.startBtn.textContent = '开始游戏';

    els.customCount.max = String(board.count);
    els.customCount.min = '1';
    els.customCount.value = String(Math.min(10, board.count));
    els.customCountHint.textContent = `1 - ${board.count}`;

    els.countOptions.querySelectorAll('.chip').forEach(chip => {
        const raw = chip.dataset.count;
        chip.disabled = raw !== 'custom' && Number(raw) > board.count;
    });

    let defaultCount;
    let custom = false;
    if (board.count >= 10) {
        defaultCount = 10;
    } else if (board.count >= 5) {
        defaultCount = 5;
    } else {
        defaultCount = board.count;
        custom = true;
        els.customCount.value = String(defaultCount);
    }
    els.customCountWrap.hidden = !custom;
    applyCountSelection(defaultCount, custom);

    els.startSheet.hidden = false;
    document.body.classList.add('sheet-open');
}

function closeSheet() {
    els.startSheet.hidden = true;
    document.body.classList.remove('sheet-open');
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
    const max = state.board ? state.board.count : 1;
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
    const count = state.custom ? clampCount(els.customCount.value) : state.count;
    if (count < 1) {
        els.sheetError.textContent = '题数至少为 1';
        els.sheetError.hidden = false;
        return;
    }

    state.config = {
        boardId: state.board.id,
        count,
        mode: els.previewToggle.checked ? 'preview15' : 'normal'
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
    els.resultBoard.textContent = `${data.boardName} · ${data.questionCount} 题`
        + (data.mode === 'preview15' ? ' · 15 秒模式' : '');

    els.resultScore.textContent = String(data.total);
    const wrong = data.questionCount - data.correctCount - data.skippedCount;
    els.resultSummary.textContent =
        `满分 ${data.totalPossible} · 答对 ${data.correctCount} · 答错 ${wrong} · 跳过 ${data.skippedCount}`;

    if (data.newRecord) {
        els.resultBest.innerHTML = `<span class="record-badge">新纪录</span> 本板块最高分 ${data.best ? data.best.score : data.total} 分`;
    } else if (data.best) {
        els.resultBest.textContent = `本板块最高分 ${data.best.score} 分（${data.best.questionCount} 题）`;
    } else {
        els.resultBest.textContent = '';
    }

    els.resultList.innerHTML = data.items.map(item => {
        const modifier = item.skipped ? 'is-skipped' : (item.correct ? 'is-correct' : 'is-wrong');
        const icon = item.skipped ? '跳' : (item.correct ? '✓' : '✗');
        const time = item.skipped ? '跳过' : `用时 ${formatSeconds(item.elapsedMs)}`;
        return `
            <li class="result-item ${modifier}">
                <span class="result-icon" aria-hidden="true">${icon}</span>
                <span class="result-song">
                    <span class="result-title">${escapeHtml(item.title)}</span>
                    <span class="result-artist">${escapeHtml(item.artist || '未知歌手')}</span>
                </span>
                <span class="result-nums">
                    <span class="result-time">${time}</span>
                    <strong class="result-points">${item.score} 分</strong>
                </span>
            </li>`;
    }).join('');

    showScreen('result');
    if (data.newRecord) {
        playSfx('correct');
    }
    // 后台刷新首页里的最高分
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
    els.soundToggle.textContent = enabled ? '🔊' : '🔇';
    els.soundToggle.setAttribute('aria-pressed', String(enabled));
    els.soundToggle.classList.toggle('is-off', !enabled);
}

init();
