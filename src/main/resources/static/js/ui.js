export const $ = (selector, root = document) => root.querySelector(selector);

export function showScreen(name) {
    const map = {
        home: 'screenHome',
        library: 'screenLibrary',
        game: 'screenGame',
        result: 'screenResult'
    };
    for (const id of Object.values(map)) {
        const node = document.getElementById(id);
        if (node) {
            node.hidden = id !== map[name];
        }
    }
    document.body.classList.toggle('is-game', name === 'game');
    document.body.classList.toggle('is-home', name === 'home');
    window.scrollTo(0, 0);
}

export function escapeHtml(value) {
    return String(value == null ? '' : value)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

export function formatSeconds(ms) {
    const safe = Number.isFinite(ms) ? Math.max(0, ms) : 0;
    return `${(safe / 1000).toFixed(1)}s`;
}

export function formatScore(value) {
    const number = Number(value);
    if (!Number.isFinite(number)) {
        return '0.00';
    }
    return number.toFixed(2);
}

let toastTimer = null;

export function toast(message, duration = 2600) {
    const node = document.getElementById('toast');
    if (!node) {
        return;
    }
    node.textContent = message;
    node.hidden = false;
    node.classList.add('is-visible');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
        node.classList.remove('is-visible');
        toastTimer = setTimeout(() => {
            node.hidden = true;
        }, 200);
    }, duration);
}
