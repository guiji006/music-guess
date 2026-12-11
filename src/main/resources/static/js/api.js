/**
 * 统一封装 fetch，全部用相对路径，不出现任何主机名。
 */

async function request(path, options = {}) {
    const url = new URL(path, document.baseURI);
    const response = await fetch(url, {
        ...options,
        headers: {
            'Content-Type': 'application/json',
            ...(options.headers || {})
        }
    });

    const text = await response.text();
    let data = null;
    if (text) {
        try {
            data = JSON.parse(text);
        } catch (e) {
            data = null;
        }
    }

    if (!response.ok) {
        const message = (data && (data.error || data.message)) || `请求失败（HTTP ${response.status}）`;
        throw new Error(message);
    }
    return data;
}

export const api = {
    boards() {
        return request('api/boards');
    },
    startGame(payload) {
        return request('api/games', { method: 'POST', body: JSON.stringify(payload) });
    },
    answer(gameId, payload) {
        return request(`api/games/${encodeURIComponent(gameId)}/answer`, {
            method: 'POST',
            body: JSON.stringify(payload)
        });
    },
    skip(gameId, index) {
        return request(`api/games/${encodeURIComponent(gameId)}/skip`, {
            method: 'POST',
            body: JSON.stringify({ index })
        });
    },
    finish(gameId) {
        return request(`api/games/${encodeURIComponent(gameId)}/finish`, { method: 'POST' });
    }
};
